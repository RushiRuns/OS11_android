package com.os11.domain.logic.sync

import kotlin.coroutines.cancellation.CancellationException

/** An attachment whose file this device does not have and may ask for. */
data class WantedBlob(val id: String, val taskId: String, val sizeBytes: Long)

/** What this device can send of an attachment. */
sealed interface ServeResult {
    data class Ok(val sizeBytes: Long, val sha256: String) : ServeResult

    data object Missing : ServeResult

    data object TooLarge : ServeResult
}

/**
 * Where the bytes of attachment files come from and go to on this device. The engine decides what to ask and answer;
 * the
 * port is the disk and the `attachments` table (the app's implementation is `AttachmentBlobPort`).
 */
interface BlobPort {
    /** Files of at most this many bytes are transferred. */
    val maxBytes: Long

    /** The next attachment whose file is not here and may be asked for (not in [skip]), or null. */
    suspend fun wanted(skip: Set<String>): WantedBlob?

    suspend fun describe(attachmentId: String): ServeResult

    /** [length] bytes of a file this device can send, from [offset]. */
    suspend fun read(attachmentId: String, offset: Long, length: Int): ByteArray

    /** How many bytes of a download are already on disk (0 if none). */
    suspend fun partialLength(attachmentId: String): Long

    /** Adds bytes to the download; false if [offset] is not where the download ends (nothing is written). */
    suspend fun append(attachmentId: String, offset: Long, data: ByteArray): Boolean

    /** Throws away what was downloaded so far. */
    suspend fun discard(attachmentId: String)

    /** Checks size and SHA-256 and, if both are right, moves the download into place. False otherwise. */
    suspend fun finish(attachmentId: String, sizeBytes: Long, sha256: String): Boolean

    /** The other device has no file for this attachment, or the check failed: the row says so. */
    suspend fun markMissing(attachmentId: String)
}

/**
 * Attachment files over the sync connection (SYNC.md section 7, "Attachment blobs"), one connection at a time. Frames
 * in,
 * frames out, no clock and no socket, like the session next to it. It both asks for the files this device is missing
 * ([BlobRequest]) and answers the other device's requests.
 *
 * Asking: one download at a time, started when the session has nothing else to say ([ready]). The first request gives
 * the
 * offset to start from (the length of what an interrupted transfer left). The answer is a [BlobOffer] (size, SHA-256 of
 * the
 * whole file and how many bytes follow), then the bytes in [BlobChunk]s. After each window of at most 1 MiB the next
 * request goes out; after the last chunk the sender says [BlobDone] and the file is checked and moved into place.
 *
 * Answering: stateless. A request is answered with an offer and one window of chunks; the file is read from disk each
 * time.
 * The engine is not thread-safe: every call goes through the one lock of the session runner.
 */
