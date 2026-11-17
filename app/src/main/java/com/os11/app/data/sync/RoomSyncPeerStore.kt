package com.os11.app.data.sync

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.SyncConflictLogEntity
import com.os11.app.data.db.entities.SyncPeerStateEntity
import com.os11.app.data.db.entities.SyncQueueEntity
import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.ClockSkewException
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.SyncItem
import com.os11.domain.logic.sync.SyncPeerStore
import com.os11.domain.time.Clock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs [block] in one IMMEDIATE write transaction on the driver connection and tells Room's invalidation tracker
 * afterwards, so every live query on screen refreshes. (See `TrackedWriter` for why `withTransaction` cannot be used.)
 */
internal suspend fun <R> OS11Database.inWriteTransaction(block: suspend () -> R): R {
    val result = useWriterConnection { transactor -> transactor.immediateTransaction { block() } }
    invalidationTracker.refreshAsync()
    return result
}

/** What a snapshot needs: a way to queue one, and the memory of the last one queued for each computer. */
internal class SnapshotSupport(val queue: QueueSnapshot, val marks: SnapshotMarks)

/**
 * [SyncPeerStore] on the real database: the own outbox is `sync_queue`, the cursors live in `sync_peer_state`
 * (`last_received_seq` for what was applied from the peer, `last_sent_seq` for what the peer confirmed), and a batch
 * from the peer is applied by [ApplyRemoteWriter] together with its cursor in one transaction. The peer must already
 * be a row in `devices` (pairing creates it, S2).
 */
