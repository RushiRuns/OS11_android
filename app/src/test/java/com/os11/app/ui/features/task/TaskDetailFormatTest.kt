package com.os11.app.ui.features.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class TaskDetailFormatTest {
    private val today = LocalDate.of(2026, 11, 11)
    private val locale = Locale.US

    @Test
    fun `no date gives no label`() {
        assertNull(TaskDetailFormat.whenLabel(null, null, today, locale))
        assertNull(TaskDetailFormat.whenLabel("  ", "09:00", today, locale))
    }

    @Test
    fun `today tomorrow and yesterday are named`() {
        assertEquals("Today", TaskDetailFormat.whenLabel("2026-11-11", null, today, locale))
        assertEquals("Tomorrow", TaskDetailFormat.whenLabel("2026-11-12", null, today, locale))
        assertEquals("Yesterday", TaskDetailFormat.whenLabel("2026-11-10", null, today, locale))
    }

    @Test
    fun `other dates show the weekday and the year only when it is not this year`() {
        assertEquals("Mon 16 Nov", TaskDetailFormat.whenLabel("2026-11-16", null, today, locale))
        assertEquals("Fri 1 Jan 2027", TaskDetailFormat.whenLabel("2027-01-01", null, today, locale))
    }

    @Test
    fun `a time follows the day`() {
        val label = TaskDetailFormat.whenLabel("2026-11-11", "09:00", today, locale)
        // Newer JDKs put a narrow no-break space before AM; compare with plain spaces.
        assertEquals("Today · 9:00 AM", label?.replace(' ', ' ')?.replace(' ', ' '))
    }

    @Test
    fun `an unreadable date is shown as stored`() {
        assertEquals("someday", TaskDetailFormat.whenLabel("someday", null, today, locale))
    }

    @Test
    fun `a row says nothing for today without a time and the time for today with one`() {
        assertNull(TaskDetailFormat.rowDueLabel(null, null, "2026-11-11", locale))
        assertNull(TaskDetailFormat.rowDueLabel("2026-11-11", null, "2026-11-11", locale))
        val label = TaskDetailFormat.rowDueLabel("2026-11-11", "15:30", "2026-11-11", locale)
        assertEquals("3:30 PM", label?.replace(' ', ' ')?.replace(' ', ' '))
    }

    @Test
    fun `a row names other days`() {
        assertEquals("Yesterday", TaskDetailFormat.rowDueLabel("2026-11-10", null, "2026-11-11", locale))
        assertEquals("Mon 16 Nov", TaskDetailFormat.rowDueLabel("2026-11-16", null, "2026-11-11", locale))
    }

    @Test
    fun `the goal label splits at the key result`() {
        assertEquals("Ship v1" to "Ten customers", TaskDetailFormat.goalParts("Ship v1 › Ten customers"))
        assertEquals("Ship v1" to null, TaskDetailFormat.goalParts("Ship v1"))
    }

    @Test
    fun `breadcrumb finds the project and its area`() {
        val targets = listOf(
            MoveTarget.Inbox,
            MoveTarget.Area("a1", "Work"),
            MoveTarget.Project("p1", "Launch plan", "a1", "Work"),
            MoveTarget.Area("a2", "Personal"),
            MoveTarget.Project("p2", "Home move", "a2", "Personal"),
            MoveTarget.Project("p3", "Loose", null, null),
        )
        assertEquals(SheetBreadcrumb("Work", "Launch plan", 0), TaskDetailFormat.breadcrumb(null, "p1", targets))
        assertEquals(SheetBreadcrumb("Personal", null, 1), TaskDetailFormat.breadcrumb("a2", null, targets))
        assertEquals(SheetBreadcrumb(null, "Loose", null), TaskDetailFormat.breadcrumb(null, "p3", targets))
        assertNull(TaskDetailFormat.breadcrumb(null, null, targets))
    }
}
