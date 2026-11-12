package com.os11.domain.logic.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the desktop's pairing QR code carries (SYNC.md section 9). [fp] is the certificate's SHA-256, lowercase hex. */
@Serializable
data class PairingPayload(
    val v: Int,
    val host: String,
    val port: Int,
    val fp: String,
    val otp: String,
    val dev: String,
    val name: String = "",
)

sealed interface PairingPayloadResult {
    data class Valid(val payload: PairingPayload) : PairingPayloadResult

    /** [reason] is a stable code for the UI: `too_long`, `not_json`, `unsupported_version`, `bad_host`, `bad_port`,
     *  `bad_fingerprint`, `bad_token` or `bad_device`. */
    data class Invalid(val reason: String) : PairingPayloadResult
}

/** Reads a scanned QR text. The text comes from a camera, so it is size-limited and checked field by field. */
object PairingPayloads {
    const val SUPPORTED_VERSION = 1
    private const val MAX_TEXT = 2048
    private const val MAX_PORT = 65_535
    private const val MAX_NAME = 80
    private const val FINGERPRINT_HEX_LENGTH = 64
    private val json = Json { ignoreUnknownKeys = true }

    @Suppress("ReturnCount", "TooGenericExceptionCaught")
    fun parse(text: String): PairingPayloadResult {
        if (text.length > MAX_TEXT) return PairingPayloadResult.Invalid("too_long")
        val raw = try {
            json.decodeFromString(PairingPayload.serializer(), text)
        } catch (_: Exception) {
            return PairingPayloadResult.Invalid("not_json")
        }
        val fp = raw.fp.replace(":", "").lowercase()
        val reason = when {
            raw.v != SUPPORTED_VERSION -> "unsupported_version"
            raw.host.isBlank() || raw.host.any { it.isWhitespace() || it == '/' } -> "bad_host"
            raw.port !in 1..MAX_PORT -> "bad_port"
            fp.length != FINGERPRINT_HEX_LENGTH || !DeviceAuth.isHex(fp) -> "bad_fingerprint"
            raw.otp.isBlank() -> "bad_token"
            raw.dev.isBlank() -> "bad_device"
            else -> null
        }
        return if (reason != null) {
            PairingPayloadResult.Invalid(reason)
        } else {
            PairingPayloadResult.Valid(raw.copy(fp = fp, name = raw.name.trim().take(MAX_NAME)))
        }
    }
}

/**
 * A desktop this device is now paired with. [secret] is the long-lived device secret: it goes to the SecretStore and
 * nowhere else, so [toString] never shows it.
 */
class PairedPeer(
    val deviceId: String,
    val deviceName: String,
    val host: String,
    val port: Int,
    val fingerprint: String,
    val secret: ByteArray,
) {
    override fun toString() = "PairedPeer(deviceId=$deviceId, deviceName=$deviceName, host=$host:$port)"
}

sealed interface PairingOutcome {
    data class Paired(val peer: PairedPeer) : PairingOutcome

    /** [code] is the server's error code (`otp_invalid`, `otp_expired`, ...) or `device_mismatch` / `bad_secret`. */
    data class Failed(val code: String, val message: String) : PairingOutcome
}

/**
 * The phone's side of first pairing as a state machine: [start] gives the [PairRequest] to send over the pinned
 * connection; [receive] turns the answer into an outcome. Any other frame is ignored (null).
 */
class PairingClient(
    private val payload: PairingPayload,
    private val ownDeviceId: String,
    private val ownDeviceName: String,
) {
    var finished = false
        private set

    fun start(): List<SyncFrame> = listOf(PairRequest(payload.otp, ownDeviceId, ownDeviceName))

    fun receive(frame: SyncFrame): PairingOutcome? {
        if (finished) return null
        val outcome = when (frame) {
            is PairOk -> accept(frame)
            is ErrorFrame -> PairingOutcome.Failed(frame.code, frame.message)
            else -> null
        }
        if (outcome != null) finished = true
        return outcome
    }

    private fun accept(ok: PairOk): PairingOutcome = when {
        ok.deviceId != payload.dev ->
            PairingOutcome.Failed("device_mismatch", "The desktop that answered is not the one in the QR code")
        !DeviceAuth.isHex(ok.deviceSecret) || ok.deviceSecret.length != DeviceAuth.SECRET_BYTES * 2 ->
            PairingOutcome.Failed("bad_secret", "The desktop sent an invalid device secret")
        else -> PairingOutcome.Paired(
            PairedPeer(
                deviceId = ok.deviceId,
                deviceName = ok.deviceName.ifBlank { payload.name },
                host = payload.host,
                port = payload.port,
                fingerprint = payload.fp,
                secret = DeviceAuth.fromHex(ok.deviceSecret),
            ),
        )
    }
}
