package com.os11.domain.sync

import com.os11.domain.logic.sync.ReconnectBackoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ReconnectBackoffTest {
    private fun plain() = ReconnectBackoff(jitterPercent = 0)

    @Test
    fun `waits double from two seconds up to five minutes`() {
        val backoff = plain()
        val waits = List(10) { backoff.nextDelayMs() }
        assertEquals(listOf(2_000L, 4_000, 8_000, 16_000, 32_000, 64_000, 128_000, 256_000, 300_000, 300_000), waits)
    }

    @Test
    fun `a success starts the waits again at two seconds`() {
        val backoff = plain()
        repeat(5) { backoff.nextDelayMs() }
        backoff.reset()
        assertEquals(2_000L, backoff.nextDelayMs())
        assertEquals(4_000L, backoff.nextDelayMs())
    }

    @Test
    fun `jitter only shortens the wait, by at most a fifth`() {
        val backoff = ReconnectBackoff(random = Random(7))
        repeat(200) {
            val ms = backoff.nextDelayMs()
            assertTrue(ms in 1..300_000)
        }
        val first = ReconnectBackoff(random = Random(3)).nextDelayMs()
        assertTrue(first in 1_600..2_000)
    }

    @Test
    fun `it never overflows however many attempts fail`() {
        val backoff = plain()
        repeat(10_000) { backoff.nextDelayMs() }
        assertEquals(300_000L, backoff.nextDelayMs())
    }
}
