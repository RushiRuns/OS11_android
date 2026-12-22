package com.os11.domain.scheduling

import com.os11.domain.logic.scheduling.LateLevel
import com.os11.domain.logic.scheduling.Lateness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatenessTest {
    private val today = "2026-12-22"

    @Test
    fun counts_whole_days_after_the_due_day() {
        assertEquals(1, Lateness.daysLate("2026-12-21", today))
        assertEquals(3, Lateness.daysLate("2026-12-19", today))
        assertEquals(5, Lateness.daysLate("2026-12-17", today))
    }

    @Test
    fun is_zero_for_today_later_no_date_and_unreadable_dates() {
        assertEquals(0, Lateness.daysLate("2026-12-22", today))
        assertEquals(0, Lateness.daysLate("2026-12-25", today))
        assertEquals(0, Lateness.daysLate(null, today))
        assertEquals(0, Lateness.daysLate("someday", today))
        assertEquals(0, Lateness.daysLate("2026-12-21", "not a day"))
    }

    @Test
    fun ignores_the_time_and_crosses_month_and_year_ends() {
        assertEquals(0, Lateness.daysLate("2026-12-22T01:00:00", today))
        assertEquals(22, Lateness.daysLate("2026-11-30", today))
        assertEquals(365, Lateness.daysLate("2025-12-22", today))
    }

    @Test
    fun levels_are_quiet_amber_then_red() {
        assertEquals(
            listOf(
                LateLevel.NONE,
                LateLevel.ONE_DAY,
                LateLevel.FEW_DAYS,
                LateLevel.FEW_DAYS,
                LateLevel.LONG,
                LateLevel.LONG,
            ),
            listOf(0, 1, 2, 4, 5, 30).map { Lateness.level(it) },
        )
    }

    @Test
    fun labels_a_late_task_only() {
        assertEquals("3d late", Lateness.label(3))
        assertNull(Lateness.label(0))
    }
}
