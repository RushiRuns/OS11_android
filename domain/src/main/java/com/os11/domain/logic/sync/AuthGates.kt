package com.os11.domain.logic.sync

/** What a transport drives: frames in, frames out. [SyncSession] and the auth gates around it all look like this. */
interface SyncEndpoint {
    /** The initiating side's first frames; a responder returns none. */
    suspend fun start(): List<SyncFrame>

    suspend fun receive(frame: SyncFrame): List<SyncFrame>

    /** Called by a timer while an answer is overdue. */
    suspend fun retry(): List<SyncFrame>

    /** Called after a local write. */
    suspend fun poll(): List<SyncFrame>

    suspend fun isIdle(): Boolean

    /** True once the endpoint will do nothing more: refused, closed or failed authentication. */
    val finished: Boolean
}

/**
 * The phone's side of the challenge-response in front of a [SyncSession] (SYNC.md section 8). It sends the session's
 * [Hello], answers the server's [Challenge] with an [Auth], and hands everything else to the session. It does not
 * judge the server: that is the pinned certificate's job.
 */
class ClientAuthGate(
    private val session: SyncSession,
    private val ownDeviceId: String,
    private val secret: ByteArray,
) : SyncEndpoint {
    private var answer: Auth? = null

    override val finished: Boolean get() = session.finished

    override suspend fun start() = session.start()

    override suspend fun receive(frame: SyncFrame): List<SyncFrame> = when (frame) {
        // A repeated challenge (the answer was lost) gets the same answer.
        is Challenge -> if (DeviceAuth.isHex(frame.nonce)) listOf(answerTo(frame.nonce)) else emptyList()
        else -> session.receive(frame)
    }

    /** While the handshake is open, a lost [Auth] is sent again; a lost [Hello] is sent again by the session. */
    override suspend fun retry(): List<SyncFrame> =
        answer.takeIf { session.state == SyncSession.State.HANDSHAKING }?.let { listOf(it) } ?: session.retry()

    override suspend fun poll() = session.poll()

    override suspend fun isIdle() = session.isIdle()

    private fun answerTo(nonce: String): Auth {
        val auth = Auth(DeviceAuth.mac(secret, nonce, ownDeviceId))
        answer = auth
        return auth
    }
}

/**
 * The desktop's side (used by tests and as the reference for the desktop): nothing reaches the [SyncSession] until
 * the peer has answered a challenge with the right [Auth]. [secretFor] gives the stored secret of a paired device, or
 * null for one that is not paired. The first [Hello] is held and handed to the session only after the answer is right.
 */
class ServerAuthGate(
    private val session: SyncSession,
    private val secretFor: suspend (deviceId: String) -> ByteArray?,
    private val newNonce: () -> String = DeviceAuth::newNonce,
) : SyncEndpoint {
    private enum class Stage { AWAITING_HELLO, AWAITING_AUTH, OPEN, FAILED }

    private var stage = Stage.AWAITING_HELLO
    private var hello: Hello? = null
    private var secret: ByteArray? = null
    private var nonce = ""
    private var closed = false

    override val finished: Boolean get() = closed || stage == Stage.FAILED || session.finished

    override suspend fun start(): List<SyncFrame> = emptyList()

    override suspend fun receive(frame: SyncFrame): List<SyncFrame> = when {
        stage == Stage.FAILED || closed -> emptyList()
        frame is Bye || frame is ErrorFrame -> close(frame)
        frame is Ping -> listOf(Pong)
        frame is Pong -> emptyList()
        frame is Hello && stage == Stage.AWAITING_HELLO -> onFirstHello(frame)
        frame is Hello && stage == Stage.AWAITING_AUTH -> listOf(Challenge(nonce)) // the challenge was lost: same nonce
        frame is Auth -> onAuth(frame)
        stage == Stage.OPEN -> session.receive(frame)
        else -> fail("auth_required", "Answer the challenge before sending anything else")
    }

    override suspend fun retry(): List<SyncFrame> = if (stage == Stage.OPEN) session.retry() else emptyList()

    override suspend fun poll(): List<SyncFrame> = if (stage == Stage.OPEN) session.poll() else emptyList()

    override suspend fun isIdle() = stage == Stage.OPEN && session.isIdle()

    private suspend fun onFirstHello(first: Hello): List<SyncFrame> {
        val known = if (first.deviceId == session.peerId) secretFor(first.deviceId) else null
        if (known == null) return fail("unknown_peer", "This device is not paired")
        hello = first
        secret = known
        nonce = newNonce()
        stage = Stage.AWAITING_AUTH
        return listOf(Challenge(nonce))
    }

    /** Also valid once open: a client that never got the [HelloAck] sends the same [Auth] again and gets it again. */
    private suspend fun onAuth(auth: Auth): List<SyncFrame> {
        val held = hello
        val key = secret
        return when {
            held == null || key == null || stage == Stage.AWAITING_HELLO ->
                fail("auth_required", "No challenge was sent")
            !DeviceAuth.verify(key, nonce, held.deviceId, auth.mac) -> fail("auth_failed", "Wrong answer")
            else -> {
                stage = Stage.OPEN
                session.receive(held)
            }
        }
    }

    private fun close(frame: SyncFrame): List<SyncFrame> {
        closed = true
        if (frame is ErrorFrame) stage = Stage.FAILED
        return emptyList()
    }

    private fun fail(code: String, message: String): List<SyncFrame> {
        stage = Stage.FAILED
        secret = null
        return listOf(ErrorFrame(code, message))
    }
}
