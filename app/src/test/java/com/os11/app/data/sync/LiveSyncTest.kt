package com.os11.app.data.sync

import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.domain.time.TestClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Connections that stay until [drop], or end at once with [answer] when one is set. */
private class FakeSessions(private val time: () -> Long) : LiveSessions {
    val startedAt = mutableListOf<Long>()
    var open = 0
    var writes = 0
    var answer: SyncResult? = null
    private var dropped = CompletableDeferred<Unit>()
    private var inStep: (suspend (SyncResult.Synced) -> Unit)? = null

    override suspend fun stayConnected(
        deviceId: String,
        localWrites: Flow<Unit>,
        onInStep: suspend (SyncResult.Synced) -> Unit,
    ): SyncResult {
        startedAt += time()
        answer?.let { return it }
        dropped = CompletableDeferred()
        inStep = onInStep
        open++
        return try {
            coroutineScope {
                val watching = launch { localWrites.collect { writes++ } }
                onInStep(SyncResult.Synced(0, 0))
                dropped.await()
                watching.cancel()
                SyncResult.Interrupted
            }
        } finally {
            open--
        }
    }

    fun drop() {
        dropped.complete(Unit)
    }

    suspend fun receive(changes: Int) {
        inStep?.invoke(SyncResult.Synced(changes, 0))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LiveSyncTest {
    private val onScreen = MutableStateFlow(false)
    private val store = ListDesktopStore(listOf(desk()))
    private val status = MemoryStatusStore()
    private val outbox = MutableStateFlow(10L)
    private var unmetered = true
    private var arrivals = 0
    private val screen = object : AppOnScreen {
        override val onScreen: Flow<Boolean> = this@LiveSyncTest.onScreen
    }

    private fun desk() = PairedDesktop("desk-1", "PC", "192.168.1.5", 7411, "ab".repeat(32), null)

    private fun TestScope.live(): FakeSessions {
        val sessions = FakeSessions { currentTime }
        val live = LiveSync(
            screen,
            store,
            sessions,
            { outbox },
            { unmetered },
            status,
            { arrivals++ },
            TestClock(1_760_000_000_000L),
        )
        live.start(backgroundScope)
        runCurrent()
        return sessions
    }

    private fun TestScope.advance(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `nothing connects while the app is not on screen`() = runTest {
        val sessions = live()

        advance(120_000)

        assertTrue(sessions.startedAt.isEmpty())
    }

    @Test
    fun `nothing connects when no computer is paired, and pairing connects`() = runTest {
        store.desktops.value = emptyList()
        onScreen.value = true
        val sessions = live()
        advance(60_000)
        assertTrue(sessions.startedAt.isEmpty())

        store.desktops.value = listOf(desk())
        runCurrent()

        assertEquals(1, sessions.open)
    }

    @Test
    fun `opening the app connects at once, and the connection stays`() = runTest {
        val sessions = live()

        onScreen.value = true
        runCurrent()
        advance(600_000)

        assertEquals(listOf(0L), sessions.startedAt)
        assertEquals(1, sessions.open)
        assertEquals(SyncResult.Synced(0, 0), status.recorded.single().second.result)
    }

    @Test
    fun `leaving for a moment keeps the connection, leaving for longer closes it`() = runTest {
        onScreen.value = true
        val sessions = live()

        onScreen.value = false
        advance(5_000)
        onScreen.value = true
        advance(60_000)
        assertEquals("the same connection", 1, sessions.startedAt.size)

        onScreen.value = false
        advance(9_999)
        assertEquals(1, sessions.open)
        advance(2)
        assertEquals(0, sessions.open)
    }

    @Test
    fun `a computer that is not there is tried every 3 seconds, and after a while every 15`() = runTest {
        onScreen.value = true
        val sessions = FakeSessions { currentTime }.also { it.answer = SyncResult.NotReached(Kind.UNREACHABLE) }
        LiveSync(screen, store, sessions, { outbox }, { true }, status, {}, TestClock(0)).start(backgroundScope)
        runCurrent()

        advance(3_000L * 20)

        assertEquals((0..20).map { it * 3_000L }, sessions.startedAt)
        advance(14_999)
        assertEquals(21, sessions.startedAt.size)
        advance(2)
        assertEquals(22, sessions.startedAt.size)
    }

    @Test
    fun `a connection that drops is made again 2 seconds later, and is not recorded as a failure`() = runTest {
        onScreen.value = true
        val sessions = live()

        sessions.drop()
        runCurrent()
        advance(1_999)
        assertEquals(1, sessions.startedAt.size)
        advance(2)

        assertEquals(2, sessions.startedAt.size)
        assertEquals(1, sessions.open)
        assertTrue(status.recorded.all { it.second.result is SyncResult.Synced })
    }

    @Test
    fun `a refusal is recorded and not repeated for a minute`() = runTest {
        onScreen.value = true
        val sessions = FakeSessions { currentTime }.also { it.answer = SyncResult.Refused("auth_failed") }
        LiveSync(screen, store, sessions, { outbox }, { true }, status, {}, TestClock(0)).start(backgroundScope)
        runCurrent()

        advance(59_999)
        assertEquals(1, sessions.startedAt.size)
        advance(2)

        assertEquals(2, sessions.startedAt.size)
        assertEquals(SyncResult.Refused("auth_failed"), status.recorded.first().second.result)
    }

    @Test
    fun `nothing is tried on a metered network, and Wi-Fi is noticed`() = runTest {
        unmetered = false
        onScreen.value = true
        val sessions = live()
        advance(30_000)
        assertTrue(sessions.startedAt.isEmpty())

        unmetered = true
        advance(3_000)

        assertEquals(1, sessions.open)
    }

    @Test
    fun `a write is passed to the connection, and changes from the computer are told on`() = runTest {
        onScreen.value = true
        val sessions = live()

        outbox.value = 11
        runCurrent()
        assertEquals(1, sessions.writes)
        assertEquals(0, arrivals)

        sessions.receive(3)
        assertEquals(1, arrivals)
    }

    @Test
    fun `unpairing closes the connection`() = runTest {
        onScreen.value = true
        val sessions = live()

        store.desktops.value = emptyList()
        runCurrent()

        assertEquals(0, sessions.open)
    }
}
