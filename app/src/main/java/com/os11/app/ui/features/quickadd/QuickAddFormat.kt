package com.os11.app.ui.features.quickadd

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

/** Pure text for the Add Task panel, kept out of the composables so it can be tested. */
object QuickAddFormat {
    /**
     * "Thu 12 Nov, 5:00 PM" for what was typed as a date and a time, as the board's date pill reads. The year is added
     * when it is not this year. A part this cannot read is left out, and null is returned when nothing is left.
     */
    fun dateTimeLabel(
        dueDate: String?,
        dueTime: String?,
        today: LocalDate,
        locale: Locale = Locale.getDefault(),
    ): String? {
        val day = dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { date ->
            val pattern = if (date.year == today.year) "EEE d MMM" else "EEE d MMM yyyy"
            date.format(DateTimeFormatter.ofPattern(pattern, locale))
        }
        val time = dueTime?.let { timeLabel(it, locale) }
        return listOfNotNull(day, time).takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    private fun timeLabel(value: String, locale: Locale): String? = try {
        LocalTime.parse(value).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    } catch (_: DateTimeParseException) {
        null
    }

    /** What the date chip puts into the text: the date, then the time when one was picked. */
    fun dateInsertion(date: String, time: String?): String = if (time.isNullOrBlank()) date else "$date $time"

    /** Adds [piece] to the end of [text] with one space between, or alone when [text] is empty or ends in a space. */
    fun append(text: String, piece: String): String = when {
        text.isEmpty() -> piece
        text.endsWith(" ") -> text + piece
        else -> "$text $piece"
    }
}
