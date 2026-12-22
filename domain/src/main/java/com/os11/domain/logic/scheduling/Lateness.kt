package com.os11.domain.logic.scheduling

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How strongly a late label is drawn. */
enum class LateLevel {
    /** Not late. */
    NONE,

    /** One day late: quiet. */
    ONE_DAY,

    /** Two to four days late: amber. */
    FEW_DAYS,

    /** Five days or more: red. */
    LONG,
}

/** Task ageing, as on the desktop: how many whole local days a task is past its due day. */
object Lateness {
    private const val LONG_FROM_DAYS = 5

    private fun readDay(text: String?): LocalDate? =
        text?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /**
     * Days between the due day and today, or 0 when it is due today or later, has no date, or the date cannot be read.
     * A time of day does not matter, and an ISO date-time counts by its day.
     */
    fun daysLate(dueDate: String?, todayIso: String): Int {
        val due = readDay(dueDate?.substringBefore('T'))
        val today = readDay(todayIso)
        val late = if (due != null && today != null) ChronoUnit.DAYS.between(due, today) else 0L
        return late.coerceAtLeast(0L).toInt()
    }

    fun level(daysLate: Int): LateLevel = when {
        daysLate <= 0 -> LateLevel.NONE
        daysLate == 1 -> LateLevel.ONE_DAY
        daysLate < LONG_FROM_DAYS -> LateLevel.FEW_DAYS
        else -> LateLevel.LONG
    }

    /** "3d late" for a task one day or more late, otherwise null. */
    fun label(daysLate: Int): String? = if (daysLate > 0) "${daysLate}d late" else null
}
