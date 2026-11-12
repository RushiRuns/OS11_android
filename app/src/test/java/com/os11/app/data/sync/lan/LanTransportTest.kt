package com.os11.app.data.sync.lan

import com.os11.app.data.sync.lan.SyncSessionRunner.Config
import com.os11.app.data.sync.lan.SyncSessionRunner.Outcome
import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.domain.logic.sync.ClientAuthGate
import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.ErrorFrame
import com.os11.domain.logic.sync.PairOk
import com.os11.domain.logic.sync.PairRequest
import com.os11.domain.logic.sync.PairingOutcome
import com.os11.domain.logic.sync.PairingPayload
import com.os11.domain.logic.sync.Ping
import com.os11.domain.logic.sync.Pong
import com.os11.domain.logic.sync.ServerAuthGate
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncPeerStore
import com.os11.domain.logic.sync.SyncSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket

/**
 * The transport over a real TLS WebSocket (OkHttp's MockWebServer with a self-signed certificate), with the pairing
 * and sync protocol on top: the same stack the phone will run against the desktop, minus the desktop.
 */
class LanTransportTest {
    private val desktopCertificate = HeldCertificate.Builder().commonName("os11-test-desktop").build()
    private val fingerprint = PinnedTls.fingerprintOf(desktopCertificate.certificate)
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        val tls = HandshakeCertificates.Builder().heldCertificate(desktopCertificate).build()
        server.useHttps(tls.sslSocketFactory(), false)
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /** The desktop's side: one token that works once, then challenge-response, then sync with its own store. */
    private class Desk(val deviceId: String, val phoneId: String, val otp: String, val store: SyncPeerStore) {
        var secret: ByteArray? = null
        private var tokenUsed = false

        fun listener(garbageOnOpen: Boolean = false) = object : WebSocketListener() {
            private val gate = ServerAuthGate(SyncSession(store, phoneId), { id ->
                if (id ==
                    phoneId
                ) {
                    secret
                } else {
                    null
                }
            })

            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (garbageOnOpen) webSocket.send("this is not json")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = SyncCodec.decode(text)
                val replies = if (frame is PairRequest) pair(frame) else runBlocking { gate.receive(frame) }
                replies.forEach { webSocket.send(SyncCodec.encode(it)) }
                if (gate.finished || replies.any { it is ErrorFrame }) webSocket.close(1000, "done")
            }
        }

