@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.logic.sync.Operation
import com.os11.domain.time.TestClock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.random.Random

/**
 * Two-device simulator (SYNC.md section 11): random sequences of creates, edits and permanent deletes on two devices
 * with their own clocks, changes delivered late, out of order and more than once, and at the end both devices must
 * hold identical data. This tests the merge rules in [com.os11.domain.logic.sync.RemoteApply] before any transport or
 * database exists.
 */
class ConvergenceTest {
    private val fieldPool = listOf("title", "notes", "priority", "bucket", "due_date", "due_time", "is_completed", "completed_at")

    private class World(seed: Long, val deletes: Boolean, val edits: Boolean = true) {
        val random = Random(seed)
        val a = SimDevice("aaaa0001", TestClock(1_760_000_000_000L + random.nextLong(0, 600_000)))
        val b = SimDevice("bbbb0002", TestClock(1_760_000_000_000L + random.nextLong(0, 600_000)))
        val devices = listOf(a, b)
        val delivered = mutableSetOf<String>() // "<change id>@<target>"
        var nextId = 0
    }

    private fun value(random: Random): JsonElement = JsonPrimitive(random.nextInt(0, 6))

    private fun step(w: World) {
        val device = w.devices[w.random.nextInt(2)]
        device.clock.advanceBy(w.random.nextLong(1, 90_000))
        val ids = (w.devices.flatMap { d -> d.rows.keys + d.tombstones.keys }).toSet().filter { "/" in it }
        val roll = w.random.nextInt(100)
        when {
            roll < 25 || ids.isEmpty() -> device.upsert("tasks", "t${w.nextId++}", edits(w, 1 + w.random.nextInt(3)))
            roll < 80 && w.edits -> {
                val key = ids[w.random.nextInt(ids.size)]
                if (device.has("tasks", key.removePrefix("tasks/"))) {
                    device.upsert("tasks", key.removePrefix("tasks/"), edits(w, 1 + w.random.nextInt(3)))
                }
            }
            w.deletes -> {
                val key = ids[w.random.nextInt(ids.size)]
                if (device.has("tasks", key.removePrefix("tasks/"))) device.delete("tasks", key.removePrefix("tasks/"))
            }
        }
        if (w.random.nextInt(100) < 30) deliver(w, all = false)
    }

    private fun edits(w: World, count: Int): Map<String, JsonElement> =
        fieldPool.shuffled(w.random).take(count).associateWith { value(w.random) }

    /** Deliver some (or all) pending changes both ways: shuffled, some more than once. */
    private fun deliver(w: World, all: Boolean) {
        for ((from, to) in listOf(w.a to w.b, w.b to w.a)) {
            val pending = from.outbox.filter { "${it.id}@${to.name}" !in w.delivered }
            val chosen = (if (all) pending else pending.filter { w.random.nextInt(100) < 60 }).shuffled(w.random)
            chosen.forEach { change ->
                to.apply(change)
                if (w.random.nextInt(100) < 15) to.apply(change) // duplicate delivery
                w.delivered += "${change.id}@${to.name}"
            }
            // Re-deliver a few old ones: an old change must never undo a newer one.
            from.outbox.shuffled(w.random).take(2).forEach { to.apply(it) }
        }
    }

    private fun run(seed: Long, deletes: Boolean, edits: Boolean = true): Pair<SimSnapshot, SimSnapshot> {
        val w = World(seed, deletes, edits)
        repeat(60) { step(w) }
        deliver(w, all = true)
        deliver(w, all = true)
        return w.a.snapshot() to w.b.snapshot()
    }

    @Test
    fun `creates and edits converge on any delivery order, with duplicates`() {
        for (seed in 1L..3000L) {
            val (x, y) = run(seed, deletes = false)
            assertEquals("seed $seed", x, y)
        }
    }

    /** The rule exactly as SYNC.md first wrote it: a physical delete that a newer edit can undo. */
    private class LiteralDevice {
        val rows = mutableMapOf<String, MutableMap<String, Pair<JsonElement, Hlc>>>()
        val tombstones = mutableMapOf<String, Hlc>()

        fun apply(c: Change) {
            val key = "${c.entity}/${c.entityId}"
            if (c.operation == Operation.UPSERT) {
                val t = tombstones[key]
                val won = c.fields.filter { (f, w) ->
                    val h = Hlc.parse(w.hlc)
                    (t == null || h > t) && (rows[key]?.get(f)?.second?.let { h > it } ?: true)
                }
                if (won.isNotEmpty()) {
                    tombstones.remove(key)
                    rows.getOrPut(key) { mutableMapOf() }.putAll(won.mapValues { it.value.value to Hlc.parse(it.value.hlc) })
                }
            } else {
                val d = Hlc.parse(requireNotNull(c.deleteHlc))
                if (rows[key]?.values?.none { it.second > d } != false) {
                    rows.remove(key)
                    tombstones[key] = maxOf(d, tombstones[key] ?: d)
                }
            }
        }
    }

    @Test
    fun `the rule as first written does not converge, which is why a deleted row keeps its data`() {
        // A and B both hold task t with a title and notes. B deletes it. Before it hears of that, A edits the title.
        val a = SimDevice("aaaa0001", TestClock(1_760_000_000_000L))
        val b = SimDevice("bbbb0002", TestClock(1_760_000_000_000L))
        a.upsert("tasks", "t", mapOf("title" to JsonPrimitive("a"), "notes" to JsonPrimitive("n")))
        b.apply(a.outbox[0])
        b.clock.advanceBy(1_000)
        b.delete("tasks", "t")
        a.clock.advanceBy(5_000)
        a.upsert("tasks", "t", mapOf("title" to JsonPrimitive("b")))
        val create = a.outbox[0]
        val edit = a.outbox[1]
        val delete = b.outbox[0]

        val literalA = LiteralDevice().also { listOf(create, edit, delete).forEach(it::apply) }
        val literalB = LiteralDevice().also { listOf(create, delete, edit).forEach(it::apply) }
        assertNotEquals("notes survive on A, but not on B", literalA.rows, literalB.rows)

        listOf(create, edit, delete).forEach(a::apply)
        listOf(create, delete, edit).forEach(b::apply)
        assertEquals(a.snapshot(), b.snapshot())
        assertEquals(setOf("tasks/t"), a.snapshot().visible)
    }

    @Test
    fun `creates, edits and permanent deletes converge too`() {
        val failures = (1L..3000L).filter { seed ->
            val (x, y) = run(seed, deletes = true)
            x != y
        }
        assertEquals("seeds that did not converge: ${failures.take(10)} (${failures.size} of 3000)", 0, failures.size)
    }
}
