package com.os11.domain.recurrence

import com.os11.domain.logic.recurrence.RepeatTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/** The first day of a repeat set with a time but no date. The computer's `firstRepeatDay` gives the same answers. */
class RepeatTimeFirstDayTest {

    // Sunday 11 October 2026, 10:00
    private val now = LocalDateTime.of(2026, 10, 11, 10, 0)

    @Test
    fun `a time still ahead today is today`() {
        assertEquals("2026-10-11", RepeatTime.firstDay("FREQ=DAILY", "18:00", now))
    }

    @Test
    fun `a time that has passed, or is exactly now, is tomorrow`() {
        assertEquals("2026-10-12", RepeatTime.firstDay("FREQ=DAILY", "09:00", now))
        assertEquals("2026-10-12", RepeatTime.firstDay("FREQ=DAILY", "10:00", now))
    }

    @Test
    fun `a rule that names weekdays moves on to one of them`() {
        assertEquals("2026-10-11", RepeatTime.firstDay("FREQ=WEEKLY;BYDAY=SU", "18:00", now))
        assertEquals("2026-10-12", RepeatTime.firstDay("FREQ=WEEKLY;BYDAY=MO", "09:00", now))
        assertEquals("2026-10-15", RepeatTime.firstDay("FREQ=WEEKLY;BYDAY=TH,FR", "09:00", now))
        assertEquals("2026-10-17", RepeatTime.firstDay("FREQ=WEEKLY;BYDAY=SA", "18:00", now))
    }

    @Test
    fun `a time written with seconds is read too`() {
        assertEquals("2026-10-11", RepeatTime.firstDay("FREQ=DAILY", "18:00:00", now))
    }
}
