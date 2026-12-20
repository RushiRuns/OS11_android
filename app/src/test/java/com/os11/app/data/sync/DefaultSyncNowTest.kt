package com.os11.app.data.sync

import com.os11.app.data.sync.lan.LanWebSocketTransport
import com.os11.app.data.sync.lan.MemoryPeerStore
import com.os11.app.data.sync.lan.PinnedTls
import com.os11.app.data.sync.lan.TestDesk
import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.app.data.sync.pairing.LocateDesktop
import com.os11.app.data.sync.pairing.Located
import com.os11.app.data.sync.pairing.OwnDevice
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.domain.logic.sync.AddressSource
import com.os11.domain.logic.sync.CandidateAddress
import com.os11.domain.logic.sync.DesktopAddress
import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket

/** A paired-desktop store in memory that records what `SyncNow` does to it. */
private class RecordingStore(val desktop: PairedDesktop?, private val secret: ByteArray?) : PairedDesktopStore {
    var connected = 0
    var updatedTo: DesktopAddress? = null

    override fun observe(): Flow<List<PairedDesktop>> = flowOf(listOfNotNull(desktop))

    override suspend fun save(peer: PairedPeer): AppResult<Unit> = AppResult.ok(Unit)

    override suspend fun secretOf(deviceId: String) = secret.takeIf { desktop?.deviceId == deviceId }

    override suspend fun find(deviceId: String) = desktop?.takeIf { it.deviceId == deviceId }

    override suspend fun remove(deviceId: String) = Unit

    override suspend fun markConnected(deviceId: String) {
        connected++
    }

    override suspend fun updateAddress(deviceId: String, host: String, port: Int): AppResult<Unit> {
        updatedTo = DesktopAddress(host, port)
        return if (desktop == null) AppResult.err(AppError.NotFound) else AppResult.ok(Unit)
    }
}

/** `SyncNow` against a fake desktop on real TLS, with the real session, gate and runner. */
class DefaultSyncNowTest {
    private val certificate = HeldCertificate.Builder().commonName("os11-test-desktop").build()
    private val fingerprint = PinnedTls.fingerprintOf(certificate.certificate)
    private lateinit var server: MockWebServer
    private val phoneStore = MemoryPeerStore("phone-1", listOf("from the phone"))
    private val deskStore = MemoryPeerStore("desk-1", listOf("from the desk", "second from the desk"))
    private val secret = DeviceAuth.newSecret()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun desktop(host: String = server.hostName, port: Int = server.port, fp: String = fingerprint) =
        PairedDesktop("desk-1", "Desk", host, port, fp, null)

    private fun desk() = TestDesk("desk-1", "phone-1", "tok", deskStore).also { it.secret = secret }

    private fun accept(desk: TestDesk = desk()) {
        server.enqueue(MockResponse().withWebSocketUpgrade(desk.listener()))
    }

    private fun candidates(vararg hostPorts: Pair<String, Int>) = Located(
        hostPorts.mapIndexed { index, (host, port) ->
            CandidateAddress(
                DesktopAddress(host, port),
                if (index == 0) AddressSource.DISCOVERED else AddressSource.LAST_KNOWN,
                claimsThisDesktop = false,
            )
        },
    )

    private fun service(
        store: RecordingStore,
        located: Located,
        attempts: MutableList<Pair<String, Int>> = mutableListOf(),
        locate: LocateDesktop = LocateDesktop { located },
    ) = DefaultSyncNow(
        store,
        locate,
        { OwnDevice.Identity("phone-1", "Pixel") },
        { phoneStore },
        { host, port, fp ->
            attempts += host to port
            LanWebSocketTransport(host, port, fp, PinnedTls.clientFor(fp, setupTimeoutMs = 3_000))
        },
    )

    private fun real(block: suspend CoroutineScope.() -> Unit) = runBlocking {
        withContext(Dispatchers.Default) { withTimeout(60_000) { block() } }
    }

    @Test
    fun `a sync moves changes both ways and records the time`() = real {
        accept()
        val store = RecordingStore(desktop(), secret)

        val result = service(store, candidates(server.hostName to server.port)).syncNow("desk-1")

        assertEquals(SyncResult.Synced(received = 2, sentUpTo = 1), result)
        assertEquals(listOf("from the desk", "second from the desk"), phoneStore.appliedTitles())
        assertEquals(listOf("from the phone"), deskStore.appliedTitles())
        assertEquals(1, store.connected)
        assertNull("the saved address was the one that worked", store.updatedTo)
    }

