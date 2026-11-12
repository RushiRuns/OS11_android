@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.time.TestClock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Two devices, a real [com.os11.domain.logic.sync.SyncSession] on each, and a link that drops, duplicates and reorders
 * frames, is cut mid-batch and reconnected while both sides keep writing (SYNC.md section 11, fault injection). When
 * the writing stops and the link is left to settle, both devices must hold identical data.
 */
class SyncFaultConvergenceTest {
    private val fields = listOf("title", "notes", "priority", "bucket", "due_date", "is_completed", "completed_at")

    private fun edits(random: Random): Map<String, JsonElement> =
        fields.shuffled(random).take(1 + random.nextInt(3)).associateWith { JsonPrimitive(random.nextInt(0, 6)) }

    @Suppress("CyclomaticComplexMethod")
    private fun runOnce(seed: Long, dropPercent: Int, duplicatePercent: Int): Boolean {
        val random = Random(seed)
        val a = SimDevice("aaaa0001", TestClock(1_760_000_000_000L + random.nextLong(0, 600_000)))
        val b = SimDevice("bbbb0002", TestClock(1_760_000_000_000L + random.nextLong(0, 600_000)))
        val link = Link(SimPeerStore(a), SimPeerStore(b), random, dropPercent, duplicatePercent)
        link.reconnect()
        var nextId = 0

        repeat(80) {
            val device = if (random.nextBoolean()) a else b
            device.clock.advanceBy(random.nextLong(1, 60_000))
            val known = (a.rows.keys + b.rows.keys).filter { device.has("tasks", it.removePrefix("tasks/")) }
            when {
                random.nextInt(100) < 30 || known.isEmpty() -> device.upsert("tasks", "t${nextId++}", edits(random))
                random.nextInt(100) < 75 -> device.upsert("tasks", known.random(random).removePrefix("tasks/"), edits(random))
                else -> device.delete("tasks", known.random(random).removePrefix("tasks/"))
            }
            link.poll()
            repeat(random.nextInt(0, 6)) { link.step() }
            if (random.nextInt(100) < 20) link.timers()
            if (random.nextInt(100) < 6) link.reconnect() // cut mid-batch
        }

        // Writing stops. Let the link settle: the faults stay on for a while, then the link turns reliable.
        for (round in 1..600) {
            if (round == 300) link.dropPercent = 0
            repeat(4) { link.step() }
            link.timers()
            link.poll()
            if (round > 300 && link.quiet && link.bothIdle) break
        }
        return a.snapshot() == b.snapshot() && link.bothIdle
    }

    @Test
    fun `a clean link converges`() {
        val failures = (1L..500L).filter { !runOnce(it, dropPercent = 0, duplicatePercent = 0) }
        assertEquals("seeds that did not converge: ${failures.take(10)}", 0, failures.size)
    }

    @Test
    fun `a link that drops 25 percent and duplicates 20 percent still converges`() {
        val failures = (1L..2000L).filter { !runOnce(it, dropPercent = 25, duplicatePercent = 20) }
        assertEquals("seeds that did not converge: ${failures.take(10)} (${failures.size} of 2000)", 0, failures.size)
    }

    @Test
    fun `cursors end up equal to the other device's outbox`() {
        val random = Random(7)
        val a = SimDevice("aaaa0001", TestClock(1_760_000_000_000L))
        val b = SimDevice("bbbb0002", TestClock(1_760_000_000_000L))
        val link = Link(SimPeerStore(a), SimPeerStore(b), random, 20, 10)
        repeat(30) { i ->
            val d = if (i % 2 == 0) a else b
            d.clock.advanceBy(1000)
            d.upsert("tasks", "t$i", edits(random))
        }
        link.reconnect()
        repeat(500) {
            link.step()
            link.timers()
            link.poll()
        }
        link.dropPercent = 0
        repeat(300) {
            link.step()
            link.timers()
            link.poll()
        }

        assertEquals(b.outbox.size.toLong(), runSuspend { link.a.cursorFrom("bbbb0002") })
        assertEquals(a.outbox.size.toLong(), runSuspend { link.b.cursorFrom("aaaa0001") })
        assertTrue(link.bothIdle)
    }
}
