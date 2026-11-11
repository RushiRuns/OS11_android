package com.os11.domain.logic.okr

/** What is wrong with a goal or key result form. The app turns each into a message; the domain has no strings. */
enum class OkrValidationError {
    GOAL_TITLE_BLANK,
    PERIOD_DATES_MISSING,
    PERIOD_END_BEFORE_START,
    KEY_RESULT_TITLE_BLANK,
    METRIC_TARGET_EQUALS_START,
    HABIT_DAYS_OUT_OF_RANGE,
}

object OkrValidation {
    private const val MIN_HABIT_DAYS = 1.0
    private const val MAX_HABIT_DAYS = 7.0

    /** The first problem with a goal, or null when it is fine. Dates are `YYYY-MM-DD` or blank. */
    fun validateObjective(title: String, periodStart: String?, periodEnd: String?): OkrValidationError? = when {
        title.isBlank() -> OkrValidationError.GOAL_TITLE_BLANK
        periodStart.isNullOrBlank() || periodEnd.isNullOrBlank() -> OkrValidationError.PERIOD_DATES_MISSING
        periodEnd < periodStart -> OkrValidationError.PERIOD_END_BEFORE_START
        else -> null
    }

    /** The first problem with a key result, or null. For a habit, [target] is days per week. */
    fun validateKeyResult(title: String, kind: KeyResultKind, start: Double, target: Double): OkrValidationError? =
        when {
            title.isBlank() -> OkrValidationError.KEY_RESULT_TITLE_BLANK
            kind == KeyResultKind.METRIC && start == target -> OkrValidationError.METRIC_TARGET_EQUALS_START
            kind == KeyResultKind.HABIT && (target < MIN_HABIT_DAYS || target > MAX_HABIT_DAYS) ->
                OkrValidationError.HABIT_DAYS_OUT_OF_RANGE
            else -> null
        }
}
