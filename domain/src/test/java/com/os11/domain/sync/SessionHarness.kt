@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncFrame
import com.os11.domain.logic.sync.SyncItem
import com.os11.domain.logic.sync.SyncPeerStore
import com.os11.domain.logic.sync.SyncSession
import kotlin.random.Random

/** A [SyncPeerStore] on a [SimDevice]: the outbox sequence number is the position in its change log. */
class SimPeerStore(val device: SimDevice) : SyncPeerStore {
    private val cursors = mutableMapOf<String, Long>()
    val acked = mutableMapOf<String, Long>()
    var applyCalls = 0

    override val deviceId: String get() = device.name

    override suspend fun outboxAfter(afterSeq: Long, limit: Int): List<SyncItem> =
        device.outbox.withIndex().filter { it.index + 1 > afterSeq }.take(limit).map { SyncItem(it.index + 1L, it.value) }

    override suspend fun cursorFrom(peerId: String): Long = cursors[peerId] ?: 0

    override suspend fun applyFromPeer(peerId: String, items: List<SyncItem>, throughSeq: Long) {
        applyCalls++
        items.forEach { device.apply(it.change) }
        cursors[peerId] = maxOf(cursorFrom(peerId), throughSeq)
    }

    override suspend fun recordAcked(peerId: String, seq: Long) {
        acked[peerId] = maxOf(acked[peerId] ?: 0, seq)
    }
}

/**
 * Two sessions joined by a link that can drop, duplicate and reorder frames, and be cut. Frames travel as JSON text
 * through [SyncCodec], so the wire format is exercised too.
 */
class Link(
    val a: SimPeerStore,
    val b: SimPeerStore,
    private val random: Random,
    var dropPercent: Int = 0,
    var duplicatePercent: Int = 0,
) {
    var sessionA = SyncSession(a, b.deviceId)
    var sessionB = SyncSession(b, a.deviceId)
    private val toA = mutableListOf<String>()
    private val toB = mutableListOf<String>()
    var framesDelivered = 0

    /** A new connection: whatever was in flight is lost, the stores keep their cursors. */
    fun reconnect() {
        toA.clear()
        toB.clear()
        sessionA = SyncSession(a, b.deviceId)
        sessionB = SyncSession(b, a.deviceId)
        send(toB, runSuspend { sessionA.start() })
    }

    private fun send(queue: MutableList<String>, frames: List<SyncFrame>) {
        frames.forEach { queue += SyncCodec.encode(it) }
    }

    /** Delivers one frame (a random one, so frames overtake each other), applying the faults. */
    fun step() {
        val toSideA = toA.isNotEmpty() && (toB.isEmpty() || random.nextBoolean())
        val queue = if (toSideA) toA else toB
        if (queue.isEmpty()) return
        val text = queue.removeAt(random.nextInt(queue.size))
        if (random.nextInt(100) < duplicatePercent) queue += text
        if (random.nextInt(100) < dropPercent) return
        framesDelivered++
        val frame = SyncCodec.decode(text)
        if (toSideA) send(toB, runSuspend { sessionA.receive(frame) }) else send(toA, runSuspend { sessionB.receive(frame) })
    }

    /** A timer firing on both sides, and a poll as after a local write. */
    fun timers() {
        send(toB, runSuspend { sessionA.retry() })
        send(toA, runSuspend { sessionB.retry() })
    }

    fun poll() {
        send(toB, runSuspend { sessionA.poll() })
        send(toA, runSuspend { sessionB.poll() })
    }

    val quiet: Boolean get() = toA.isEmpty() && toB.isEmpty()

    val bothIdle: Boolean get() = runSuspend { sessionA.isIdle() && sessionB.isIdle() }
}
