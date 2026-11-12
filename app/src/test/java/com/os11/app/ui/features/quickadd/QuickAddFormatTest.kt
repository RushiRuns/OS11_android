package com.os11.app.ui.features.quickadd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class QuickAddFormatTest {
    private val today = LocalDate.of(2026, 11, 11)
    private val locale = Locale.US

    private fun plain(text: String?) = text?.replace(' ', ' ')?.replace(' ', ' ')

    @Test
    fun `a date and a time read like the board's pill`() {
        assertEquals("Thu 12 Nov, 5:00 PM", plain(QuickAddFormat.dateTimeLabel("2026-11-12", "17:00", today, locale)))
    }

    @Test
    fun `a date alone and a time alone`() {
        assertEquals("Thu 12 Nov", QuickAddFormat.dateTimeLabel("2026-11-12", null, today, locale))
        assertEquals("9:30 AM", plain(QuickAddFormat.dateTimeLabel(null, "09:30", today, locale)))
    }

    @Test
    fun `another year is shown`() {
        assertEquals("Fri 1 Jan 2027", QuickAddFormat.dateTimeLabel("2027-01-01", null, today, locale))
    }

    @Test
    fun `nothing readable gives nothing`() {
        assertNull(QuickAddFormat.dateTimeLabel(null, null, today, locale))
        assertNull(QuickAddFormat.dateTimeLabel("soon", "later", today, locale))
    }

    @Test
    fun `the date chip inserts the date and the time`() {
        assertEquals("2026-11-12", QuickAddFormat.dateInsertion("2026-11-12", null))
        assertEquals("2026-11-12 17:00", QuickAddFormat.dateInsertion("2026-11-12", "17:00"))
    }

    @Test
    fun `append puts one space between`() {
        assertEquals("@", QuickAddFormat.append("", "@"))
        assertEquals("Call Dana @", QuickAddFormat.append("Call Dana", "@"))
        assertEquals("Call Dana /", QuickAddFormat.append("Call Dana ", "/"))
    }
}