    @Test
    fun `an address that did not answer is skipped, and the one that worked is remembered`() = real {
        accept()
        val deadPort = ServerSocket(0).use { it.localPort }
        // saved at pairing under another address, so the one that works is worth remembering
        val store = RecordingStore(desktop(port = 1), secret)
        val tried = mutableListOf<Pair<String, Int>>()

        val result = service(
            store,
            candidates(server.hostName to deadPort, server.hostName to server.port),
            tried,
        ).syncNow("desk-1")

        assertTrue(result is SyncResult.Synced)
        assertEquals(listOf(server.hostName to deadPort, server.hostName to server.port), tried)
        assertEquals(DesktopAddress(server.hostName, server.port), store.updatedTo)
    }

    @Test
    fun `nothing answering anywhere is not reached, and nothing is recorded`() = real {
        val dead = ServerSocket(0).use { it.localPort }
        val store = RecordingStore(desktop(port = dead), secret)

        val result = service(store, candidates(server.hostName to dead)).syncNow("desk-1")

        assertEquals(SyncResult.NotReached(Kind.UNREACHABLE), result)
        assertEquals(0, store.connected)
    }

    @Test
    fun `no addresses at all is not reached`() = real {
        assertEquals(
            SyncResult.NotReached(null),
            service(RecordingStore(desktop(), secret), Located(emptyList())).syncNow("desk-1"),
        )
    }

    @Test
    fun `another computer at the address is refused at the handshake`() = real {
        accept()
        val store = RecordingStore(desktop(fp = "00".repeat(32)), secret)

        val result = service(store, candidates(server.hostName to server.port)).syncNow("desk-1")

        assertEquals(SyncResult.NotReached(Kind.CERTIFICATE_MISMATCH), result)
        assertTrue("nothing was sent to it", deskStore.applied.isEmpty())
        assertEquals(0, store.connected)
    }

    @Test
    fun `a secret the desktop does not know is refused and nothing is applied or recorded`() = real {
        accept()
        val store = RecordingStore(desktop(), DeviceAuth.newSecret())

        val result = service(store, candidates(server.hostName to server.port)).syncNow("desk-1")

        assertEquals(SyncResult.Refused("auth_failed"), result)
        assertTrue(phoneStore.applied.isEmpty())
        assertEquals(0, store.connected)
    }

    @Test
    fun `a computer that is not paired is reported as such`() = real {
        assertEquals(SyncResult.NotPaired, service(RecordingStore(null, null), Located(emptyList())).syncNow("desk-1"))
        assertEquals(
            SyncResult.NotPaired,
            service(RecordingStore(desktop(), null), Located(emptyList())).syncNow("desk-1"),
        )
    }

    @Test
    fun `a connection that drops mid-session is interrupted, not a failure of pairing`() = real {
        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        webSocket.close(1011, "going away")
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                    }

