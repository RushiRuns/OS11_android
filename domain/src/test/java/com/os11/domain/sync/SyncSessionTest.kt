package com.os11.domain.sync

import com.os11.domain.logic.sync.Ack
import com.os11.domain.logic.sync.Bye
import com.os11.domain.logic.sync.Changes
import com.os11.domain.logic.sync.ErrorFrame
import com.os11.domain.logic.sync.Hello
import com.os11.domain.logic.sync.HelloAck
import com.os11.domain.logic.sync.Ping
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncSession
import com.os11.domain.time.TestClock
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SyncSessionTest {
    private fun device(name: String) = SimDevice(name, TestClock(1_760_000_000_000L))

    private fun SyncSession.receiveNow(f: com.os11.domain.logic.sync.SyncFrame) = runSuspend { receive(f) }

    private fun SyncSession.retryNow() = runSuspend { retry() }

    private fun title(v: String) = mapOf("title" to JsonPrimitive(v))

    private fun link(a: SimDevice, b: SimDevice) = Link(SimPeerStore(a), SimPeerStore(b), Random(1))

    /** Delivers everything until nothing is in flight; frames overtake each other, so a timer fires now and then. */
    private fun Link.drain() {
        repeat(200) {
            step()
            if (it % 20 == 19) timers()
        }
    }

    @Test
    fun `frames round trip as json with a t field`() {
        val frames = listOf(
            Hello("aaaa0001", 1, 1, 7),
            HelloAck("bbbb0002", 1, 1, 0),
            Ack("b-1-2", 2),
            ErrorFrame("version_mismatch", "Update OS11 on both devices"),
            Ping,
            Bye,
        )
        frames.forEach { assertEquals(it, SyncCodec.decode(SyncCodec.encode(it))) }
        assertTrue(SyncCodec.encode(Ping).contains("\"t\":\"ping\""))
        assertTrue(SyncCodec.encode(Hello("a", 1, 1, 0)).contains("\"t\":\"hello\""))
    }

    @Test
    fun `a change batch round trips with its changes`() {
        val d = device("aaaa0001")
        d.upsert("tasks", "t1", title("x"))
        val frame = Changes("b", 1, 1, listOf(com.os11.domain.logic.sync.SyncItem(1, d.outbox[0])))
        assertEquals(frame, SyncCodec.decode(SyncCodec.encode(frame)))
    }

    @Test
    fun `two devices exchange their changes in one session`() {
        val a = device("aaaa0001")
        val b = device("bbbb0002")
        a.upsert("tasks", "t1", title("from a"))
        b.upsert("tasks", "t2", title("from b"))
        val link = link(a, b)

        link.reconnect()
        link.drain()

        assertEquals(a.snapshot(), b.snapshot())
        assertEquals(setOf("tasks/t1", "tasks/t2"), a.snapshot().visible)
        assertTrue(link.bothIdle)
        assertEquals(1L, link.a.acked["bbbb0002"])
        assertEquals(1L, link.b.acked["aaaa0001"])
    }

    @Test
    fun `a second session sends only what is new`() {
        val a = device("aaaa0001")
        val b = device("bbbb0002")
        a.upsert("tasks", "t1", title("one"))
        val link = link(a, b)
        link.reconnect()
        link.drain()
        val appliedBefore = link.b.applyCalls

        link.reconnect()
        link.drain()
        assertEquals("nothing new, nothing applied", appliedBefore, link.b.applyCalls)

        a.clock.advanceBy(1000)
        a.upsert("tasks", "t1", title("two"))
        link.poll()
        link.drain()
        assertEquals(appliedBefore + 1, link.b.applyCalls)
        assertEquals(a.snapshot(), b.snapshot())
    }

    @Test
    fun `batches respect the item limit and the byte limit`() {
        val a = device("aaaa0001")
        repeat(10) { a.upsert("tasks", "t$it", title("x".repeat(50))) }
        val storeA = SimPeerStore(a)
        val sender = SyncSession(storeA, "bbbb0002", maxBatchItems = 4)

        val first = sender.receiveNow(Hello("bbbb0002", 1, 1, 0)).filterIsInstance<Changes>().single()
        assertEquals(4, first.items.size)

        val tiny = SyncSession(storeA, "bbbb0002", maxBatchBytes = 1)
        val one = tiny.receiveNow(Hello("bbbb0002", 1, 1, 0)).filterIsInstance<Changes>().single()
        assertEquals("an oversized item still goes, alone", 1, one.items.size)
    }

    @Test
    fun `a peer on another version is refused and nothing is applied`() {
        val a = device("aaaa0001")
        val storeA = SimPeerStore(a)
        val session = SyncSession(storeA, "bbbb0002")

        val answer = session.receiveNow(Hello("bbbb0002", 1, 2, 0))

        assertEquals("version_mismatch", (answer.single() as ErrorFrame).code)
        assertEquals(SyncSession.State.REFUSED, session.state)
        assertTrue(session.receiveNow(Changes("x", 1, 1, emptyList())).isEmpty())
    }

    @Test
    fun `a frame from the wrong device is refused`() {
        val session = SyncSession(SimPeerStore(device("aaaa0001")), "bbbb0002")
        assertEquals("unknown_peer", (session.receiveNow(Hello("cccc0003", 1, 1, 0)).single() as ErrorFrame).code)
    }

    @Test
    fun `an ack for an older batch does not move the sender on`() {
        val a = device("aaaa0001")
        repeat(3) { a.upsert("tasks", "t$it", title("x")) }
        val session = SyncSession(SimPeerStore(a), "bbbb0002", maxBatchItems = 1)
        val first = session.receiveNow(Hello("bbbb0002", 1, 1, 0)).filterIsInstance<Changes>().single()

        assertTrue(session.receiveNow(Ack("some-old-batch", 99)).isEmpty())
        assertFalse(runSuspend { session.isIdle() })
        val second = session.receiveNow(Ack(first.batchId, first.toSeq)).filterIsInstance<Changes>().single()
        assertEquals(2L, second.fromSeq)
    }

    @Test
    fun `an unanswered batch is sent again by the timer`() {
        val a = device("aaaa0001")
        a.upsert("tasks", "t1", title("x"))
        val session = SyncSession(SimPeerStore(a), "bbbb0002")
        val sent = session.receiveNow(Hello("bbbb0002", 1, 1, 0)).filterIsInstance<Changes>().single()

        assertEquals(sent, session.retryNow().single())
    }
}
