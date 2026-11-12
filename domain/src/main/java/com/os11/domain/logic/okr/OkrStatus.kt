package com.os11.domain.logic.okr

import kotlin.math.roundToInt

/** Health, pace, check-in due dates and the state shown on a goal row. Ported from the desktop's `okr.ts`. */
object OkrStatus {
    /** The first fifth of a period never counts as behind. */
    const val PACE_GRACE = 0.2

    /** Progress may trail the calendar by this many percentage points before a goal counts as behind. */
    const val PACE_TOLERANCE = 0.15

    private const val PERCENT = 100
    private const val BIWEEKLY_DAYS = 14
    private const val WEEKLY_DAYS = 7

    /** The worst status among the key results, or null when none has been checked in yet. */
    fun objectiveHealth(keyResults: List<OkrKeyResult>): KeyResultStatus? {
        val statuses = keyResults.mapNotNull { it.status }
        return when {
            statuses.isEmpty() -> null
            KeyResultStatus.OFF_TRACK in statuses -> KeyResultStatus.OFF_TRACK
            KeyResultStatus.AT_RISK in statuses -> KeyResultStatus.AT_RISK
            else -> KeyResultStatus.ON_TRACK
        }
    }

    fun paceState(objective: OkrObjective, progress: Int, today: String): PaceResult {
        val totalDays = OkrDates.daysInPeriod(objective.periodStart, objective.periodEnd)
        val elapsedDays = when {
            today <= objective.periodStart -> 0
            today >= objective.periodEnd -> totalDays
            else -> OkrDates.daysInPeriod(objective.periodStart, today)
        }
        val elapsedRatio = if (totalDays > 0) elapsedDays.toDouble() / totalDays else 0.0
        val expected = (elapsedRatio * PERCENT).roundToInt()
        if (elapsedRatio <= PACE_GRACE) return PaceResult(false, expected, elapsedRatio)
        return PaceResult(progress < expected - PACE_TOLERANCE * PERCENT, expected, elapsedRatio)
    }

    /** The date the next check-in is expected: one cadence after the last check-in, or after the period start. */
    fun nextCheckInDate(lastCheckIn: String?, periodStart: String, cadence: ObjectiveCadence): String {
        val base = lastCheckIn ?: periodStart
        return when (cadence) {
            ObjectiveCadence.DAILY -> OkrDates.addDays(base, 1)
            ObjectiveCadence.WEEKLY -> OkrDates.addDays(base, WEEKLY_DAYS)
            ObjectiveCadence.BIWEEKLY -> OkrDates.addDays(base, BIWEEKLY_DAYS)
            ObjectiveCadence.MONTHLY -> OkrDates.addMonthsClamped(base, 1)
        }
    }

    fun dueInfo(
        objective: OkrObjective,
        keyResults: List<OkrKeyResult>,
        checkIns: List<OkrCheckIn>,
        today: String,
    ): DueResult {
        if (objective.status != ObjectiveStatus.ACTIVE || keyResults.isEmpty()) {
            return DueResult(isDue = false, isOverdue = false, dueDate = "", daysOverdue = 0)
        }
        val ids = keyResults.map { it.id }.toSet()
        val latest = checkIns.filter { it.keyResultId in ids }.maxOfOrNull { it.checkedInOn }
        val baseline = objective.startedOn?.let { maxOf(it, objective.periodStart) } ?: objective.periodStart
        val next = nextCheckInDate(latest, baseline, objective.cadence)
        val overdue = today > next
        return DueResult(
            isDue = today >= next,
            isOverdue = overdue,
            dueDate = next,
            daysOverdue = if (overdue) OkrDates.daysBetween(next, today) else 0,
        )
    }

    /** Which single reason to show on the row. Earlier reasons win: paused, ended, overdue, due, off track, ... */
    fun objectiveListState(
        objective: OkrObjective,
        health: KeyResultStatus?,
        isBehindPace: Boolean,
        due: DueResult,
        today: String,
    ): ObjectiveListState? = when {
        objective.status == ObjectiveStatus.PAUSED -> ObjectiveListState.PAUSED
        today > objective.periodEnd -> ObjectiveListState.ENDED
        due.isOverdue -> ObjectiveListState.OVERDUE
        due.isDue -> ObjectiveListState.DUE
        health == KeyResultStatus.OFF_TRACK -> ObjectiveListState.OFF_TRACK
        health == KeyResultStatus.AT_RISK -> ObjectiveListState.AT_RISK
        isBehindPace -> ObjectiveListState.BEHIND_PACE
        else -> null
    }
}
