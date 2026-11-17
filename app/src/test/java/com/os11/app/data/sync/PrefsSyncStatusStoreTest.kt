package com.os11.app.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.sync.lan.TransportException.Kind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PrefsSyncStatusStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("os11_sync_status", Context.MODE_PRIVATE)
    private val failed = SyncAttempt(1_760_000_000_000L, SyncResult.NotReached(Kind.UNREACHABLE))

    @Before
    fun clear() {
        prefs.edit().clear().commit()
    }

    @Test
    fun `an attempt is still there after the app is closed and opened again`() = runBlocking {
        PrefsSyncStatusStore(context).record("desk-1", failed)

        // a new instance reads the file, the way a new process would
        val reopened = PrefsSyncStatusStore(context)

        assertEquals(failed, reopened.observe().value["desk-1"])
    }

    @Test
    fun `the screens see a new attempt as soon as it is recorded`() = runBlocking {
        val store = PrefsSyncStatusStore(context)
        assertTrue(store.observe().value.isEmpty())

        store.record("desk-1", failed)
        assertEquals(failed, store.observe().value["desk-1"])

        val good = SyncAttempt(failed.atMs + 900_000, SyncResult.Synced(2, 5))
        store.record("desk-1", good)
        assertEquals("the newest attempt replaces the one before", good, store.observe().value["desk-1"])
    }

    @Test
    fun `forgetting a computer removes it from the file too`() = runBlocking {
        val store = PrefsSyncStatusStore(context)
        store.record("desk-1", failed)
        store.record("desk-2", failed)

        store.forget("desk-1")

        assertNull(store.observe().value["desk-1"])
        assertEquals(setOf("desk-2"), PrefsSyncStatusStore(context).observe().value.keys)
    }

    @Test
    fun `entries that do not read back are ignored, not an error`() {
        prefs.edit().putString("a", "garbage").putInt("b", 4).putString("c", "").commit()

        assertTrue(PrefsSyncStatusStore(context).observe().value.isEmpty())
    }

    @Test
    fun `a result that is not an attempt is not written`() = runBlocking {
        val store = PrefsSyncStatusStore(context)

        store.record("desk-1", SyncAttempt(1L, SyncResult.AlreadyRunning))
        store.record("desk-1", SyncAttempt(1L, SyncResult.NotPaired))

        assertTrue(store.observe().value.isEmpty())
        assertTrue(prefs.all.isEmpty())
    }
}
