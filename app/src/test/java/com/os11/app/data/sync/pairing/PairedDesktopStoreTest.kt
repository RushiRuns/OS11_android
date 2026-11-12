package com.os11.app.data.sync.pairing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.DeviceEntity
import com.os11.app.data.db.entities.SyncPeerStateEntity
import com.os11.app.platform.security.SecretStore
import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import com.os11.domain.time.TestClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A [SecretStore] in memory (the Keystore does not exist under Robolectric); [failWrites] simulates a broken one. */
class FakeSecretStore : SecretStore {
    val values = mutableMapOf<String, ByteArray>()
    var failWrites = false

    override suspend fun storeSecret(key: String, secret: ByteArray): AppResult<Unit> {
        if (failWrites) return AppResult.err(AppError.Unexpected(IllegalStateException("keystore unavailable")))
        values[key] = secret
        return AppResult.ok(Unit)
    }

    override suspend fun getSecret(key: String): AppResult<ByteArray?> = AppResult.ok(values[key])

    override suspend fun storeString(key: String, secret: String) = storeSecret(key, secret.toByteArray())

    override suspend fun getString(key: String): AppResult<String?> = AppResult.ok(values[key]?.let { String(it) })

    override suspend fun removeSecret(key: String): AppResult<Unit> {
        values.remove(key)
        return AppResult.ok(Unit)
    }

    override suspend fun hasSecret(key: String) = values.containsKey(key)
}

@RunWith(RobolectricTestRunner::class)
class PairedDesktopStoreTest {
    private lateinit var db: OS11Database
    private val secrets = FakeSecretStore()
    private val clock = TestClock(1_760_000_000_000L)
    private lateinit var store: DefaultPairedDesktopStore

    private val fingerprint = "ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12"

    private fun peer(id: String = "desk-1", name: String = "Krishna's PC", secret: ByteArray = DeviceAuth.newSecret()) =
        PairedPeer(id, name, "192.168.1.20", 7411, fingerprint, secret)

    @Before
    fun setUp() {
        db = OS11Database.buildInMemory(ApplicationProvider.getApplicationContext<Context>())
        runBlocking { DatabaseInitializer.seedDefaults(db, clock) }
        store = DefaultPairedDesktopStore(db, secrets, clock)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `a saved desktop is listed with its address and fingerprint but without its secret`() = runBlocking {
        val secret = DeviceAuth.newSecret()
        assertTrue(store.save(peer(secret = secret)).isOk)

        val listed = store.observe().first().single()
        assertEquals(PairedDesktop("desk-1", "Krishna's PC", "192.168.1.20", 7411, fingerprint, null), listed)
        assertArrayEquals(secret, store.secretOf("desk-1"))
        assertEquals(listed, store.find("desk-1"))
        assertFalse(
            "the secret is not in the database row",
            db.deviceDao().getById("desk-1").toString().contains(DeviceAuth.toHex(secret)),
        )
        assertEquals("desktop", db.deviceDao().getById("desk-1")?.deviceType)
    }

    @Test
    fun `pairing again with the same desktop refreshes it and keeps its sync cursors`() = runBlocking {
        store.save(peer(name = "Old name"))
        db.syncPeerStateDao().upsert(
            SyncPeerStateEntity(peerDeviceId = "desk-1", lastSentSeq = 40, lastReceivedSeq = 25),
        )

        val newSecret = DeviceAuth.newSecret()
        store.save(peer(name = "New name", secret = newSecret))

        assertEquals("New name", store.observe().first().single().name)
        assertArrayEquals("the new secret replaces the old one", newSecret, store.secretOf("desk-1"))
        val cursors = db.syncPeerStateDao().getPeerState("desk-1")
        assertEquals(40L, cursors?.lastSentSeq)
        assertEquals(25L, cursors?.lastReceivedSeq)
    }

    @Test
    fun `removing a desktop forgets its row, its cursors and its secret`() = runBlocking {
        store.save(peer())
        store.save(peer(id = "desk-2", name = "Second"))
        db.syncPeerStateDao().upsert(SyncPeerStateEntity(peerDeviceId = "desk-1", lastSentSeq = 3))

        store.remove("desk-1")

        assertEquals(listOf("desk-2"), store.observe().first().map { it.deviceId })
        assertNull(store.secretOf("desk-1"))
        assertNull(store.find("desk-1"))
        assertNull(db.syncPeerStateDao().getPeerState("desk-1"))
        assertFalse(secrets.hasSecret("sync.peer.desk-1"))
        assertNotNull(store.secretOf("desk-2"))
    }

    @Test
    fun `nothing is saved when the secret cannot be stored`() = runBlocking {
        secrets.failWrites = true

        assertTrue(store.save(peer()).isErr)

        assertNull(db.deviceDao().getById("desk-1"))
        assertTrue(store.observe().first().isEmpty())
    }

    @Test
    fun `only desktops with a stored entry are listed`() = runBlocking {
        val now = clock.nowIso()
        val dao = db.deviceDao()
        dao.upsert(DeviceEntity(id = "phone-9", deviceName = "Other phone", deviceType = "android", createdAt = now))
        dao.upsert(DeviceEntity(id = "ghost", deviceName = "No entry", deviceType = "desktop", createdAt = now))
        store.save(peer())

        assertEquals(listOf("desk-1"), store.observe().first().map { it.deviceId })
        assertNull(store.find("ghost"))
        assertNull(store.find("phone-9"))
    }

    @Test
    fun `the last connection time is recorded`() = runBlocking {
        store.save(peer())
        assertNull(store.find("desk-1")?.lastConnectedAt)

        clock.advanceBy(60_000)
        store.markConnected("desk-1")

        assertEquals(clock.nowIso(), store.find("desk-1")?.lastConnectedAt)
    }

    @Test
    fun `a better address replaces the saved one and the secret and fingerprint stay`() = runBlocking {
        val secret = DeviceAuth.newSecret()
        store.save(peer(secret = secret))

        assertTrue(store.updateAddress("desk-1", "192.168.1.77", 7500).isOk)

        val found = store.find("desk-1")
        assertEquals("192.168.1.77", found?.host)
        assertEquals(7500, found?.port)
        assertEquals(fingerprint, found?.fingerprint)
        assertArrayEquals(secret, store.secretOf("desk-1"))
    }

    @Test
    fun `an address cannot be saved for a desktop that is not paired`() = runBlocking {
        assertTrue(store.updateAddress("stranger", "192.168.1.77", 7500).isErr)
        assertNull(store.find("stranger"))
        assertFalse(secrets.hasSecret("sync.peer.stranger"))
    }

    @Test
    fun `a failing secret store leaves the old address in place`() = runBlocking {
        store.save(peer())
        secrets.failWrites = true

        assertTrue(store.updateAddress("desk-1", "192.168.1.77", 7500).isErr)

        assertEquals("192.168.1.20", store.find("desk-1")?.host)
    }

    @Test
    fun `a damaged entry is treated as not paired instead of crashing`() = runBlocking {
        store.save(peer())
        secrets.values["sync.peer.desk-1"] = "not json".toByteArray()

        assertNull(store.secretOf("desk-1"))
        assertTrue(store.observe().first().isEmpty())
    }
}
