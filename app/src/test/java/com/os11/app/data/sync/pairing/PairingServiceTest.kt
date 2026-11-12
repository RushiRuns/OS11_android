package com.os11.app.data.sync.pairing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.sync.lan.MemoryPeerStore
import com.os11.app.data.sync.lan.PinnedTls
import com.os11.app.data.sync.lan.TestDesk
import com.os11.domain.logic.sync.PairingPayload
import com.os11.domain.time.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.ServerSocket

/** Scan to paired, against a fake desktop on real TLS: the whole path except the camera. */
@RunWith(RobolectricTestRunner::class)
class PairingServiceTest {
    private val certificate = HeldCertificate.Builder().commonName("os11-test-desktop").build()
    private val fingerprint = PinnedTls.fingerprintOf(certificate.certificate)
    private lateinit var server: MockWebServer
    private lateinit var db: OS11Database
    private lateinit var store: DefaultPairedDesktopStore
    private lateinit var service: PairingService
    private val secrets = FakeSecretStore()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        server.start()
        db = OS11Database.buildInMemory(ApplicationProvider.getApplicationContext<Context>())
        val clock = TestClock(1_760_000_000_000L)
        runBlocking { DatabaseInitializer.seedDefaults(db, clock) }
        store = DefaultPairedDesktopStore(db, secrets, clock)
        service = PairingService(store, { OwnDevice.Identity("phone-1", "Pixel") }, LanTransportFactory())
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun qr(otp: String = "tok-1", fp: String = fingerprint, port: Int = server.port, dev: String = "desk-1") =
        Json.encodeToString(
            PairingPayload.serializer(),
            PairingPayload(1, server.hostName, port, fp, otp, dev, "Test desk"),
        )

    private fun desk() = TestDesk("desk-1", "phone-1", "tok-1", MemoryPeerStore("desk-1"))
        .also { server.enqueue(MockResponse().withWebSocketUpgrade(it.listener())) }

    private fun real(block: suspend () -> Unit) = runBlocking {
        withContext(Dispatchers.Default) { withTimeout(30_000) { block() } }
    }

    @Test
    fun `a scanned code pairs the phone and saves the desktop with its secret`() = real {
        val desk = desk()

        val result = service.pair(qr()) as PairingResult.Paired

        assertEquals("desk-1", result.desktop.deviceId)
        assertEquals(fingerprint, result.desktop.fingerprint)
        assertEquals(server.port, result.desktop.port)
        assertArrayEquals(desk.secret, store.secretOf("desk-1"))
        assertEquals(listOf("desk-1"), store.observe().first().map { it.deviceId })
    }

    @Test
    fun `text that is not a pairing code is refused before any connection`() = real {
        assertEquals(PairingResult.BadCode("not_json"), service.pair("https://example.com"))
        assertEquals(PairingResult.BadCode("bad_port"), service.pair(qr(port = 0)))
        assertEquals(PairingResult.BadCode("own_code"), service.pair(qr(dev = "phone-1")))
        assertEquals("no connection was attempted", 0, server.requestCount)
        assertTrue(store.observe().first().isEmpty())
    }

    @Test
    fun `a used token is refused and nothing is saved`() = real {
        val desk = desk()
        server.enqueue(MockResponse().withWebSocketUpgrade(desk.listener()))
        assertTrue(service.pair(qr()) is PairingResult.Paired)
        store.remove("desk-1")

        val again = service.pair(qr())

        assertEquals(PairingResult.Failed("otp_invalid"), again)
        assertNull(store.find("desk-1"))
    }

    @Test
    fun `another computer's certificate is refused and the token is never presented`() = real {
        val desk = desk()

        val result = service.pair(qr(fp = "00".repeat(32)))

        assertEquals(PairingResult.Failed("certificate_mismatch"), result)
        assertNull("the desktop never saw the token", desk.secret)
        assertTrue(store.observe().first().isEmpty())
    }

    @Test
    fun `a computer that cannot be reached is reported as unreachable`() = real {
        val freePort = ServerSocket(0).use { it.localPort }

        assertEquals(PairingResult.Failed("unreachable"), service.pair(qr(port = freePort)))
        assertTrue(store.observe().first().isEmpty())
    }

    @Test
    fun `a storage failure after a good pairing is reported, not hidden`() = real {
        desk()
        secrets.failWrites = true

        assertEquals(PairingResult.Failed("storage"), service.pair(qr()))
        assertTrue(store.observe().first().isEmpty())
    }
}
