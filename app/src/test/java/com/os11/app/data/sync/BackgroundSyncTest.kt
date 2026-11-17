package com.os11.app.data.sync

import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.app.data.sync.pairing.PairedDesktop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundSyncTest {
    private fun desk(id: String) = PairedDesktop(id, "PC $id", "192.168.1.5", 7411, "ab".repeat(32), null)

    @Test
    fun `nothing paired means nothing is run`() = runBlocking {
        val called = mutableListOf<String>()
        val sync = BackgroundSync(ListDesktopStore()) { id ->
            called += id
            SyncResult.Synced(0, 0)
        }

        assertTrue(sync.runAll().isEmpty())
        assertTrue(called.isEmpty())
    }

    @Test
    fun `every paired computer gets its own session, one after another`() = runBlocking {
        val order = mutableListOf<String>()
        val sync = BackgroundSync(ListDesktopStore(listOf(desk("a"), desk("b")))) { id ->
            order += "start $id"
            order += "end $id"
            SyncResult.Synced(1, 1)
        }

        val results = sync.runAll()

        assertEquals(listOf("start a", "end a", "start b", "end b"), order)
        assertEquals(setOf("a", "b"), results.keys)
    }

    @Test
    fun `a computer that cannot be reached does not stop the next one`() = runBlocking {
        val sync = BackgroundSync(ListDesktopStore(listOf(desk("a"), desk("b")))) { id ->
            if (id == "a") SyncResult.NotReached(Kind.UNREACHABLE) else SyncResult.Synced(2, 3)
        }

        val results = sync.runAll()

        assertEquals(SyncResult.NotReached(Kind.UNREACHABLE), results["a"])
        assertEquals(SyncResult.Synced(2, 3), results["b"])
    }

    @Test
    fun `cancelling the job stops the run instead of being swallowed`() = runBlocking {
        val sync = BackgroundSync(ListDesktopStore(listOf(desk("a")))) { throw CancellationException("job stopped") }

        val thrown = runCatching { sync.runAll() }.exceptionOrNull()

        assertTrue(thrown is CancellationException)
    }

    @Test
    fun `a session that was cut off is tried again, up to three times`() {
        val cut = listOf(SyncResult.Interrupted)
        assertTrue(BackgroundSync.shouldRetry(cut, attempt = 0))
        assertTrue(BackgroundSync.shouldRetry(cut, attempt = 2))
        assertFalse("then it is left to the periodic job", BackgroundSync.shouldRetry(cut, attempt = 3))
    }

    @Test
    fun `one cut-off computer among good ones is enough to try again`() {
        val mixed = listOf(SyncResult.Synced(1, 1), SyncResult.Interrupted, SyncResult.NotReached(Kind.UNREACHABLE))
        assertTrue(BackgroundSync.shouldRetry(mixed, attempt = 0))
    }

    @Test
    fun `nothing else is tried again soon, because it would not change by itself`() {
        listOf(
            SyncResult.Synced(5, 9),
            SyncResult.NotReached(Kind.UNREACHABLE),
            SyncResult.NotReached(Kind.TIMEOUT),
            SyncResult.NotReached(null),
            SyncResult.Refused("auth_failed"),
            SyncResult.ClockMismatch,
            SyncResult.Failed,
            SyncResult.NotPaired,
            SyncResult.AlreadyRunning,
        ).forEach { assertFalse(it.toString(), BackgroundSync.shouldRetry(listOf(it), attempt = 0)) }
        assertFalse(BackgroundSync.shouldRetry(emptyList(), attempt = 0))
    }
}
