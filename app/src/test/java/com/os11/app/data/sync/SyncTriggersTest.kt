package com.os11.app.data.sync

import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.domain.time.TestClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

private class FakeScheduler(private val time: () -> Long) : SyncScheduler {
    var periodic = 0
    var cancelled = 0
    val requestTimes = mutableListOf<Long>()

    override fun schedulePeriodic() {
        periodic++
    }

    override fun requestSoon() {
        requestTimes += time()
    }

    override fun cancelAll() {
        cancelled++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SyncTriggersTest {
    private val now = 1_760_000_000_000L
    private val minute = 60_000L
    private val clock = TestClock(now)
    private val store = ListDesktopStore()
    private val status = MemoryStatusStore()
    private val outbox = MutableStateFlow(10L)
    private val network = MutableSharedFlow<Unit>(extraBufferCapacity = 16)

    private fun desk(lastSession: Long? = now - 10 * minute) = PairedDesktop(
        "desk-1",
        "PC",
        "192.168.1.5",
        7411,
        "ab".repeat(32),
        lastSession?.let { Instant.ofEpochMilli(it).toString() },
    )

    private fun TestScope.triggers(): Pair<SyncTriggers, FakeScheduler> {
        val scheduler = FakeScheduler { currentTime }
        val triggers = SyncTriggers(
            store,
            status,
            { outbox },
            { network },
            scheduler,
            clock,
        )
        triggers.start(backgroundScope)
        runCurrent()
        return triggers to scheduler
    }

    @Test
    fun `nothing paired schedules nothing and asks for nothing`() = runTest {
        val (_, scheduler) = triggers()

        network.emit(Unit)
        outbox.value = 11
        advanceTimeBy(60_000)

        assertEquals(0, scheduler.periodic)
        assertTrue(scheduler.requestTimes.isEmpty())
    }

    @Test
    fun `pairing schedules the periodic job and unpairing stops everything`() = runTest {
        val (_, scheduler) = triggers()
        assertEquals("nothing is paired at the start, so nothing is left over", 1, scheduler.cancelled)

        store.desktops.value = listOf(desk())
        runCurrent()
        assertEquals(1, scheduler.periodic)

        store.desktops.value = emptyList()
        runCurrent()
        assertEquals(2, scheduler.cancelled)

        network.emit(Unit)
        outbox.value = 11
        advanceTimeBy(60_000)
        assertTrue("an unpaired phone never asks for a session", scheduler.requestTimes.isEmpty())
    }

    @Test
    fun `the network appearing asks for one session after it settles`() = runTest {
        store.desktops.value = listOf(desk(lastSession = null))
        val (_, scheduler) = triggers()

        network.emit(Unit)
        advanceTimeBy(2_999)
        assertTrue(scheduler.requestTimes.isEmpty())
        advanceTimeBy(2)

        assertEquals("a network is a reason even for a computer never reached", listOf(3_000L), scheduler.requestTimes)
    }

    @Test
    fun `a network that flaps asks once`() = runTest {
        store.desktops.value = listOf(desk())
        val (_, scheduler) = triggers()

        repeat(4) {
            network.emit(Unit)
            advanceTimeBy(500)
        }
        advanceTimeBy(30_000)

        assertEquals(1, scheduler.requestTimes.size)
    }

    @Test
    fun `a write asks for a session after two seconds of quiet when the computer was reached lately`() = runTest {
        store.desktops.value = listOf(desk())
        val (_, scheduler) = triggers()

        outbox.value = 11
        advanceTimeBy(1_999)
        assertTrue(scheduler.requestTimes.isEmpty())
        advanceTimeBy(2)

        assertEquals(listOf(2_000L), scheduler.requestTimes)
    }

    @Test
    fun `the outbox as it is at the start is not a write`() = runTest {
        store.desktops.value = listOf(desk())
        val (_, scheduler) = triggers()

        advanceTimeBy(60_000)

        assertTrue(scheduler.requestTimes.isEmpty())
    }

    @Test
    fun `a burst of writes becomes one request`() = runTest {
        store.desktops.value = listOf(desk())
        val (_, scheduler) = triggers()

        for (seq in 11L..20L) {
            outbox.value = seq
            advanceTimeBy(500)
        }
        advanceTimeBy(30_000)

        assertEquals(1, scheduler.requestTimes.size)
    }

    @Test
    fun `a write does not ask when the computer was not reached lately`() = runTest {
        store.desktops.value = listOf(desk(lastSession = now - 31 * minute))
        val (_, scheduler) = triggers()

        outbox.value = 11
        advanceTimeBy(60_000)

        assertTrue("the periodic job will look for it", scheduler.requestTimes.isEmpty())
    }

    @Test
    fun `a write does not ask right after a failed attempt, and does again later`() = runTest {
        store.desktops.value = listOf(desk())
        status.record("desk-1", SyncAttempt(now - minute, SyncResult.NotReached(Kind.UNREACHABLE)))
        val (_, scheduler) = triggers()

        outbox.value = 11
        advanceTimeBy(60_000)
        assertTrue(scheduler.requestTimes.isEmpty())

        clock.advanceBy(5 * minute)
        outbox.value = 12
        advanceTimeBy(60_000)
        assertEquals(1, scheduler.requestTimes.size)
    }

    @Test
    fun `a write and a new network at once ask twice at most, never closer than the gap`() = runTest {
        store.desktops.value = listOf(desk())
        val (_, scheduler) = triggers()

        network.emit(Unit)
        outbox.value = 11
        advanceTimeBy(60_000)

        // the write is ready at 2 s; the network trigger (ready at 3 s) waits for the 15 s gap that follows
        assertEquals(listOf(2_000L, 17_000L), scheduler.requestTimes)
    }

    @Test
    fun `triggers that arrive during the gap become one request after it`() = runTest {
        store.desktops.value = listOf(desk())
        val (_, scheduler) = triggers()

        network.emit(Unit)
        advanceTimeBy(3_001)
        assertEquals(listOf(3_000L), scheduler.requestTimes)

        // three more triggers inside the 15 s gap after that request
        advanceTimeBy(2_000)
        outbox.value = 11
        advanceTimeBy(1_000)
        network.emit(Unit)
        advanceTimeBy(2_000)
        network.emit(Unit)
        advanceTimeBy(1_000)
        assertEquals("the gap is still running", 1, scheduler.requestTimes.size)

        advanceTimeBy(60_000)
        assertEquals("one request as soon as the gap ends", listOf(3_000L, 18_000L), scheduler.requestTimes)
    }

    @Test
    fun `starting twice watches once`() = runTest {
        store.desktops.value = listOf(desk())
        val (triggers, scheduler) = triggers()

        triggers.start(backgroundScope)
        runCurrent()
        outbox.value = 11
        advanceTimeBy(60_000)

        assertEquals(1, scheduler.periodic)
        assertEquals(1, scheduler.requestTimes.size)
    }
}
