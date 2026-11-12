package com.os11.app.service.goal

import com.os11.domain.logic.okr.DueResult
import com.os11.domain.logic.okr.HabitStats
import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.KeyResultStatus
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveListState
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.PaceResult
import com.os11.domain.logic.okr.PeriodKind

/**
 * What the goals screens show. Plain values, no Room types (Konsist keeps entities out of the UI). Every figure
 * (progress, health, state, due) is computed by `:domain`'s `OkrCalculator`, not by the screens.
 */
data class CheckInItem(
    val id: String,
    val keyResultId: String,
    val checkedInOn: String,
    val value: Double?,
    val status: KeyResultStatus,
    val note: String?,
)

/** A task or project attached to a key result. */
data class LinkedWorkItem(val id: String, val title: String, val isCompleted: Boolean)

data class KeyResultItem(
    val id: String,
    val objectiveId: String,
    val title: String,
    val kind: KeyResultKind,
    val unit: String?,
    val startValue: Double,
    val targetValue: Double,
    val currentValue: Double,
    val status: KeyResultStatus?,
    val progress: Int,
    /** Work key results: how many of the counted items are done. */
    val workDone: Int,
    val workTotal: Int,
    /** Habit key results only. */
    val habit: HabitStats?,
    val lastCheckIn: CheckInItem?,
    /** The newest three, newest first. */
    val recentCheckIns: List<CheckInItem>,
    val linkedTasks: List<LinkedWorkItem>,
    val linkedProjects: List<LinkedWorkItem>,
)

data class ObjectiveItem(
    val id: String,
    val title: String,
    val notes: String?,
    val areaId: String?,
    val periodKind: PeriodKind,
    val periodStart: String,
    val periodEnd: String,
    /** "Q4 2026" for a quarter goal; null for a custom period (the screen formats the two dates). */
    val quarterLabel: String?,
    val cadence: ObjectiveCadence,
    val status: ObjectiveStatus,
    val progress: Int,
    val health: KeyResultStatus?,
    val state: ObjectiveListState?,
    val due: DueResult,
    val pace: PaceResult,
    val keyResults: List<KeyResultItem>,
)

/** The editable fields of a goal. */
data class GoalEdit(
    val title: String,
    val notes: String?,
    val areaId: String?,
    val periodKind: PeriodKind,
    val periodStart: String,
    val periodEnd: String,
    val cadence: ObjectiveCadence,
)

/** The editable fields of a key result. For a habit [target] is days per week; a work key result uses none. */
data class KeyResultEdit(
    val title: String,
    val kind: KeyResultKind,
    val unit: String?,
    val start: Double,
    val target: Double,
)

/** One line of a check-in. [value] is only used by metric key results. */
data class CheckInEntry(val keyResultId: String, val value: Double?, val status: KeyResultStatus, val note: String?)

/** A key result a task can be attached to, as the task sheet's picker lists it. */
data class KeyResultOption(val keyResultId: String, val goalTitle: String, val title: String, val kind: KeyResultKind)

/**
 * What the task sheet needs: the key results of active goals to choose from, a readable "Goal > Key result" label for
 * every key result (a task may already sit on a paused goal's), and which key result each linked task is on.
 */
data class KeyResultChoices(
    val options: List<KeyResultOption> = emptyList(),
    val labelByKeyResult: Map<String, String> = emptyMap(),
    val keyResultByTask: Map<String, String> = emptyMap(),
)
