package com.os11.domain.logic.sync

/**
 * What a sync session needs from a device's data, one peer at a time. The Room-backed implementation reads
 * `sync_queue`
 * and `sync_peer_state` and applies changes through the remote writer; a test implementation sits on a
 * simulated device.
 * Every method is a short local operation (no network); they are `suspend` because the Room-backed one reads and writes
 * the database.
 */
interface SyncPeerStore {
    /** This device's id (the 8-hex suffix of its HLCs comes from it). */
    val deviceId: String

    /** Own outbox entries with a sequence number above [afterSeq], ascending, at most [limit]. */
    suspend fun outboxAfter(afterSeq: Long, limit: Int): List<SyncItem>

    /** The highest sequence number of [peerId]'s outbox that this device has applied (0 if none). */
    suspend fun cursorFrom(peerId: String): Long

    /**
     * Applies [items] from [peerId] (ascending, all above the cursor) and moves the cursor to
     * [throughSeq], as one unit:
     * after a crash either both happened or neither did. Applying a change twice must change nothing.
     */
    suspend fun applyFromPeer(peerId: String, items: List<SyncItem>, throughSeq: Long)

    /** [peerId] confirmed everything up to [seq] of the own outbox. */
    suspend fun recordAcked(peerId: String, seq: Long)

    /**
     * The cursor check after the handshake (SYNC.md section 8): [peerCursor] is what the peer says it has applied of
     * the own outbox. When the outbox can no longer bring it up to date (the part it needs was cleaned up, or the peer
     * is ahead of the own numbering) a snapshot is queued. Returns a sentence for the log when something was done.
     */
    suspend fun ensureOutboxCovers(peerId: String, peerCursor: Long): String? = null

    /**
     * The peer asked for everything: queues a snapshot of the own data. Returns a sentence for the log, or null when
     * this
     * store cannot make a snapshot (the session then answers `resync_unsupported`).
     */
    suspend fun resyncFor(peerId: String, reason: String): String? = null
}

/**
 * One session with one paired peer as a pure state machine (SYNC.md section 8): frames in, frames out, no
 * clock, no
 * socket. A transport feeds it [receive] and sends what it returns; a timer calls [retry] while something
 * is unanswered;
 * [poll] is called after a local write. That keeps it deterministic, so the simulator can drop, duplicate
 * and reorder
 * frames and cut sessions mid-batch. The transport (S2) wraps it in coroutines.
 *
 * Flow: [start] sends [Hello]; the peer answers [HelloAck] and both begin sending their outbox from the
 * peer's cursor in
 * batches of at most [maxBatchItems] items and [maxBatchBytes] bytes, one batch in flight at a time. A
 * batch is applied,
 * then acked; the sender advances only on the ack. An old or duplicated batch is acked again and applied
 * never (the
 * cursor filters it), so duplicates and replays are harmless. A dropped session resumes from the cursors.
 *
 * Own outbox entries only are sent: with two devices nothing needs relaying. Skew quarantine,
 * `sync_pending` and
 * full resync are separate S1 items.
 */
