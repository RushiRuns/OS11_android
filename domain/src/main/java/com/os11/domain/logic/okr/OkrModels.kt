package com.os11.domain.logic.okr

/**
 * Goals (objectives and key results). Pure model for the logic ported from the desktop's `shared/utils/okr.ts`.
 * Dates are `YYYY-MM-DD` strings in the user's local calendar, exactly as the desktop stores them.
 */

enum class PeriodKind(val value: String) {
    QUARTER("quarter"),
    CUSTOM("custom"),
    ;

    companion object {
        fun fromValue(value: String?): PeriodKind? = entries.firstOrNull { it.value == value }
    }
}

enum class ObjectiveCadence(val value: String) {
    DAILY("daily"),
    WEEKLY("weekly"),
    BIWEEKLY("biweekly"),
    MONTHLY("monthly"),
    ;

    companion object {
        fun fromValue(value: String?): ObjectiveCadence? = entries.firstOrNull { it.value == value }
    }
}

enum class ObjectiveStatus(val value: String) {
    ACTIVE("active"),
    PAUSED("paused"),
    COMPLETED("completed"),
    ARCHIVED("archived"),
    ;

    companion object {
        fun fromValue(value: String?): ObjectiveStatus? = entries.firstOrNull { it.value == value }
    }
}

enum class KeyResultKind(val value: String) {
    METRIC("metric"),
    WORK("work"),
    HABIT("habit"),
    ;

    companion object {
        fun fromValue(value: String?): KeyResultKind? = entries.firstOrNull { it.value == value }
    }
}

/** Health a person reports at a check-in. Ordered from best to worst. */
enum class KeyResultStatus(val value: String) {
    ON_TRACK("on_track"),
    AT_RISK("at_risk"),
    OFF_TRACK("off_track"),
    ;

    companion object {
        fun fromValue(value: String?): KeyResultStatus? = entries.firstOrNull { it.value == value }
    }
}

/** Why a goal row is highlighted in the list, strongest first (see [objectiveListState]). */
enum class ObjectiveListState {
    PAUSED,
    ENDED,
    OVERDUE,
    DUE,
    OFF_TRACK,
    AT_RISK,
    BEHIND_PACE,
}

data class OkrObjective(
    val id: String,
    val status: ObjectiveStatus,
    val periodStart: String,
    val periodEnd: String,
    val cadence: ObjectiveCadence,
    /**
     * The day the goal was created, when known. The first check-in is counted from the later of this and
     * [periodStart], so a goal made today for a quarter that began weeks ago is not overdue the moment it exists.
     * `null` keeps the desktop's rule (count from [periodStart]).
     */
    val startedOn: String? = null,
)

data class OkrKeyResult(
    val id: String,
    val objectiveId: String,
    val kind: KeyResultKind,
    val startValue: Double = 0.0,
    val targetValue: Double = 0.0,
    val currentValue: Double = 0.0,
    val status: KeyResultStatus? = null,
)

data class OkrCheckIn(val keyResultId: String, val checkedInOn: String)

data class OkrHabitLog(val keyResultId: String, val logDate: String)

/** The few task fields a work key result needs. */
data class WorkTask(
    val id: String,
    val projectId: String?,
    val keyResultId: String?,
    val isCompleted: Boolean,
    val isTrashed: Boolean,
    val parentTaskId: String?,
)

/** The few project fields a work key result needs. */
data class WorkProject(val id: String, val keyResultId: String?, val isArchived: Boolean, val isCompleted: Boolean)

data class QuarterInfo(val year: Int, val quarter: Int, val label: String, val start: String, val end: String)

data class WorkRollup(val done: Int, val total: Int, val progress: Int, val taskIds: List<String>)

data class HabitStats(
    val weekCount: Int,
    val weekStreak: Int,
    val periodCount: Int,
    /** 0.0 to 1.0 */
    val progress: Double,
    /** The seven days ending today, oldest first. */
    val recentDays: List<Boolean>,
)

data class PaceResult(val isBehindPace: Boolean, val expectedProgress: Int, val elapsedRatio: Double)

data class DueResult(val isDue: Boolean, val isOverdue: Boolean, val dueDate: String, val daysOverdue: Int)

/** Everything the goals list and detail screens show, computed in one pass. */
data class OkrMetrics(
    val workRollups: Map<String, WorkRollup>,
    val habitStats: Map<String, HabitStats>,
    val keyResultProgress: Map<String, Int>,
    val objectiveProgress: Map<String, Int>,
    val objectiveHealth: Map<String, KeyResultStatus?>,
    val objectivePace: Map<String, PaceResult>,
    val objectiveDue: Map<String, DueResult>,
    val objectiveState: Map<String, ObjectiveListState?>,
)
