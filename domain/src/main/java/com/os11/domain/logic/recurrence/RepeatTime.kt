package com.os11.domain.logic.recurrence

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * A repeating task with a time of day (SYNC.md, "Repeating tasks with a time"). It stays out of the working lists
 * until that moment on its due date, by the device's own clock, and the device reminds the user then. The computer
 * follows the same rule.
 */
object RepeatTime {

    /** The moment the task appears, or null when it is not a repeating task with a time. */
    fun moment(recurrenceRule: String?, dueDate: String?, dueTime: String?, allDay: Boolean): LocalDateTime? {
        val repeats = !recurrenceRule.isNullOrBlank() && !allDay
        if (!repeats || dueDate == null || dueTime == null) return null
        // The phone and the computer may write "19:00" or "19:00:00"; LocalTime reads both
        return runCatching { LocalDateTime.of(LocalDate.parse(dueDate), LocalTime.parse(dueTime)) }.getOrNull()
    }
}