@Suppress("TooManyFunctions", "ReturnCount", "CyclomaticComplexMethod") // a state machine: one branch per frame
class SyncSession(
    private val store: SyncPeerStore,
    val peerId: String,
    private val protocolVersion: Int = SyncProtocol.PROTOCOL_VERSION,
    private val syncSchemaVersion: Int = SyncProtocol.SYNC_SCHEMA_VERSION,
    private val maxBatchItems: Int = SyncProtocol.MAX_BATCH_ITEMS,
    private val maxBatchBytes: Int = SyncProtocol.MAX_BATCH_BYTES,
    /** Ask the peer for everything it has, once, right after the handshake ("Get everything from the computer"). */
    private val askForEverything: Boolean = false,
    /** Told when something is done that the person may want in a log (a snapshot queued). */
    private val note: (String) -> Unit = {},
) : SyncEndpoint {
    enum class State { NEW, HANDSHAKING, SYNCING, REFUSED, CLOSED }

    var state: State = State.NEW
        private set

    private var ackedUpTo = 0L
    private var inFlight: Changes? = null
    private var asked = false

    /** True when the handshake is done, nothing is waiting for an ack and the own outbox has nothing more to send. */
    override suspend fun isIdle(): Boolean =
        state == State.SYNCING && inFlight == null && store.outboxAfter(ackedUpTo, 1).isEmpty()

    override val finished: Boolean get() = state == State.REFUSED || state == State.CLOSED

    /** The initiating side's first frames. */
    override suspend fun start(): List<SyncFrame> {
        state = State.HANDSHAKING
        return listOf(hello())
    }

    /** Called by a timer while an answer is overdue: sends the unanswered frame again. */
    override suspend fun retry(): List<SyncFrame> = when (state) {
        State.HANDSHAKING -> listOf(hello())
        State.SYNCING -> inFlight?.let { listOf(it) } ?: nextBatch()
        else -> emptyList()
    }

    /** Called after a local write (or any time): sends the next batch if none is in flight. */
    override suspend fun poll(): List<SyncFrame> = if (state == State.SYNCING) nextBatch() else emptyList()

    override suspend fun receive(frame: SyncFrame): List<SyncFrame> = when (frame) {
        is Hello -> onHello(frame)
        is HelloAck -> onHelloAck(frame)
        is Changes -> if (state == State.SYNCING) onChanges(frame) else emptyList()
        is Ack -> if (state == State.SYNCING) onAck(frame) else emptyList()
        Ping -> listOf(Pong)
        Pong -> emptyList()
        is ResyncRequest -> if (state == State.SYNCING) onResyncRequest(frame) else emptyList()
        is ErrorFrame -> close(State.REFUSED)
        Bye -> close(State.CLOSED)
        // Pairing and the challenge belong to the auth gates in front of the session, never to the session itself.
        is PairRequest, is PairOk, is Challenge, is Auth -> emptyList()
        // File transfer belongs to the BlobEngine next to the session (BlobEndpoint), never to the session itself.
        is BlobFrame -> emptyList()
    }

    private suspend fun hello() = Hello(store.deviceId, protocolVersion, syncSchemaVersion, store.cursorFrom(peerId))

    private fun refusal(code: String, message: String): List<SyncFrame> {
        state = State.REFUSED
        return listOf(ErrorFrame(code, message))
    }

    private fun close(to: State): List<SyncFrame> {
        state = to
        inFlight = null
        return emptyList()
    }

    /** Version and identity check shared by [Hello] and [HelloAck]; null when the peer is acceptable. */
    private fun check(deviceId: String, protocol: Int, schema: Int): List<SyncFrame>? = when {
        deviceId != peerId -> refusal("unknown_peer", "This session is with $peerId, not $deviceId")
        protocol != protocolVersion || schema != syncSchemaVersion ->
            refusal("version_mismatch", "Update OS11 on both devices")
        else -> null
    }

    private suspend fun onHello(hello: Hello): List<SyncFrame> {
        check(hello.deviceId, hello.protocolVersion, hello.syncSchemaVersion)?.let { return it }
        // A repeated Hello (the answer was lost) is answered again without moving the send position backwards.
        if (state != State.SYNCING) {
            ackedUpTo = hello.cursor
            store.ensureOutboxCovers(peerId, hello.cursor)?.let(note)
        }
        state = State.SYNCING
        val ack = HelloAck(store.deviceId, protocolVersion, syncSchemaVersion, store.cursorFrom(peerId))
        return listOf<SyncFrame>(ack) + (inFlight?.let { listOf(it) } ?: nextBatch())
    }

    private suspend fun onHelloAck(ack: HelloAck): List<SyncFrame> {
        if (state != State.HANDSHAKING) return emptyList()
        check(ack.deviceId, ack.protocolVersion, ack.syncSchemaVersion)?.let { return it }
        ackedUpTo = ack.cursor
        state = State.SYNCING
        store.ensureOutboxCovers(peerId, ack.cursor)?.let(note)
        val request = if (askForEverything && !asked) listOf(ResyncRequest(REASON_USER_ASKED)) else emptyList()
        asked = asked || request.isNotEmpty()
        return request + nextBatch()
    }

    /** The peer asked for everything: queue a snapshot and send it as ordinary batches. */
    private suspend fun onResyncRequest(request: ResyncRequest): List<SyncFrame> {
        val done = store.resyncFor(peerId, request.reason.take(MAX_REASON_CHARS))
            ?: return listOf(ErrorFrame("resync_unsupported", "This side cannot send a full snapshot"))
        note(done)
        return nextBatch()
    }

    private suspend fun onChanges(batch: Changes): List<SyncFrame> {
        val cursor = store.cursorFrom(peerId)
        val fresh = batch.items.filter { it.seq > cursor }.sortedBy { it.seq }
        if (fresh.isNotEmpty()) store.applyFromPeer(peerId, fresh, maxOf(batch.toSeq, fresh.last().seq))
        return listOf(Ack(batch.batchId, batch.toSeq))
    }

    private suspend fun onAck(ack: Ack): List<SyncFrame> {
        val sent = inFlight ?: return emptyList()
        if (sent.batchId != ack.batchId) return emptyList() // an ack for an older batch
        ackedUpTo = maxOf(ackedUpTo, sent.toSeq)
        store.recordAcked(peerId, ackedUpTo)
        inFlight = null
        return nextBatch()
    }

    private suspend fun nextBatch(): List<SyncFrame> {
        if (state != State.SYNCING || inFlight != null) return emptyList()
        val candidates = store.outboxAfter(ackedUpTo, maxBatchItems)
        if (candidates.isEmpty()) return emptyList()
        val items = mutableListOf<SyncItem>()
        var bytes = 0
        for (item in candidates) {
            bytes += SyncCodec.size(item)
            if (items.isNotEmpty() && bytes > maxBatchBytes) break
            items += item
        }
        val batch = Changes(
            batchId = "${store.deviceId}-${items.first().seq}-${items.last().seq}",
            fromSeq = items.first().seq,
            toSeq = items.last().seq,
            items = items,
        )
        inFlight = batch
        return listOf(batch)
    }

    private companion object {
        const val REASON_USER_ASKED = "user_asked"
        const val MAX_REASON_CHARS = 100
    }
}
