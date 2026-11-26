package com.os11.domain.time

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ClockTest {

    private val india = ZoneId.of("Asia/Kolkata")

    private fun clockAt(instant: String) = TestClock(Instant.parse(instant).toEpochMilli())

    @Test
    fun `today is the date in the zone, also while UTC is still the day before`() {
        // 02:00, 07:00 and 23:30 on 25 November in India
        for (instant in listOf("2026-11-24T20:30:00Z", "2026-11-25T01:30:00Z", "2026-11-25T18:00:00Z")) {
            assertEquals(instant, "2026-11-25", clockAt(instant).today(zone = india))
        }
    }

    @Test
    fun `west of UTC today does not run ahead`() {
        // 23:30 on 25 November in New York
        val clock = clockAt("2026-11-26T04:30:00Z")

        assertEquals("2026-11-25", clock.today(zone = ZoneId.of("America/New_York")))
    }

    @Test
    fun `before the day starts it is still the day before`() {
        // 03:59 and 04:00 on 25 November in India
        assertEquals("2026-11-24", clockAt("2026-11-24T22:29:00Z").today("04:00", india))
        assertEquals("2026-11-25", clockAt("2026-11-24T22:30:00Z").today("04:00", india))
    }

    @Test
    fun `a day runs from one local midnight to the next, written like a stored timestamp`() {
        val day = LocalDate.parse("2026-11-25")

        assertEquals("2026-11-24T18:30:00.000Z", DayBounds.startOf(day, india))
        assertEquals("2026-11-25T18:29:59.999Z", DayBounds.endOf(day, india))
    }

    @Test
    fun `a stored timestamp happened on its local day`() {
        assertEquals("2026-11-25", DayBounds.dayOf("2026-11-24T20:30:00.000Z", india))
        assertEquals("2026-11-25", DayBounds.dayOf("2026-11-24T20:30:00Z", india))
        assertEquals("2026-11-25", DayBounds.dayOf("2026-11-25T02:00:00+05:30", india))
        assertEquals("2026-11-25", DayBounds.dayOf("2026-11-25", india))
    }
}
