package com.os11.app.data.sync.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingMessagesTest {
    private val failureCodes = listOf(
        "otp_invalid", "otp_expired", "certificate_mismatch", "unreachable", "timeout", "closed",
        "device_mismatch", "bad_secret", "protocol", "storage",
    )
    private val badCodes = listOf(
        "not_json", "too_long", "unsupported_version", "bad_host", "bad_port", "bad_fingerprint", "bad_token",
        "bad_device", "own_code",
    )

    @Test
    fun `every failure has a sentence that tells the person what to do and shows no internal code`() {
        (failureCodes + "something_new").forEach { code ->
            val message = PairingMessages.forFailure(code)
            assertTrue(code, message.length in 20..140)
            assertFalse(
                "$code leaks a code word",
                listOf("otp", "fingerprint", "certificate_", "_").any {
                    message.contains(it)
                },
            )
            assertTrue(code, message.endsWith("."))
        }
    }

    @Test
    fun `every bad code has a message and the version and own-code cases differ from the generic one`() {
        badCodes.forEach { assertTrue(PairingMessages.forBadCode(it).isNotBlank()) }
        val generic = PairingMessages.forBadCode("not_json")
        assertEquals(generic, PairingMessages.forBadCode("bad_port"))
        assertNotEquals(generic, PairingMessages.forBadCode("unsupported_version"))
        assertNotEquals(generic, PairingMessages.forBadCode("own_code"))
    }

    @Test
    fun `used, expired and unreachable are told apart`() {
        val messages = listOf("otp_invalid", "otp_expired", "unreachable", "certificate_mismatch", "timeout")
            .map { PairingMessages.forFailure(it) }
        assertEquals(messages.size, messages.toSet().size)
    }
}
