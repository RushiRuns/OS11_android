package com.os11.app.data.sync.pairing

import com.os11.app.data.db.OS11Database
import com.os11.app.data.sync.lan.LanWebSocketTransport
import com.os11.app.data.sync.lan.PairingRunner
import com.os11.app.data.sync.lan.SyncTransport
import com.os11.domain.logic.sync.PairingOutcome
import com.os11.domain.logic.sync.PairingPayload
import com.os11.domain.logic.sync.PairingPayloadResult
import com.os11.domain.logic.sync.PairingPayloads
import com.os11.domain.result.AppResult
import javax.inject.Inject
import javax.inject.Singleton

sealed interface PairingResult {
    data class Paired(val desktop: PairedDesktop) : PairingResult

    /** The scanned text is not a usable OS11 pairing code. [reason] is the code from [PairingPayloads.parse]. */
    data class BadCode(val reason: String) : PairingResult

    /** Pairing was attempted and did not work. [code] is a [PairingRunner] / desktop code such as `otp_expired`. */
    data class Failed(val code: String) : PairingResult
}

/** What the pairing screen needs: a scanned text in, a result out. */
fun interface QrPairing {
    suspend fun pair(qrText: String): PairingResult
}

/** This phone's own identity, as the desktop will see it. */
fun interface OwnDevice {
    suspend fun identity(): Identity

    data class Identity(val id: String, val name: String)
}

fun interface TransportFactory {
    fun create(host: String, port: Int, fingerprint: String): SyncTransport
}

/**
 * Scan to paired: reads the QR text, connects to the desktop pinned to the fingerprint in the code, presents the
 * one-time token, and saves the desktop with its secret. The secret goes to the [PairedDesktopStore] and into no
 * log, no result and no message.
 */
@Singleton
class PairingService @Inject constructor(
    private val store: PairedDesktopStore,
    private val own: OwnDevice,
    private val transports: TransportFactory,
) : QrPairing {

    override suspend fun pair(qrText: String): PairingResult {
        return when (val parsed = PairingPayloads.parse(qrText)) {
            is PairingPayloadResult.Invalid -> PairingResult.BadCode(parsed.reason)
            is PairingPayloadResult.Valid -> pairWith(parsed.payload)
        }
    }

    private suspend fun pairWith(payload: PairingPayload): PairingResult {
        val me = own.identity()
        if (payload.dev == me.id) return PairingResult.BadCode("own_code")
        val transport = transports.create(payload.host, payload.port, payload.fp)
        return when (val outcome = PairingRunner().pair(transport, payload, me.id, me.name)) {
            is PairingOutcome.Failed -> PairingResult.Failed(outcome.code)
            is PairingOutcome.Paired -> save(outcome)
        }
    }

    private suspend fun save(outcome: PairingOutcome.Paired): PairingResult = when (store.save(outcome.peer)) {
        is AppResult.Err -> PairingResult.Failed("storage")
        is AppResult.Ok -> store.find(outcome.peer.deviceId)?.let { PairingResult.Paired(it) }
            ?: PairingResult.Failed("storage")
    }
}

/** The real wiring: the transport of S2b, and the phone's identity from `local_identity`. */
class LanTransportFactory @Inject constructor() : TransportFactory {
    override fun create(host: String, port: Int, fingerprint: String): SyncTransport =
        LanWebSocketTransport(host, port, fingerprint)
}

class LocalIdentityOwnDevice @Inject constructor(private val db: OS11Database) : OwnDevice {
    override suspend fun identity(): OwnDevice.Identity {
        val row = db.localIdentityDao().get()
        return OwnDevice.Identity(row?.id.orEmpty(), row?.displayName ?: "My Android")
    }
}

/** What the person is told: plain words, one sentence plus what to do. Unknown codes fall to the last row. */
object PairingMessages {
    fun forBadCode(reason: String): String = when (reason) {
        "unsupported_version" -> "This code is from a different version of OS11. Update OS11 on both devices."
        "own_code" -> "That is this phone's own code. Scan the code shown on your computer."
        else -> "That is not an OS11 pairing code. Scan the code shown in OS11 on your computer."
    }

    fun forFailure(code: String): String = when (code) {
        "otp_invalid" -> "This code was already used. Show a new code on your computer and scan it."
        "otp_expired" -> "This code has expired. Show a new code on your computer and scan it."
        "certificate_mismatch" ->
            "This does not look like the computer in the code. Show a new code on your computer and try again."
        "unreachable" -> "Could not reach your computer. Check that it is on the same Wi-Fi and that OS11 is open."
        "timeout", "closed" -> "Your computer did not answer. Check that OS11 is open there and try again."
        "device_mismatch", "bad_secret", "protocol" ->
            "Your computer answered in a way this version does not understand. Update OS11 on both devices."
        "storage" -> "Paired, but this phone could not save it. Try again."
        else -> "Pairing did not work. Try again with a new code."
    }
}