                    override fun onOpen(webSocket: WebSocket, response: Response) = Unit
                },
            ),
        )
        val store = RecordingStore(desktop(), secret)

        val result = service(store, candidates(server.hostName to server.port)).syncNow("desk-1")

        assertEquals(SyncResult.Interrupted, result)
        assertEquals(0, store.connected)
    }

    @Test
    fun `at most three addresses are tried`() = real {
        val dead = ServerSocket(0).use { it.localPort }
        val tried = mutableListOf<Pair<String, Int>>()
        val five = candidates(*Array(5) { server.hostName to dead })

        service(RecordingStore(desktop(port = dead), secret), five, tried).syncNow("desk-1")

        assertEquals(3, tried.size)
    }

    @Test
    fun `a second sync while one runs is not started`() = real {
        accept()
        val gate = CompletableDeferred<Located>()
        val store = RecordingStore(desktop(), secret)
        val sync = service(store, Located(emptyList()), locate = { gate.await() })

        assertNull("nothing runs yet", sync.active.value)
        val first = async { sync.syncNow("desk-1") }
        delay(200) // the first one has the lock and waits for the gate
        assertEquals("the screens can see which computer is being synced", "desk-1", sync.active.value)
        val second = sync.syncNow("desk-1")
        assertEquals("the refused second call does not end the first one's activity", "desk-1", sync.active.value)
        gate.complete(candidates(server.hostName to server.port))

        assertEquals(SyncResult.AlreadyRunning, second)
        assertTrue(first.await() is SyncResult.Synced)
        assertNull("done", sync.active.value)
    }

    @Test
    fun `a connection that stays moves changes as they are made, both ways`() = real {
        val desk = desk()
        accept(desk)
        val store = RecordingStore(desktop(), secret)
        val sync = service(store, candidates(server.hostName to server.port))
        val writes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        val inStep = Channel<SyncResult.Synced>(Channel.UNLIMITED)

        val staying = async { sync.stayConnected("desk-1", writes) { inStep.send(it) } }

        assertEquals(SyncResult.Synced(received = 2, sentUpTo = 1), inStep.receive())
        assertEquals("desk-1", sync.connected.value)
        assertNull("nothing is moving, so nothing is shown as running", sync.active.value)
        assertTrue(store.connected > 0)
        assertEquals(SyncResult.AlreadyRunning, sync.syncNow("desk-1"))

        phoneStore.add("written on the phone later")
        writes.emit(Unit)
        assertEquals(SyncResult.Synced(received = 0, sentUpTo = 2), inStep.receive())
        assertEquals("written on the phone later", deskStore.appliedTitles().last())

        deskStore.add("written on the desk later")
        desk.push()
        assertEquals(1, inStep.receive().received)
        assertEquals("written on the desk later", phoneStore.appliedTitles().last())

        // past the time allowed for connecting: a connection that stays is not cut off by it
        delay(4_000)
        assertTrue(staying.isActive)

        sync.interrupt()
        assertEquals(SyncResult.Interrupted, staying.await())
        assertNull(sync.connected.value)

        accept()
        assertTrue("the next sync can start at once", sync.syncNow("desk-1") is SyncResult.Synced)
    }

    @Test
    fun `a connection that stays does not search the network when the saved address answers`() = real {
        accept()
        var searches = 0
        val sync = service(RecordingStore(desktop(), secret), Located(emptyList()), locate = {
            searches++
            Located(emptyList())
        })
        val inStep = CompletableDeferred<Unit>()

        val staying = async { sync.stayConnected("desk-1", emptyFlow()) { inStep.complete(Unit) } }
        inStep.await()
        sync.interrupt()
        staying.await()

        assertEquals(0, searches)
    }

    @Test
    fun `with nothing at the saved address the search finds the computer and its address is remembered`() = real {
        accept()
        val dead = ServerSocket(0).use { it.localPort }
        val store = RecordingStore(desktop(port = dead), secret)
        val sync = service(store, candidates(server.hostName to server.port))
        val inStep = CompletableDeferred<Unit>()

        val staying = async { sync.stayConnected("desk-1", emptyFlow()) { inStep.complete(Unit) } }
        inStep.await()
        assertEquals(DesktopAddress(server.hostName, server.port), store.updatedTo)
        sync.interrupt()
        staying.await()
    }

    @Test
    fun `a computer that is not there is not reached, and nothing stays open`() = real {
        val dead = ServerSocket(0).use { it.localPort }
        val sync = service(RecordingStore(desktop(port = dead), secret), Located(emptyList()))

        val result = sync.stayConnected("desk-1", emptyFlow()) { error("never in step") }

        assertEquals(SyncResult.NotReached(Kind.UNREACHABLE), result)
        assertNull(sync.connected.value)
        assertNull(sync.active.value)
    }

    @Test
    fun `a sync for another computer ends the open connection first`() = real {
        accept()
        val sync = service(RecordingStore(desktop(), secret), Located(emptyList()))
        val inStep = CompletableDeferred<Unit>()
        val staying = async { sync.stayConnected("desk-1", emptyFlow()) { inStep.complete(Unit) } }
        inStep.await()

        assertEquals(SyncResult.NotPaired, sync.syncNow("desk-2"))
        assertEquals(SyncResult.Interrupted, staying.await())
    }

    @Test
    fun `nothing is shown as running after a sync that was cancelled`() = real {
        val gate = CompletableDeferred<Located>()
        val sync = service(RecordingStore(desktop(), secret), Located(emptyList()), locate = { gate.await() })

        val first = async { sync.syncNow("desk-1") }
        delay(200)
        assertEquals("desk-1", sync.active.value)
        first.cancel()
        first.join()

        assertNull(sync.active.value)
        // and the next one can start: the lock was released too
        accept()
        gate.complete(candidates(server.hostName to server.port))
        assertTrue(sync.syncNow("desk-1") is SyncResult.Synced)
    }
}
