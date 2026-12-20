package com.os11.app.data.sync.lan

import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.ErrorFrame
import com.os11.domain.logic.sync.PairOk
import com.os11.domain.logic.sync.PairRequest
import com.os11.domain.logic.sync.ServerAuthGate
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncPeerStore
import com.os11.domain.logic.sync.SyncSession
import kotlinx.coroutines.runBlocking
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** The desktop's side: one token that works once, then challenge-response, then sync with its own store. */
class TestDesk(val deviceId: String, val phoneId: String, val otp: String, val store: SyncPeerStore) {
    var secret: ByteArray? = null
    private var tokenUsed = false

    /** Sends what was added to the desktop's outbox over the connection that is open, as after a local write. */
    @Volatile
    var push: () -> Unit = {}
        private set

    fun listener(garbageOnOpen: Boolean = false) = object : WebSocketListener() {
        private val gate = ServerAuthGate(SyncSession(store, phoneId), { id -> if (id == phoneId) secret else null })

        override fun onOpen(webSocket: WebSocket, response: Response) {
            push = {
                synchronized(gate) { runBlocking { gate.poll() } }.forEach { webSocket.send(SyncCodec.encode(it)) }
            }
            if (garbageOnOpen) webSocket.send("this is not json")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = SyncCodec.decode(text)
            val replies = if (frame is PairRequest) {
                pair(frame)
            } else {
                synchronized(gate) { runBlocking { gate.receive(frame) } }
            }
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
