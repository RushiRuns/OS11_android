package com.os11.app.data.sync.lan

import com.os11.domain.logic.sync.PairingClient
import com.os11.domain.logic.sync.PairingOutcome
import com.os11.domain.logic.sync.PairingPayload
import kotlinx.coroutines.withTimeoutOrNull

/**
 * First pairing over a transport pinned to the QR code's fingerprint: send the token, wait for the desktop's answer.
 * It never throws for a network problem; the outcome's code says what went wrong (`certificate_mismatch`,
 * `unreachable`, `timeout`, `protocol`, `closed`, or the desktop's own `otp_invalid` / `otp_expired`). Storing the
 * secret that comes back is the caller's job.
 */
class PairingRunner(private val timeoutMs: Long = DEFAULT_TIMEOUT_MS) {

    suspend fun pair(
        transport: SyncTransport,
        payload: PairingPayload,
        ownDeviceId: String,
        ownDeviceName: String,
    ): PairingOutcome {
        val connection = try {
            transport.connect()
        } catch (e: TransportException) {
            return failure(e)
        }
        return try {
            val client = PairingClient(payload, ownDeviceId, ownDeviceName)
            client.start().forEach { connection.send(it) }
            withTimeoutOrNull(timeoutMs) { await(client, connection) }
                ?: PairingOutcome.Failed("timeout", "The desktop did not answer")
        } catch (e: TransportException) {
            failure(e)
        } finally {
            connection.close()
        }
    }

    private suspend fun await(client: PairingClient, connection: SyncConnection): PairingOutcome {
        for (frame in connection.incoming) {
            client.receive(frame)?.let { return it }
        }
        return PairingOutcome.Failed("closed", "The desktop closed the connection")
    }

    private fun failure(e: TransportException) = PairingOutcome.Failed(e.kind.name.lowercase(), e.message.orEmpty())

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 15_000L
    }
}
