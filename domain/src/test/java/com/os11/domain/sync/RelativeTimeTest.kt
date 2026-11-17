package com.os11.domain.sync

import com.os11.domain.logic.sync.RelativeTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeTimeTest {
    private val now = 1_760_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    private fun ago(elapsed: Long) = RelativeTime.ago(now - elapsed, now)

    @Test
    fun `under a minute is just now`() {
        assertEquals("just now", ago(0))
        assertEquals("just now", ago(59_999))
    }

    @Test
    fun `minutes, then hours`() {
        assertEquals("1 min ago", ago(minute))
        assertEquals("59 min ago", ago(59 * minute + 59_999))
        assertEquals("1 h ago", ago(hour))
        assertEquals("23 h ago", ago(23 * hour + 59 * minute))
    }

    @Test
    fun `yesterday, then days`() {
        assertEquals("yesterday", ago(day))
        assertEquals("yesterday", ago(2 * day - 1))
        assertEquals("2 days ago", ago(2 * day))
        assertEquals("30 days ago", ago(30 * day))
    }

    @Test
    fun `a moment in the future reads as just now`() {
        assertEquals("just now", RelativeTime.ago(now + 5 * minute, now))
    }
}
