package com.os11.app.data.sync

import com.os11.app.data.sync.lan.LanWebSocketTransport
import com.os11.app.data.sync.lan.MemoryPeerStore
import com.os11.app.data.sync.lan.PinnedTls
import com.os11.app.data.sync.lan.TestDesk
import com.os11.app.data.sync.pairing.Located
import com.os11.app.data.sync.pairing.OwnDevice
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.domain.logic.sync.AddressSource
import com.os11.domain.logic.sync.CandidateAddress
import com.os11.domain.logic.sync.DesktopAddress
import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.result.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A big first sync over real TLS whose connection is cut in the middle (the desktop goes to sleep, the Wi-Fi blips),
 * then a second sync: nothing may be lost and nothing may be applied twice (SYNC.md section 8, "Batching").
 */
class SyncResumeTest {
    private val certificate = HeldCertificate.Builder().commonName("os11-test-desktop").build()
    private val fingerprint = PinnedTls.fingerprintOf(certificate.certificate)
    private lateinit var server: MockWebServer
    private val titles = List(450) { "task $it" } // three batches of at most 200
    private val phoneStore = MemoryPeerStore("phone-1", titles)
    private val deskStore = MemoryPeerStore("desk-1")
    private val secret = DeviceAuth.newSecret()
    private val desk = TestDesk("desk-1", "phone-1", "tok", deskStore).also { it.secret = secret }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private val desktop get() = PairedDesktop("desk-1", "Desk", server.hostName, server.port, fingerprint, null)

    private val store = object : PairedDesktopStore {
        override fun observe(): Flow<List<PairedDesktop>> = flowOf(listOf(desktop))

        override suspend fun save(peer: PairedPeer) = AppResult.ok(Unit)

        override suspend fun secretOf(deviceId: String) = secret

        override suspend fun find(deviceId: String) = desktop

        override suspend fun remove(deviceId: String) = Unit

        override suspend fun markConnected(deviceId: String) = Unit

        override suspend fun updateAddress(deviceId: String, host: String, port: Int) = AppResult.ok(Unit)
    }

    private fun sync() = DefaultSyncNow(
        store,
        {
            Located(
                listOf(CandidateAddress(DesktopAddress(server.hostName, server.port), AddressSource.LAST_KNOWN, false)),
            )
        },
        { OwnDevice.Identity("phone-1", "Pixel") },
        { phoneStore },
        { host, port, fp -> LanWebSocketTransport(host, port, fp, PinnedTls.clientFor(fp, setupTimeoutMs = 3_000)) },
    )

    /** The desktop as usual, except that it hangs up (no goodbye) once [cutAfter] batches have arrived. */
    private fun cuttingAfter(cutAfter: Int): WebSocketListener {
        val inner = desk.listener()
        var batches = 0
        return object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                inner.onMessage(webSocket, text)
                if (text.contains("\"t\":\"changes\"") && ++batches == cutAfter) webSocket.cancel()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                inner.onClosing(webSocket, code, reason)
            }
        }
    }

    private fun real(block: suspend () -> Unit) = runBlocking {
        withContext(Dispatchers.Default) { withTimeout(60_000) { block() } }
    }

    @Test
    fun `a first sync cut off after two of three batches picks up at the third and loses nothing`() = real {
        server.enqueue(MockResponse().withWebSocketUpgrade(cuttingAfter(cutAfter = 2)))
        server.enqueue(MockResponse().withWebSocketUpgrade(desk.listener()))
        val sync = sync()

        val first = sync.syncNow("desk-1")

        assertEquals("the screens say it was interrupted, not that it failed", SyncResult.Interrupted, first)
        val afterCut = deskStore.appliedTitles().size
        assertTrue("at least the first batch was applied before the cut: $afterCut", afterCut >= 200)

        val second = sync.syncNow("desk-1")

        assertTrue(second is SyncResult.Synced)
        assertEquals("every task arrived", titles, deskStore.appliedTitles().distinct())
        assertEquals("and none was applied twice", titles.size, deskStore.appliedTitles().size)
        assertEquals("the phone knows everything was acknowledged", 450L, phoneStore.acked["desk-1"])
    }

    @Test
    fun `a sync cut off before anything was acknowledged just starts again from the beginning`() = real {
        server.enqueue(MockResponse().withWebSocketUpgrade(cuttingAfter(cutAfter = 1)))
        server.enqueue(MockResponse().withWebSocketUpgrade(desk.listener()))
        val sync = sync()

        assertEquals(SyncResult.Interrupted, sync.syncNow("desk-1"))
        assertTrue(sync.syncNow("desk-1") is SyncResult.Synced)

        assertEquals(titles, deskStore.appliedTitles())
    }
}
