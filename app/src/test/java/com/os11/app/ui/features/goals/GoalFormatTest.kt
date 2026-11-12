package com.os11.app.ui.features.goals

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import com.os11.app.service.goal.ObjectiveItem
import com.os11.domain.logic.okr.DueResult
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveListState
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.PaceResult
import com.os11.domain.logic.okr.PeriodKind
import org.junit.Assert.assertEquals
import org.junit.Test

class GoalFormatTest {
    private val bold = SpanStyle(fontWeight = FontWeight.SemiBold)

    private fun goal(
        status: ObjectiveStatus = ObjectiveStatus.ACTIVE,
        cadence: ObjectiveCadence = ObjectiveCadence.WEEKLY,
        quarter: String? = "Q4 2026",
    ) = ObjectiveItem(
        id = "g",
        title = "Ship v1",
        notes = null,
        areaId = null,
        periodKind = PeriodKind.QUARTER,
        periodStart = "2026-10-01",
        periodEnd = "2026-12-31",
        quarterLabel = quarter,
        cadence = cadence,
        status = status,
        progress = 40,
        health = null,
        state = null,
        due = DueResult(isDue = false, isOverdue = false, dueDate = "2026-11-16", daysOverdue = 0),
        pace = PaceResult(isBehindPace = false, expectedProgress = 40, elapsedRatio = 0.4),
        keyResults = emptyList(),
    )

    @Test
    fun `the quiet line names the quarter and counts active and paused goals`() {
        val goals = listOf(goal(), goal(), goal(ObjectiveStatus.PAUSED), goal(ObjectiveStatus.COMPLETED))
        val line = goalsSubtitle("2026-11-12", goals, bold)
        assertEquals("Q4 2026 · 2 active · 1 paused", line.text)
        assertEquals(1, line.spanStyles.size)
        assertEquals("2 active", line.text.substring(line.spanStyles[0].start, line.spanStyles[0].end))
    }

    @Test
    fun `no active goals says so, and a paused count is left out when there are none`() {
        assertEquals("Q4 2026 · No active goals", goalsSubtitle("2026-11-12", emptyList(), bold).text)
    }

    @Test
    fun `a date that cannot be read leaves the quarter out`() {
        assertEquals("1 active", goalsSubtitle("", listOf(goal()), bold).text)
    }

    @Test
    fun `the meta line is area, period and rhythm`() {
        assertEquals("Work · Q4 2026 · Weekly", goalMeta(goal(), "Work"))
        assertEquals("Q4 2026 · Every 2 weeks", goalMeta(goal(cadence = ObjectiveCadence.BIWEEKLY), null))
    }

    @Test
    fun `a custom period shows both dates`() {
        val line = goalMeta(goal(quarter = null), null)
        assertEquals(true, line.contains(" to ") && line.endsWith("Weekly"))
    }

    @Test
    fun `states map to a warning, a danger or a quiet pill`() {
        assertEquals(StateTone.Warning, stateTone(ObjectiveListState.DUE))
        assertEquals(StateTone.Warning, stateTone(ObjectiveListState.BEHIND_PACE))
        assertEquals(StateTone.Warning, stateTone(ObjectiveListState.AT_RISK))
        assertEquals(StateTone.Danger, stateTone(ObjectiveListState.OVERDUE))
        assertEquals(StateTone.Danger, stateTone(ObjectiveListState.OFF_TRACK))
        assertEquals(StateTone.Quiet, stateTone(ObjectiveListState.PAUSED))
        assertEquals(StateTone.Quiet, stateTone(null))
    }
}
