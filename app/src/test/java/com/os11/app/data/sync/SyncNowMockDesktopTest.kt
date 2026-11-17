package com.os11.app.data.sync

import com.os11.app.data.RoomDevice
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.lan.LanWebSocketTransport
import com.os11.app.data.sync.lan.PairingRunner
import com.os11.app.data.sync.pairing.DefaultPairedDesktopStore
import com.os11.app.data.sync.pairing.FakeSecretStore
import com.os11.app.data.sync.pairing.LocateDesktop
import com.os11.app.data.sync.pairing.Located
import com.os11.app.data.sync.pairing.OwnDevice
import com.os11.domain.logic.sync.AddressSource
import com.os11.domain.logic.sync.CandidateAddress
import com.os11.domain.logic.sync.DesktopAddress
import com.os11.domain.logic.sync.PairingOutcome
import com.os11.domain.logic.sync.PairingPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The whole "Sync now" path with nothing faked but the camera: a real Room database with the real remote writer on
 * the phone side, the real pairing, pinned-TLS transport, auth gate and session runner, against the Node mock
 * desktop, which is an independent implementation of the protocol. Skipped when Node or the mock's packages are
 * missing.
 */
@RunWith(RobolectricTestRunner::class)
class SyncNowMockDesktopTest {
    private val mock = MockDesktopProcess()
    private lateinit var phone: RoomDevice
    private lateinit var store: DefaultPairedDesktopStore
    private val secrets = FakeSecretStore()

    @Before
    fun setUp() {
        mock.start()
        // The mock stamps its changes with the real time; a phone clock a day behind would (rightly) refuse them.
        phone = RoomDevice("phone-real-1", startMs = System.currentTimeMillis())
        store = DefaultPairedDesktopStore(phone.db, secrets, phone.clock)
    }

    @After
    fun tearDown() {
        mock.stop()
        if (::phone.isInitialized) phone.close()
    }

    private fun real(block: suspend () -> Unit) = runBlocking {
        withContext(Dispatchers.Default) { withTimeout(90_000) { block() } }
    }

    private suspend fun pair() {
        val payload =
            PairingPayload(1, mock.host, mock.port, mock.fingerprint, mock.pairingToken(), mock.deviceId, "Mock")
        val outcome = PairingRunner().pair(
            LanWebSocketTransport(mock.host, mock.port, mock.fingerprint),
            payload,
            phone.id,
            "Pixel",
        )
        assertTrue("pairing failed: $outcome", outcome is PairingOutcome.Paired)
        assertTrue(store.save((outcome as PairingOutcome.Paired).peer).isOk)
    }

    private fun syncNow(): DefaultSyncNow {
        val located = Located(
            listOf(
                CandidateAddress(
                    DesktopAddress(mock.host, mock.port),
                    AddressSource.DISCOVERED,
                    claimsThisDesktop = true,
                ),
            ),
        )
        return DefaultSyncNow(
            store,
            LocateDesktop { located },
            { OwnDevice.Identity(phone.id, "Pixel") },
            { phone.store },
            { host, port, fingerprint -> LanWebSocketTransport(host, port, fingerprint) },
        )
    }

    private fun writeOnPhone(id: String, title: String) = runBlocking {
        val now = phone.clock.nowIso()
        phone.writer.writeTask(
            TaskEntity(id = id, title = title, workspaceId = "ws_default", createdAt = now, updatedAt = now),
        )
    }

    private suspend fun titles() = phone.db.taskDao().getAll().map { it.title }

    @Test
    fun `a sync brings the desktop's tasks into the phone's database and sends the phone's task to the desktop`() =
        real {
            writeOnPhone("task-written-on-the-phone", "Written on the phone")
            pair()

            val result = syncNow().syncNow(mock.deviceId)

            assertTrue("expected a sync, got $result", result is SyncResult.Synced)
            val synced = result as SyncResult.Synced
            assertEquals(3, synced.received)
            assertTrue("the desktop confirmed the phone's change", synced.sentUpTo >= 1)
            val phoneTitles = titles()
            listOf("Mock task 1", "Mock task 2", "Mock task 3", "Written on the phone").forEach {
                assertTrue("$it is in the phone's database: $phoneTitles", it in phoneTitles)
            }
            val applied = mock.waitFor("applied")
            assertEquals(
                listOf("Written on the phone"),
                applied.getValue("titles").jsonArray.map { it.jsonPrimitive.content },
            )
            assertNotNull("the time of the sync was recorded", store.find(mock.deviceId)?.lastConnectedAt)
        }

    @Test
    fun `the desktop's tasks are real tasks on the phone, with their fields and the default workspace`() = real {
        pair()
        syncNow().syncNow(mock.deviceId)

        val task = phone.db.taskDao().getAll().single { it.title == "Mock task 2" }

        assertEquals("ws_default", task.workspaceId)
        assertEquals("area_default", task.areaId)
        assertEquals(false, task.isCompleted)
        assertEquals(false, task.isTrashed)
        assertEquals(2 * 1024, task.sortOrder.toInt())
    }

    @Test
    fun `a second sync moves nothing again`() = real {
        writeOnPhone("task-written-on-the-phone", "Written on the phone")
        pair()
        val sync = syncNow()
        sync.syncNow(mock.deviceId)
        mock.waitFor("applied")

        val again = sync.syncNow(mock.deviceId)
        delay(300)

        assertEquals("nothing new from the desktop", 0, (again as SyncResult.Synced).received)
        assertEquals("each desktop task arrived once", 1, titles().count { it == "Mock task 1" })
        assertEquals("the phone's change arrived once", 1, mock.named("applied").size)
    }

    @Test
    fun `a change made on the phone after the first sync goes over on the next one`() = real {
        pair()
        val sync = syncNow()
        sync.syncNow(mock.deviceId)

        phone.clock.advanceBy(60_000)
        writeOnPhone("second-task", "Written after the first sync")
        sync.syncNow(mock.deviceId)

        val applied = mock.named("applied")
        assertEquals(
            listOf("Written after the first sync"),
            applied.last().getValue("titles").jsonArray.map {
                it.jsonPrimitive.content
            },
        )
    }

    @Test
    fun `a phone whose clock is more than a day behind refuses the batch and says so, without crashing`() = real {
        phone.close()
        phone = RoomDevice("phone-real-1", startMs = System.currentTimeMillis() - 3 * 24 * 3_600_000L)
        store = DefaultPairedDesktopStore(phone.db, secrets, phone.clock)
        pair()

        val result = syncNow().syncNow(mock.deviceId)

        assertEquals(SyncResult.ClockMismatch, result)
        assertTrue("nothing was applied", titles().none { it.startsWith("Mock task") })
        assertNull(
            "no sync time is recorded for a sync that did not happen",
            store.find(mock.deviceId)?.lastConnectedAt,
        )
    }

    @Test
    fun `after unpairing there is nothing to sync with, and the received tasks stay`() = real {
        pair()
        syncNow().syncNow(mock.deviceId)

        store.remove(mock.deviceId)

        assertEquals(SyncResult.NotPaired, syncNow().syncNow(mock.deviceId))
        assertNull(store.find(mock.deviceId))
        assertNull(secrets.values["sync.peer.${mock.deviceId}"])
        assertTrue("the data already received stays", "Mock task 1" in titles())
    }
}