@Suppress("TooManyFunctions", "ReturnCount")
class BlobEngine(
    private val port: BlobPort,
    private val ready: suspend () -> Boolean,
    private val onReceived: suspend (String) -> Unit = {},
    private val note: (String) -> Unit = {},
    private val windowBytes: Int = BlobProtocol.WINDOW_BYTES,
    private val chunkBytes: Int = BlobProtocol.CHUNK_BYTES,
) {
    private class Active(val id: String, var received: Long) {
        var sizeBytes: Long = 0
        var sha256: String? = null
        var windowEnd: Long = received
        var offered = false
        var progressed = true
    }

    private var active: Active? = null

    /** Failures per attachment on this connection; one that failed [MAX_ATTEMPTS] times is left until the next one. */
    private val attempts = mutableMapOf<String, Int>()

    private fun skipped(): Set<String> = attempts.filterValues { it >= MAX_ATTEMPTS }.keys

    /** True when nothing is being downloaded and nothing is waiting to be. */
    suspend fun isIdle(): Boolean = active == null && port.wanted(skipped()) == null

    /** Starts the next download if none is running and the session is ready for it. */
    suspend fun poll(): List<SyncFrame> {
        if (active != null || !ready()) return emptyList()
        val next = port.wanted(skipped()) ?: return emptyList()
        val received = port.partialLength(next.id)
        active = Active(next.id, received)
        return listOf(BlobRequest(next.id, received))
    }

    /** Called by the timer: asks again if the download made no progress since the last call. */
    suspend fun retry(): List<SyncFrame> {
        val a = active ?: return poll()
        if (a.progressed) {
            a.progressed = false
            return emptyList()
        }
        a.offered = false
        return listOf(BlobRequest(a.id, a.received))
    }

    suspend fun receive(frame: SyncFrame): List<SyncFrame> = when (frame) {
        is BlobRequest -> onRequest(frame)
        is BlobOffer -> onOffer(frame)
        is BlobChunk -> onChunk(frame)
        is BlobDone -> onDone(frame)
        else -> emptyList()
    }

    // --- answering -------------------------------------------------------------------------------------------------

    @Suppress("TooGenericExceptionCaught")
    private suspend fun onRequest(request: BlobRequest): List<SyncFrame> {
        val id = request.attachmentId
        if (!BlobProtocol.isSafeId(id)) return emptyList()
        return try {
            when (val info = port.describe(id)) {
                ServeResult.Missing -> listOf(refusal(id, BlobProtocol.STATUS_MISSING))
                ServeResult.TooLarge -> listOf(refusal(id, BlobProtocol.STATUS_TOO_LARGE))
                is ServeResult.Ok -> window(id, info, request.offset)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            listOf(refusal(id, BlobProtocol.STATUS_MISSING))
        }
    }

    private fun refusal(id: String, status: String) = BlobOffer(id, status, 0, "", 0, 0)

    private suspend fun window(id: String, info: ServeResult.Ok, requested: Long): List<SyncFrame> {
        // An offset beyond the end means the receiver's partial file belongs to something else: start again.
        val start = if (requested in 0..info.sizeBytes) requested else 0L
        val length = minOf(windowBytes.toLong(), info.sizeBytes - start)
        val out = mutableListOf<SyncFrame>(
            BlobOffer(id, BlobProtocol.STATUS_OK, info.sizeBytes, info.sha256, start, length),
        )
        var position = start
        while (position < start + length) {
            val size = minOf(chunkBytes.toLong(), start + length - position).toInt()
            val bytes = port.read(id, position, size)
            if (bytes.size != size) return listOf(refusal(id, BlobProtocol.STATUS_MISSING)) // changed under us
            out += BlobChunk(id, position, bytes)
            position += size
        }
        if (start + length == info.sizeBytes) out += BlobDone(id, info.sizeBytes, info.sha256)
        return out
    }

    // --- asking ----------------------------------------------------------------------------------------------------

    private suspend fun fail(id: String, why: String, giveUp: Boolean = false, markMissing: Boolean = false) {
        attempts[id] = if (giveUp) MAX_ATTEMPTS else (attempts[id] ?: 0) + 1
        note("Attachment $id: $why")
        if (markMissing) port.markMissing(id)
        if (active?.id == id) active = null
    }

    private suspend fun onOffer(offer: BlobOffer): List<SyncFrame> {
        val a = active
        return when {
            a == null || offer.attachmentId != a.id -> emptyList()
            offer.status == BlobProtocol.STATUS_MISSING || offer.status == BlobProtocol.STATUS_TOO_LARGE ->
                refused(a, offer)
            else -> accepted(a, offer)
        }
    }

    /** The other device cannot or will not send this file: give up on it for this connection. */
    private suspend fun refused(a: Active, offer: BlobOffer): List<SyncFrame> {
        val missing = offer.status == BlobProtocol.STATUS_MISSING
        val why = if (missing) "the other device has no file for it" else "the other device says it is too large"
        fail(a.id, why, giveUp = true, markMissing = missing)
        return poll()
    }

    private class Rejection(val why: String, val giveUp: Boolean = false)

    private fun rejectionOf(offer: BlobOffer): Rejection? = when {
        offer.status != BlobProtocol.STATUS_OK || offer.sizeBytes < 0 || offer.offset < 0 || offer.length < 0 ||
            !SHA256.matches(offer.sha256) -> Rejection("an offer that cannot be read")
        offer.sizeBytes > port.maxBytes -> Rejection("larger than the limit", giveUp = true)
        else -> null
    }

    private suspend fun accepted(a: Active, offer: BlobOffer): List<SyncFrame> {
        val rejection = rejectionOf(offer)
        if (rejection != null) {
            fail(a.id, rejection.why, giveUp = rejection.giveUp)
            return poll()
        }
        val restart = offer.offset != a.received
        if (restart && offer.offset != 0L) return emptyList() // not what was asked for: the timer asks again
        if (restart) {
            port.discard(a.id) // the sender starts over
            a.received = 0
        }
        val changed = offer.offset + offer.length > offer.sizeBytes || (a.sha256 != null && a.sha256 != offer.sha256)
        if (changed) {
            port.discard(a.id)
            fail(a.id, "the file changed while it was being sent", markMissing = true)
            return poll()
        }
        a.sizeBytes = offer.sizeBytes
        a.sha256 = offer.sha256
        a.windowEnd = offer.offset + offer.length
        a.offered = true
        a.progressed = true
        return emptyList()
    }

    private suspend fun onChunk(chunk: BlobChunk): List<SyncFrame> {
        val a = active ?: return emptyList()
        val inTurn = chunk.attachmentId == a.id && a.offered && chunk.offset == a.received
        val fits = chunk.offset + chunk.data.size <= minOf(a.windowEnd, a.sizeBytes)
        if (!inTurn || !fits) return emptyList()
        if (!port.append(a.id, chunk.offset, chunk.data)) {
            port.discard(a.id)
            fail(a.id, "a chunk could not be written")
            return poll()
        }
        a.received += chunk.data.size
        a.progressed = true
        if (a.received >= a.windowEnd && a.received < a.sizeBytes) {
            a.offered = false
            return listOf(BlobRequest(a.id, a.received))
        }
        return emptyList()
    }

    private suspend fun onDone(done: BlobDone): List<SyncFrame> {
        val a = active ?: return emptyList()
        if (done.attachmentId != a.id) return emptyList()
        if (!SHA256.matches(done.sha256) || done.sizeBytes < 0) {
            fail(a.id, "a done that cannot be read")
            return poll()
        }
        if (a.received != done.sizeBytes) {
            // a chunk was lost: ask again from where the file ends
            a.offered = false
            return listOf(BlobRequest(a.id, a.received))
        }
        val id = a.id
        if (a.sha256 != null && a.sha256 != done.sha256) {
            port.discard(id)
            fail(id, "the file changed while it was being sent", markMissing = true)
            return poll()
        }
        if (!port.finish(id, done.sizeBytes, done.sha256)) {
            port.discard(id)
            fail(id, "the file did not match its checksum and was thrown away", markMissing = true)
            return poll()
        }
        active = null
        attempts.remove(id)
        onReceived(id)
        return poll()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        val SHA256 = Regex("^[0-9a-f]{64}$")
    }
}

/**
 * Puts a [BlobEngine] next to a session: blob frames go to the engine, everything else to the [inner] endpoint (the
 * auth
 * gate with the session behind it). The engine starts downloads only when [inner] has nothing left to send or wait for,
 * and
 * the connection stays open (no `bye`) while a transfer is running because [isIdle] includes the engine.
 */
class BlobEndpoint(private val inner: SyncEndpoint, private val engine: BlobEngine) : SyncEndpoint {
    override val finished: Boolean get() = inner.finished

    override suspend fun start(): List<SyncFrame> = inner.start()

    override suspend fun receive(frame: SyncFrame): List<SyncFrame> {
        val replies = when (frame) {
            is BlobFrame -> engine.receive(frame)
            else -> inner.receive(frame)
        }
        // whatever this frame was, it may have made the session idle: a file is asked for at once
        return if (inner.finished) replies else replies + engine.poll()
    }

    override suspend fun retry(): List<SyncFrame> = inner.retry() + engine.retry()

    override suspend fun poll(): List<SyncFrame> = inner.poll() + engine.poll()

    override suspend fun isIdle(): Boolean = inner.isIdle() && engine.isIdle()
}