internal class RoomSyncPeerStore(
    private val db: OS11Database,
    private val writer: ApplyRemoteWriter,
    private val clock: Clock,
    override val deviceId: String,
    /** What a snapshot needs; null where a store is made only to apply and send changes (most tests). */
    private val snapshots: SnapshotSupport? = null,
) : SyncPeerStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val fieldsSerializer = MapSerializer(String.serializer(), FieldWrite.serializer())

    private companion object {
        /** `sync_conflict_log.field` of a whole change that could not be applied (as on the desktop). */
        const val REJECTED = "__rejected__"
        const val MAX_LOGGED_CHANGE = 4000
        const val MAX_LOGGED_MESSAGE = 500
    }

    override suspend fun outboxAfter(afterSeq: Long, limit: Int): List<SyncItem> =
        db.syncQueueDao().getAfter(afterSeq, limit).mapNotNull { row -> toChange(row)?.let { SyncItem(row.seq, it) } }

    override suspend fun cursorFrom(peerId: String): Long =
        db.syncPeerStateDao().getPeerState(peerId)?.lastReceivedSeq ?: 0

    override suspend fun applyFromPeer(peerId: String, items: List<SyncItem>, throughSeq: Long) {
        // Each change in a transaction of its own, then the cursor. A change that fails rolls back only itself and the
        // rest
        // of the batch goes on. A crash between the changes and the cursor is harmless: the batch comes again and
        // applying
        // a change twice changes nothing (the merge is idempotent), so "applied together with its cursor" is not
        // needed.
        items.forEach { applyOrSetAside(peerId, it) }
        db.inWriteTransaction {
            val state = db.syncPeerStateDao().getPeerState(peerId) ?: SyncPeerStateEntity(peerId)
            db.syncPeerStateDao().upsert(
                state.copy(
                    lastReceivedSeq = maxOf(state.lastReceivedSeq, throughSeq),
                    lastReceivedHlc = items.flatMap { it.change.fields.values.map { f -> f.hlc } }.maxOrNull()
                        ?: state.lastReceivedHlc,
                    lastSyncedAt = clock.nowIso(),
                ),
            )
        }
    }

    /**
     * One change that cannot be applied (a value the tables refuse) is set aside in `sync_conflict_log` and the rest of
     * the
     * batch goes on. Before, it threw, the whole batch was rolled back, the same batch came again in every session and
     * the
     * phone said "Something went wrong while syncing" for good (found with the real desktop, 2026-11-17). A clock too
     * far ahead still refuses the whole batch (SYNC.md section 4), and a cancelled sync is not a failure.
     * The change runs in its own transaction, so a refused statement cannot leave the batch's transaction unusable.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun applyOrSetAside(peerId: String, item: SyncItem) {
        try {
            db.inWriteTransaction { writer.apply(item.change) }
        } catch (e: ClockSkewException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            db.inWriteTransaction {
                db.syncConflictLogDao().insert(
                    SyncConflictLogEntity(
                        id = UUID.randomUUID().toString(),
                        entity = item.change.entity,
                        entityId = item.change.entityId,
                        field = REJECTED,
                        losingValue = json.encodeToString(Change.serializer(), item.change).take(MAX_LOGGED_CHANGE),
                        winningValue = (e.message ?: e::class.simpleName)?.take(MAX_LOGGED_MESSAGE),
                        losingDeviceId = peerId,
                        occurredAt = clock.nowIso(),
                    ),
                )
            }
        }
    }

    override suspend fun ensureOutboxCovers(peerId: String, peerCursor: Long): String? {
        if (snapshots == null) return null
        val highest = db.syncQueueDao().maxSeq() ?: 0L
        val gone = (db.syncQueueDao().minSeq() ?: 1L) - 1
        return when {
            peerCursor > highest -> {
                // This phone's data came back from an older copy: new rows would get numbers the computer already
                // counts
                // as applied and be ignored. The numbers are reserved first.
                reserveOutboxNumbers(peerCursor)
                "The computer says it has applied our changes up to $peerCursor, but our outbox ends at $highest: " +
                    "numbers reserved up to $peerCursor, ${snapshotFor(peerId)}"
            }
            peerCursor < gone ->
                "The computer is behind the part of the outbox that was cleaned up ($peerCursor < $gone): " +
                    snapshotFor(peerId)
            else -> null
        }
    }

    override suspend fun resyncFor(peerId: String, reason: String): String? {
        if (snapshots == null) return null
        val why = if (reason.isEmpty()) "" else " ($reason)"
        return "The computer asked for everything$why: ${snapshotFor(peerId)}"
    }

    /** The next outbox rows get numbers above [through]; the counter of the table only moves forward. */
    private suspend fun reserveOutboxNumbers(through: Long) {
        db.inWriteTransaction {
            db.syncQueueDao().enqueue(
                SyncQueueEntity(
                    seq = through,
                    id = UUID.randomUUID().toString(),
                    operation = "upsert",
                    entity = "reserved",
                    entityId = "reserved",
                    payload = "{}",
                    createdAt = clock.nowIso(),
                ),
            )
            db.syncQueueDao().deleteSeq(through)
        }
    }

    /** Queues a snapshot unless one for this computer is still on its way. Returns a sentence for the log. */
    private suspend fun snapshotFor(peerId: String): String {
        val support = checkNotNull(snapshots)
        val through = support.marks.get(peerId)
        val sent = db.syncPeerStateDao().getPeerState(peerId)?.lastSentSeq ?: 0L
        if (through != null && sent < through) return "a snapshot is already on its way"
        val queued = support.queue.queue()
        support.marks.set(peerId, db.syncQueueDao().maxSeq() ?: 0L)
        return "snapshot queued ($queued changes)"
    }

    override suspend fun recordAcked(peerId: String, seq: Long) {
        val state = db.syncPeerStateDao().getPeerState(peerId) ?: SyncPeerStateEntity(peerId)
        db.syncPeerStateDao().upsert(
            state.copy(lastSentSeq = maxOf(state.lastSentSeq, seq), lastSyncedAt = clock.nowIso()),
        )
    }

    /** One outbox row as a wire change; null for an old delete whose clock cannot be found (it is skipped). */
    private suspend fun toChange(row: SyncQueueEntity): Change? = if (row.operation == "upsert") {
        val fields = json.decodeFromString(fieldsSerializer, row.payload)
        Change(row.id, Operation.UPSERT, row.entity, row.entityId, fields)
    } else {
        val recorded = json.parseToJsonElement(row.payload).jsonObject["delete_hlc"]?.jsonPrimitive?.content
        // Deletes written before the clock was put in the payload: the tombstone has it.
        val hlc = recorded ?: db.syncTombstoneDao().getTombstone(row.entity, row.entityId)?.hlc
        hlc?.let { Change(row.id, Operation.DELETE, row.entity, row.entityId, deleteHlc = it) }
    }
}
