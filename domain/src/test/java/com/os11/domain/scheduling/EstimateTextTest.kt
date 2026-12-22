package com.os11.domain.scheduling

import com.os11.domain.logic.scheduling.EstimateText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EstimateTextTest {
    @Test
    fun formats_minutes_hours_and_both() {
        assertEquals("45m", EstimateText.format(45))
        assertEquals("1h", EstimateText.format(60))
        assertEquals("1h 30m", EstimateText.format(90))
        assertEquals("2h 5m", EstimateText.format(125))
    }

    @Test
    fun formats_nothing_for_no_estimate() {
        assertEquals("", EstimateText.format(null))
        assertEquals("", EstimateText.format(0))
    }

    @Test
    fun reads_a_bare_number_as_minutes() {
        assertEquals(90, EstimateText.parse("90"))
        assertEquals(15, EstimateText.parse(" 15 "))
    }

    @Test
    fun reads_units() {
        assertEquals(45, EstimateText.parse("45m"))
        assertEquals(45, EstimateText.parse("45 min"))
        assertEquals(60, EstimateText.parse("1h"))
        assertEquals(120, EstimateText.parse("2 hours"))
        assertEquals(90, EstimateText.parse("1h 30m"))
        assertEquals(90, EstimateText.parse("1h30m"))
        assertEquals(90, EstimateText.parse("1.5h"))
        assertEquals(90, EstimateText.parse("1,5h"))
        assertEquals(75, EstimateText.parse("1H 15M"))
    }

    @Test
    fun reads_a_clock_style_time() {
        assertEquals(90, EstimateText.parse("1:30"))
    }

    @Test
    fun refuses_what_it_cannot_read_zero_and_more_than_a_day() {
        assertNull(EstimateText.parse(""))
        assertNull(EstimateText.parse("abc"))
        assertNull(EstimateText.parse("0"))
        assertNull(EstimateText.parse("-5"))
        assertNull(EstimateText.parse("h"))
        assertNull(EstimateText.parse((EstimateText.MAX_MINUTES + 1).toString()))
        assertEquals(EstimateText.MAX_MINUTES, EstimateText.parse(EstimateText.MAX_MINUTES.toString()))
    }

    @Test
    fun adds_up_estimates_and_ignores_tasks_without_one() {
        assertEquals(75, EstimateText.sum(listOf(30, null, 45)))
        assertEquals(0, EstimateText.sum(emptyList()))
    }
}
