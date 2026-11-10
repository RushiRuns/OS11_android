package com.os11.app.ui.features.task

import com.os11.domain.logic.recurrence.RecurrenceEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The picker builds RFC 5545 rules the existing engine understands, and reads them back as plain words. */
class RecurrenceRulesTest {

    @Test
    fun `an interval of one builds the short rule`() {
        assertEquals("FREQ=DAILY", RecurrenceRules.build(RecurrenceUnit.Day, 1))
        assertEquals("FREQ=WEEKLY", RecurrenceRules.build(RecurrenceUnit.Week, 1))
        assertEquals("FREQ=MONTHLY", RecurrenceRules.build(RecurrenceUnit.Month, 1))
        assertEquals("FREQ=YEARLY", RecurrenceRules.build(RecurrenceUnit.Year, 1))
    }

    @Test
    fun `a longer interval adds INTERVAL`() {
        assertEquals("FREQ=WEEKLY;INTERVAL=2", RecurrenceRules.build(RecurrenceUnit.Week, 2))
        assertEquals("FREQ=DAILY;INTERVAL=10", RecurrenceRules.build(RecurrenceUnit.Day, 10))
    }

    @Test
    fun `an interval below one or above the limit is clamped`() {
        assertEquals("FREQ=DAILY", RecurrenceRules.build(RecurrenceUnit.Day, 0))
        assertEquals("FREQ=DAILY", RecurrenceRules.build(RecurrenceUnit.Day, -5))
        assertEquals("FREQ=DAILY;INTERVAL=99", RecurrenceRules.build(RecurrenceUnit.Day, 500))
    }

    @Test
    fun `labels read as plain words`() {
        assertEquals("Does not repeat", RecurrenceRules.label(null))
        assertEquals("Every day", RecurrenceRules.label("FREQ=DAILY"))
        assertEquals("Every week", RecurrenceRules.label("FREQ=WEEKLY"))
        assertEquals("Every month", RecurrenceRules.label("FREQ=MONTHLY"))
        assertEquals("Every year", RecurrenceRules.label("FREQ=YEARLY"))
        assertEquals("Every 2 weeks", RecurrenceRules.label("FREQ=WEEKLY;INTERVAL=2"))
        assertEquals("Every 3 months", RecurrenceRules.label("RRULE:FREQ=MONTHLY;INTERVAL=3"))
    }

    @Test
    fun `a rule the picker cannot build is shown as custom, never rewritten`() {
        assertEquals("Custom (FREQ=WEEKLY;BYDAY=MO)", RecurrenceRules.label("FREQ=WEEKLY;BYDAY=MO"))
        assertNull(RecurrenceRules.parse("FREQ=WEEKLY;BYDAY=MO"))
    }

    @Test
    fun `parse reads a built rule back`() {
        assertEquals(RecurrenceChoice(RecurrenceUnit.Week, 2), RecurrenceRules.parse("FREQ=WEEKLY;INTERVAL=2"))
        assertEquals(RecurrenceChoice(RecurrenceUnit.Day, 1), RecurrenceRules.parse("FREQ=DAILY"))
        assertNull(RecurrenceRules.parse(null))
        assertNull(RecurrenceRules.parse("nonsense"))
    }

    @Test
    fun `every rule the picker can build is accepted by the recurrence engine`() {
        for (unit in RecurrenceUnit.entries) {
            for (interval in listOf(1, 2, 7, 99)) {
                val rule = RecurrenceRules.build(unit, interval)

                val next = RecurrenceEngine.getNextOccurrence(
                    recurrenceRule = rule,
                    currentDueDate = "2026-11-10",
                    sourceTaskId = "task-1",
                )

                assertNotNull("engine rejected $rule", next)
            }
        }
    }

    @Test
    fun `a two week rule moves the due date by fourteen days`() {
        val next = RecurrenceEngine.getNextOccurrence(
            recurrenceRule = RecurrenceRules.build(RecurrenceUnit.Week, 2),
            currentDueDate = "2026-11-10",
            sourceTaskId = "task-1",
        )

        assertEquals("2026-11-24", next?.nextDueDate)
    }
}
