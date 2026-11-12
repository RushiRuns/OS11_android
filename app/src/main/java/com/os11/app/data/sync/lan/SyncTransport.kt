package com.os11.app.data.sync.lan

import com.os11.domain.logic.sync.SyncFrame
import kotlinx.coroutines.channels.ReceiveChannel

/** Why a connection could not be made or was lost. The UI maps these to one quiet status line, never a dialog. */
class TransportException(val kind: Kind, message: String, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind {
        /** The server's certificate is not the one in the QR code: not the paired desktop. */
        CERTIFICATE_MISMATCH,

        /** Nothing answered: wrong address, desktop asleep, other Wi-Fi, not a TLS server. */
        UNREACHABLE,
        TIMEOUT,

        /** The other side broke the protocol (not a WebSocket, a frame that does not parse, too large). */
        PROTOCOL,
    }
}

/** One open connection: JSON frames in, JSON frames out. */
interface SyncConnection {
    /**
     * Frames from the peer in arrival order. Ends normally when the peer closes; iterating throws the
     * [TransportException] when the connection fails.
     */
    val incoming: ReceiveChannel<SyncFrame>

    /** Queues [frame]; false when the connection is closed. */
    fun send(frame: SyncFrame): Boolean

    fun close(reason: String = "bye")
}

/** Opens connections to one peer. The protocol above it (pairing, challenge, sync) does not know what carries it. */
interface SyncTransport {
    /** @throws TransportException when the peer cannot be reached or is not who the pairing says it is. */
    suspend fun connect(): SyncConnection
}
