package com.os11.app.data.sync

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.SyncPeerStateEntity
import com.os11.app.data.db.entities.SyncQueueEntity
import com.os11.domain.logic.sync.Change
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

/**
 * Runs [block] in one IMMEDIATE write transaction on the driver connection and tells Room's invalidation tracker
 * afterwards, so every live query on screen refreshes. (See `TrackedWriter` for why `withTransaction` cannot be used.)
 */
internal suspend fun <R> OS11Database.inWriteTransaction(block: suspend () -> R): R {
    val result = useWriterConnection { transactor -> transactor.immediateTransaction { block() } }
    invalidationTracker.refreshAsync()
    return result
}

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
) : SyncPeerStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val fieldsSerializer = MapSerializer(String.serializer(), FieldWrite.serializer())

    override suspend fun outboxAfter(afterSeq: Long, limit: Int): List<SyncItem> =
        db.syncQueueDao().getAfter(afterSeq, limit).mapNotNull { row -> toChange(row)?.let { SyncItem(row.seq, it) } }

    override suspend fun cursorFrom(peerId: String): Long =
        db.syncPeerStateDao().getPeerState(peerId)?.lastReceivedSeq ?: 0

    override suspend fun applyFromPeer(peerId: String, items: List<SyncItem>, throughSeq: Long) {
        db.inWriteTransaction {
            items.forEach { writer.apply(it.change) }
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