        private fun pair(request: PairRequest) = if (tokenUsed || request.otp != otp) {
            listOf(ErrorFrame("otp_invalid", "Unknown or used token"))
        } else {
            tokenUsed = true
            secret = DeviceAuth.newSecret()
            listOf(PairOk(deviceId, "Test desk", DeviceAuth.toHex(secret!!)))
        }
    }

    private fun accept(desk: Desk, garbageOnOpen: Boolean = false) {
        server.enqueue(MockResponse().withWebSocketUpgrade(desk.listener(garbageOnOpen)))
    }

    private fun transport(fp: String = fingerprint, port: Int = server.port) =
        LanWebSocketTransport(server.hostName, port, fp)

    private fun payload(otp: String = "tok-1") =
        PairingPayload(1, server.hostName, server.port, fingerprint, otp, "desk-1", "Test desk")

    private fun real(block: suspend () -> Unit) = runBlocking {
        withContext(Dispatchers.Default) { withTimeout(30_000) { block() } }
    }

    private suspend fun connectFailure(transport: LanWebSocketTransport): TransportException = try {
        transport.connect().close()
        error("connected")
    } catch (e: TransportException) {
        e
    }

    @Test
    fun `pairing then a sync session moves changes both ways over real tls`() = real {
        val phoneStore = MemoryPeerStore("phone-1", listOf("from the phone"))
        val deskStore = MemoryPeerStore("desk-1", listOf("from the desk", "second from the desk"))
        val desk = Desk("desk-1", "phone-1", "tok-1", deskStore)

        accept(desk)
        val paired = PairingRunner().pair(transport(), payload(), "phone-1", "Pixel") as PairingOutcome.Paired
        assertEquals("desk-1", paired.peer.deviceId)
        assertArrayEquals(desk.secret, paired.peer.secret)

        accept(desk)
        val connection = transport().connect()
        val gate = ClientAuthGate(SyncSession(phoneStore, "desk-1"), "phone-1", paired.peer.secret)
        val outcome = SyncSessionRunner(
            gate,
            connection,
            Config(tickMs = 20, quietMs = 300, retryEveryMs = 2_000),
        ).run()

        assertEquals(Outcome.Ended, outcome)
        assertEquals(listOf("from the desk", "second from the desk"), phoneStore.appliedTitles())
        assertEquals(listOf("from the phone"), deskStore.appliedTitles())
        assertEquals("the phone confirmed both of the desk's changes", 2L, deskStore.acked["phone-1"])
        assertEquals("the desk confirmed the phone's change", 1L, phoneStore.acked["desk-1"])
    }

    @Test
    fun `a token pairs once and the second try is refused`() = real {
        val desk = Desk("desk-1", "phone-1", "tok-1", MemoryPeerStore("desk-1"))
        accept(desk)
        assertTrue(PairingRunner().pair(transport(), payload(), "phone-1", "Pixel") is PairingOutcome.Paired)

        accept(desk)
        val second = PairingRunner().pair(transport(), payload(), "phone-2", "Other") as PairingOutcome.Failed
        assertEquals("otp_invalid", second.code)
    }

    @Test
    fun `a different certificate is refused before any frame is sent`() = real {
        val desk = Desk("desk-1", "phone-1", "tok-1", MemoryPeerStore("desk-1"))
        accept(desk)

        val failure = connectFailure(transport(fp = "00".repeat(32)))
        assertEquals(Kind.CERTIFICATE_MISMATCH, failure.kind)

        val pairing = PairingRunner().pair(transport(fp = "00".repeat(32)), payload(), "phone-1", "Pixel")
        assertEquals("certificate_mismatch", (pairing as PairingOutcome.Failed).code)
        assertTrue("the token was never presented", desk.secret == null)
    }

    @Test
    fun `a wrong device secret is refused and nothing is applied`() = real {
        val phoneStore = MemoryPeerStore("phone-1", listOf("must not arrive"))
        val deskStore = MemoryPeerStore("desk-1")
        val desk = Desk("desk-1", "phone-1", "tok-1", deskStore)
        desk.secret = DeviceAuth.newSecret()
        accept(desk)

        val gate = ClientAuthGate(SyncSession(phoneStore, "desk-1"), "phone-1", DeviceAuth.newSecret())
        val outcome = SyncSessionRunner(gate, transport().connect(), Config(tickMs = 20)).run()

        assertEquals("auth_failed", (outcome as Outcome.Refused).code)
        assertTrue(deskStore.applied.isEmpty())
    }

    @Test
    fun `nothing listening is unreachable`() = real {
        val freePort = ServerSocket(0).use { it.localPort }
        assertEquals(Kind.UNREACHABLE, connectFailure(transport(port = freePort)).kind)
        val pairing = PairingRunner().pair(transport(port = freePort), payload(), "phone-1", "Pixel")
        assertEquals("unreachable", (pairing as PairingOutcome.Failed).code)
    }

    @Test
    fun `a cleartext server is never talked to`() = real {
        val plain = MockWebServer().apply { start() }
        try {
            plain.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {}))
            val quick = PinnedTls.clientFor(fingerprint, setupTimeoutMs = 1_000)
            // connectFailure fails the test if the connection succeeds, so reaching the assert means it was refused.
            val failure = connectFailure(LanWebSocketTransport(plain.hostName, plain.port, fingerprint, quick))
            assertTrue(failure.kind in setOf(Kind.PROTOCOL, Kind.UNREACHABLE, Kind.TIMEOUT))
        } finally {
            plain.shutdown()
        }
    }

    @Test
    fun `a server that accepts and says nothing times out instead of hanging`() = real {
        ServerSocket(0).use { silent ->
            val quick = PinnedTls.clientFor(fingerprint, setupTimeoutMs = 700)
            val started = System.nanoTime()
            val failure = connectFailure(LanWebSocketTransport("localhost", silent.localPort, fingerprint, quick))
            val tookMs = (System.nanoTime() - started) / 1_000_000
            assertEquals(Kind.TIMEOUT, failure.kind)
            assertTrue("gave up after $tookMs ms", tookMs < 5_000)

            val pairing = PairingRunner().pair(
                LanWebSocketTransport("localhost", silent.localPort, fingerprint, quick),
                payload(),
                "phone-1",
                "Pixel",
            )
            assertEquals("timeout", (pairing as PairingOutcome.Failed).code)
        }
    }

    @Test
    fun `the setup timeout does not cut a connection that is already open`() = real {
        val desk = Desk("desk-1", "phone-1", "tok-1", MemoryPeerStore("desk-1"))
        accept(desk)
        val quick = PinnedTls.clientFor(fingerprint, setupTimeoutMs = 400)
        val connection = LanWebSocketTransport(server.hostName, server.port, fingerprint, quick).connect()

        delay(1_200)
        assertTrue(connection.send(Ping))
        assertEquals(Pong, withTimeout(5_000) { connection.incoming.receive() })
        connection.close()
    }

    @Test
    fun `a frame that does not parse fails the connection as a protocol error`() = real {
        val desk = Desk("desk-1", "phone-1", "tok-1", MemoryPeerStore("desk-1"))
        accept(desk, garbageOnOpen = true)
        val connection = transport().connect()
        val failure = try {
            for (frame in connection.incoming) error("unexpected $frame")
            null
        } catch (e: TransportException) {
            e
        }
        assertEquals(Kind.PROTOCOL, failure?.kind)
        connection.close()
    }
}
