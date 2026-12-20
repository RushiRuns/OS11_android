package com.os11.app.data.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ManualSyncTest {
    @Test
    fun `starting returns at once and the sync runs on its own`() = runTest {
        val release = CompletableDeferred<Unit>()
        val ran = mutableListOf<String>()
        val syncNow = SyncNow { id ->
            ran += id
            release.await()
            SyncResult.Synced(0, 0)
        }
        val manual = AppScopeManualSync(syncNow, StandardTestDispatcher(testScheduler))

        manual.start("desk-1")
        assertTrue("start does not wait for the session", ran.isEmpty())

        testScheduler.runCurrent()
        assertEquals(listOf("desk-1"), ran)
        release.complete(Unit)
        testScheduler.runCurrent()
    }

    @Test
    fun `an open connection makes way before the person's sync runs`() = runTest {
        val order = mutableListOf<String>()
        val syncNow = SyncNow { id ->
            order += "sync $id"
            SyncResult.Synced(0, 0)
        }
        val live = FakeLiveConnection { order += "interrupt" }
        val manual = AppScopeManualSync(syncNow, StandardTestDispatcher(testScheduler), live)

        manual.start("desk-1")
        testScheduler.runCurrent()

        assertEquals(listOf("interrupt", "sync desk-1"), order)
    }

    @Test
    fun `a sync that blows up does not end the app or stop the next one`() = runTest {
        val ran = mutableListOf<String>()
        val syncNow = SyncNow { id ->
            ran += id
            if (id == "bad") error("unexpected") else SyncResult.Synced(0, 0)
        }
        val manual = AppScopeManualSync(syncNow, StandardTestDispatcher(testScheduler))

        manual.start("bad")
        manual.start("desk-1")
        testScheduler.runCurrent()

        assertEquals(listOf("bad", "desk-1"), ran)
    }
}
