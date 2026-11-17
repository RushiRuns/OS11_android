package com.os11.app.data.sync.lan

import com.os11.domain.logic.sync.BlobChunk
import com.os11.domain.logic.sync.BlobCodec
import com.os11.domain.logic.sync.Ping
import kotlinx.coroutines.Dispatchers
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
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** A chunk of an attachment file is a binary WebSocket frame, both ways, over the same pinned TLS connection. */
class LanBinaryFramesTest {
    private companion object {
        const val NORMAL_CLOSURE = 1000
    }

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

    private fun real(block: suspend () -> Unit) = runBlocking {
        withContext(Dispatchers.Default) { withTimeout(30_000) { block() } }
    }

    @Test
    fun `a chunk is sent and received as a binary frame, and a binary frame that is not a chunk is ignored`() = real {
        val fromPhone = LinkedBlockingQueue<ByteString>()
        val toPhone = BlobChunk("att-1", 65_536, byteArrayOf(1, 2, 3, 4, 5))
        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        // not a chunk: ignored, the connection stays
                        webSocket.send(byteArrayOf(9, 9, 9).toByteString())
                        webSocket.send(BlobCodec.encode(toPhone).toByteString())
                        webSocket.send("""{"t":"ping"}""")
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        fromPhone.add(bytes)
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(NORMAL_CLOSURE, null)
                    }
                },
            ),
        )

        val connection = LanWebSocketTransport(server.hostName, server.port, fingerprint).connect()
        val first = connection.incoming.receive()
        assertTrue("the chunk came first; the garbage was ignored", first is BlobChunk && first.sameAs(toPhone))
        assertEquals(Ping, connection.incoming.receive())

        val answer = BlobChunk("att-1", 0, byteArrayOf(7, 7))
        assertTrue(connection.send(answer))
        val sent = fromPhone.poll(10, TimeUnit.SECONDS)
        assertNotNull("the server received a binary frame", sent)
        assertTrue(BlobCodec.decode(sent!!.toByteArray())!!.sameAs(answer))
        connection.close()
    }
}
