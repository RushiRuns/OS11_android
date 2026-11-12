package com.os11.domain.logic.sync

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The challenge-response of SYNC.md section 9. The secret never travels after pairing: the server sends a random
 * nonce and the client answers `HMAC-SHA256(device_secret, nonce_bytes || utf8(client_device_id))`. Nonce, secret and
 * answer are lowercase hex on the wire. The desktop must produce the same bytes; `vectors/sync/auth_vectors.json`
 * holds cases it has to pass.
 */
object DeviceAuth {
    const val SECRET_BYTES = 32
    const val NONCE_BYTES = 32
    private const val HEX_RADIX = 16
    private const val HEX_CHARS_PER_BYTE = 2
    private val random = SecureRandom()

    /** The answer to a challenge, as lowercase hex. [nonceHex] must be valid hex (a malformed nonce throws). */
    fun mac(secret: ByteArray, nonceHex: String, clientDeviceId: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        mac.update(fromHex(nonceHex))
        mac.update(clientDeviceId.toByteArray(Charsets.UTF_8))
        return toHex(mac.doFinal())
    }

    /** True when [answerHex] is the right answer. Compares in constant time; a malformed nonce or answer is false. */
    fun verify(secret: ByteArray, nonceHex: String, clientDeviceId: String, answerHex: String): Boolean {
        if (!isHex(nonceHex) || !isHex(answerHex)) return false
        val expected = mac(secret, nonceHex, clientDeviceId).toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(expected, answerHex.lowercase().toByteArray(Charsets.US_ASCII))
    }

    fun newNonce(): String = randomHex(NONCE_BYTES)

    fun newSecret(): ByteArray = ByteArray(SECRET_BYTES).also { random.nextBytes(it) }

    private fun randomHex(bytes: Int): String = toHex(ByteArray(bytes).also { random.nextBytes(it) })

    fun toHex(bytes: ByteArray): String = buildString(bytes.size * HEX_CHARS_PER_BYTE) {
        bytes.forEach {
            val v = it.toInt() and BYTE_MASK
            append(HEX_DIGITS[v / HEX_RADIX]).append(HEX_DIGITS[v % HEX_RADIX])
        }
    }

    /** Even-length hex only; throws [IllegalArgumentException] otherwise. */
    fun fromHex(hex: String): ByteArray {
        require(isHex(hex)) { "not hex" }
        return ByteArray(hex.length / HEX_CHARS_PER_BYTE) {
            val start = it * HEX_CHARS_PER_BYTE
            hex.substring(start, start + HEX_CHARS_PER_BYTE).toInt(HEX_RADIX).toByte()
        }
    }

    /** True for a non-empty, even-length string of hex digits (either case). */
    fun isHex(text: String): Boolean = text.isNotEmpty() &&
        text.length % HEX_CHARS_PER_BYTE == 0 &&
        text.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }

    private const val HEX_DIGITS = "0123456789abcdef"
    private const val BYTE_MASK = 0xff
}
