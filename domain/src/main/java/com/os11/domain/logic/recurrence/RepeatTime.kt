package com.os11.domain.logic.recurrence

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * A repeating task with a time of day (SYNC.md, "Repeating tasks with a time"). It stays out of the working lists
 * until that moment on its due date, by the device's own clock, and the device reminds the user then. The computer
 * follows the same rule.
 */
object RepeatTime {

    private val ruleDays = mapOf(
        "MO" to DayOfWeek.MONDAY,
        "TU" to DayOfWeek.TUESDAY,
        "WE" to DayOfWeek.WEDNESDAY,
        "TH" to DayOfWeek.THURSDAY,
        "FR" to DayOfWeek.FRIDAY,
        "SA" to DayOfWeek.SATURDAY,
        "SU" to DayOfWeek.SUNDAY,
    )

    /** The moment the task appears, or null when it is not a repeating task with a time. */
    fun moment(recurrenceRule: String?, dueDate: String?, dueTime: String?, allDay: Boolean): LocalDateTime? {
        val repeats = !recurrenceRule.isNullOrBlank() && !allDay
        if (!repeats || dueDate == null || dueTime == null) return null
        // The phone and the computer may write "19:00" or "19:00:00"; LocalTime reads both
        return runCatching { LocalDateTime.of(LocalDate.parse(dueDate), LocalTime.parse(dueTime)) }.getOrNull()
    }

    /**
     * The first day for a repeating task that has a time but no date yet: today if the time is still ahead, otherwise
     * tomorrow, moved on to one of the rule's weekdays if it names some. The same answer as the computer's
     * `firstRepeatDay`, so a repeat set on either device lands on the same day.
     */
    fun firstDay(recurrenceRule: String, time: String, now: LocalDateTime): String {
        val at = LocalTime.parse(time)
        var day = now.toLocalDate()
        if (!LocalDateTime.of(day, at).isAfter(now)) day = day.plusDays(1)

        val named = Regex("BYDAY=([A-Z,]+)").find(recurrenceRule)?.groupValues?.get(1)
            ?.split(',')?.mapNotNull { ruleDays[it] }.orEmpty()
        if (named.isNotEmpty()) {
            while (day.dayOfWeek !in named) day = day.plusDays(1)
        }
        return day.toString()
    }
}
