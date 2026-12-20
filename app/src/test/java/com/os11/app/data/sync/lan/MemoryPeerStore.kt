package com.os11.app.data.sync.lan

import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.SyncItem
import com.os11.domain.logic.sync.SyncPeerStore
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

/** A [SyncPeerStore] in memory, for tests of the transport: an outbox, cursors, and a record of what was applied. */
class MemoryPeerStore(override val deviceId: String, titles: List<String> = emptyList()) : SyncPeerStore {
    private val outbox = CopyOnWriteArrayList<SyncItem>()
    private val cursors = mutableMapOf<String, Long>()
    val acked = mutableMapOf<String, Long>()
    val applied = CopyOnWriteArrayList<SyncItem>()

    init {
        titles.forEach(::add)
    }

    /** One more task in the outbox, as a local write would add it. */
    fun add(title: String) {
        val index = outbox.size
        outbox += SyncItem(
            index + 1L,
            Change(
                id = "$deviceId-$index",
                operation = Operation.UPSERT,
                entity = "tasks",
                entityId = "$deviceId-task-$index",
                fields = mapOf("title" to FieldWrite(JsonPrimitive(title), "0000018c9f0a0000-0000-$deviceId")),
            ),
        )
    }

    override suspend fun outboxAfter(afterSeq: Long, limit: Int): List<SyncItem> =
        outbox.filter { it.seq > afterSeq }.take(limit)

    override suspend fun cursorFrom(peerId: String): Long = cursors[peerId] ?: 0

    override suspend fun applyFromPeer(peerId: String, items: List<SyncItem>, throughSeq: Long) {
        applied += items
        cursors[peerId] = maxOf(cursorFrom(peerId), throughSeq)
    }

    override suspend fun recordAcked(peerId: String, seq: Long) {
        acked[peerId] = maxOf(acked[peerId] ?: 0, seq)
    }

    fun appliedTitles(): List<String> = applied.map {
        (it.change.fields.getValue("title").value as JsonPrimitive).content
    }
}
