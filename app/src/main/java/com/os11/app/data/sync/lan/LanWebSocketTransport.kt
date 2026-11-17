package com.os11.app.data.sync.lan

import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.domain.logic.sync.BlobChunk
import com.os11.domain.logic.sync.BlobCodec
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncFrame
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ProtocolException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The real transport (SYNC.md section 9): a `wss://` WebSocket to the paired desktop, trusting only the certificate
 * whose fingerprint came in the QR code. There is no `ws://` path: the URL is always `https`, so a cleartext server
 * cannot be talked to by mistake. Text frames carry the JSON protocol; a binary frame is a chunk of an attachment file.
 */
class LanWebSocketTransport(
    private val host: String,
    private val port: Int,
    fingerprintHex: String,
    private val client: OkHttpClient = PinnedTls.clientFor(fingerprintHex),
) : SyncTransport {

    override suspend fun connect(): SyncConnection {
        val url = try {
            HttpUrl.Builder().scheme("https").host(host).port(port).build()
        } catch (e: IllegalArgumentException) {
            throw TransportException(Kind.PROTOCOL, "Not a usable address: $host:$port", e)
        }
        return suspendCancellableCoroutine { continuation ->
            val connection = OkConnection()
            val socket = client.newWebSocket(
                Request.Builder().url(url).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        connection.socket = webSocket
                        if (continuation.isActive) continuation.resume(connection)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) = connection.onText(text)

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) = connection.onBinary(bytes)

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(NORMAL_CLOSURE, null)
                        connection.finish(null)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = connection.finish(null)

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        val failure = classify(t)
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                failure,
                            )
                        } else {
                            connection.finish(failure)
                        }
                    }
                },
            )
            continuation.invokeOnCancellation { socket.cancel() }
        }
    }

    private class OkConnection : SyncConnection {
        private val channel = Channel<SyncFrame>(Channel.UNLIMITED)

        @Volatile
        var socket: WebSocket? = null

        override val incoming: ReceiveChannel<SyncFrame> get() = channel

        override fun send(frame: SyncFrame): Boolean = when (frame) {
            // a chunk of an attachment file is the one frame that is not JSON (SYNC.md section 9)
            is BlobChunk -> socket?.send(BlobCodec.encode(frame).toByteString()) ?: false
            else -> socket?.send(SyncCodec.encode(frame)) ?: false
        }

        override fun close(reason: String) {
            socket?.close(NORMAL_CLOSURE, reason)
            channel.close()
        }

        fun onText(text: String) {
            if (text.length > MAX_FRAME_CHARS) {
                protocolError(CLOSE_TOO_BIG, "Frame too large")
                return
            }
            val frame = decodeOrNull(text)
            if (frame == null) protocolError(CLOSE_PROTOCOL_ERROR, "Frame not understood") else channel.trySend(frame)
        }

        /**
         * A binary frame is a chunk of a file. One that is not a well-formed chunk is ignored, as the protocol says.
         */
        fun onBinary(bytes: ByteString) {
            if (bytes.size > MAX_BINARY_BYTES) {
                protocolError(CLOSE_TOO_BIG, "Frame too large")
                return
            }
            BlobCodec.decode(bytes.toByteArray())?.let { channel.trySend(it) }
        }

        private fun decodeOrNull(text: String): SyncFrame? = try {
            SyncCodec.decode(text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

        fun finish(cause: TransportException?) {
            channel.close(cause)
        }

        private fun protocolError(code: Int, message: String) {
            socket?.close(code, message)
            channel.close(TransportException(Kind.PROTOCOL, message))
        }
    }

    private companion object {
        const val NORMAL_CLOSURE = 1000
        const val CLOSE_PROTOCOL_ERROR = 1002
        const val CLOSE_TOO_BIG = 1009

        /** A batch is at most 256 KB; a megabyte of text is already a broken or hostile peer. */
        const val MAX_FRAME_CHARS = 1_000_000

        /** A chunk is at most 64 KB plus a short header. */
        const val MAX_BINARY_BYTES = 70 * 1024

        fun classify(t: Throwable): TransportException = when {
            generateSequence(t) { it.cause }.any { it is PinMismatchException } ->
                TransportException(Kind.CERTIFICATE_MISMATCH, "This is not the paired desktop", t)
            t is InterruptedIOException -> TransportException(Kind.TIMEOUT, "The desktop did not answer in time", t)
            t is SSLException || t is ProtocolException ->
                TransportException(Kind.PROTOCOL, "The desktop did not speak the sync protocol", t)
            t is IOException -> TransportException(Kind.UNREACHABLE, "The desktop could not be reached", t)
            else -> TransportException(Kind.UNREACHABLE, t.message ?: "Connection failed", t)
        }
    }
}
