package com.os11.domain.logic.sync

import kotlin.random.Random

/**
 * How long to wait before the next connection attempt (SYNC.md section 9): 2 s, doubling up to 5 minutes, back to 2 s
 * after a success. A little random spread (up to [jitterPercent] percent less) keeps two devices that lost the link at
 * the same moment from retrying in step. Never shows an error: the caller only waits.
 */
class ReconnectBackoff(
    private val minMs: Long = DEFAULT_MIN_MS,
    private val maxMs: Long = DEFAULT_MAX_MS,
    private val jitterPercent: Int = DEFAULT_JITTER_PERCENT,
    private val random: Random = Random.Default,
) {
    private var failures = 0

    /** The wait after one more failed attempt. */
    fun nextDelayMs(): Long {
        var base = minMs
        repeat(failures) { base = minOf(maxMs, base * 2) }
        failures = minOf(failures + 1, MAX_DOUBLINGS)
        val spread = base * random.nextInt(jitterPercent + 1) / PERCENT
        return base - spread
    }

    /** A session ran: the next failure starts again at the minimum. */
    fun reset() {
        failures = 0
    }

    companion object {
        const val DEFAULT_MIN_MS = 2_000L
        const val DEFAULT_MAX_MS = 5 * 60 * 1000L
        private const val DEFAULT_JITTER_PERCENT = 20
        private const val PERCENT = 100
        private const val MAX_DOUBLINGS = 20
    }
}
