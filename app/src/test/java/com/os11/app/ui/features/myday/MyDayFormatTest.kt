package com.os11.app.ui.features.myday

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class MyDayFormatTest {
    @Test
    fun `the date reads as weekday day month`() {
        assertEquals("Wed 11 Nov", MyDayFormat.dateLabel("2026-11-11", Locale.US))
    }

    @Test
    fun `an unreadable date is shown as it is`() {
        assertEquals("soon", MyDayFormat.dateLabel("soon", Locale.US))
    }

    @Test
    fun `left counts the open tasks`() {
        assertEquals("3 left", MyDayFormat.leftLabel(total = 5, completed = 2))
    }

    @Test
    fun `left says all done when everything is ticked and nothing when nothing is planned`() {
        assertEquals("All done", MyDayFormat.leftLabel(total = 4, completed = 4))
        assertNull(MyDayFormat.leftLabel(total = 0, completed = 0))
    }

    @Test
    fun `the completed toggle names the count or hides`() {
        assertEquals("Show 2 completed", MyDayFormat.completedToggleLabel(2, shown = false))
        assertEquals("Hide completed", MyDayFormat.completedToggleLabel(2, shown = true))
    }

    @Test
    fun `the fresh start line adds a new day to the date`() {
        assertEquals("Wed 11 Nov · a new day", MyDayFormat.freshStartDateLine("2026-11-11", Locale.US))
    }

    @Test
    fun `the fresh start count says one or many`() {
        assertEquals("1 task from yesterday is still open.", MyDayFormat.staleCountLine(1))
        assertEquals("2 tasks from yesterday are still open.", MyDayFormat.staleCountLine(2))
        assertEquals("12 tasks from yesterday are still open.", MyDayFormat.staleCountLine(12))
    }

    @Test
    fun `the keep button names how many`() {
        assertEquals("Keep it for today", MyDayFormat.keepLabel(1))
        assertEquals("Keep both for today", MyDayFormat.keepLabel(2))
        assertEquals("Keep all 5 for today", MyDayFormat.keepLabel(5))
    }
}
