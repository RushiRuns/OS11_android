package com.os11.app.ui.features.myday

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** Pure text for the My Day header ("Wed 11 Nov", "3 left"), kept out of the screen so it can be tested. */
object MyDayFormat {
    /** "Wed 11 Nov" for an ISO date; a date this cannot read is returned as it is. */
    fun dateLabel(iso: String, locale: Locale = Locale.getDefault()): String = try {
        LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    } catch (_: DateTimeParseException) {
        iso
    }

    /** "3 left", "All done" when everything is ticked, null when there is nothing planned. */
    fun leftLabel(total: Int, completed: Int): String? = when {
        total <= 0 -> null
        total - completed <= 0 -> "All done"
        else -> "${total - completed} left"
    }

    /** "Show 2 completed" or "Hide completed". */
    fun completedToggleLabel(completed: Int, shown: Boolean): String =
        if (shown) "Hide completed" else "Show $completed completed"

    /** "Wed 11 Nov · a new day": the small line above "Fresh start". */
    fun freshStartDateLine(iso: String, locale: Locale = Locale.getDefault()): String =
        "${dateLabel(iso, locale)} · a new day"

    /** "2 tasks from yesterday are still open." */
    fun staleCountLine(count: Int): String = when (count) {
        1 -> "1 task from yesterday is still open."
        else -> "$count tasks from yesterday are still open."
    }

    /** The main button: "Keep it for today", "Keep both for today", "Keep all 5 for today". */
    fun keepLabel(count: Int): String = when (count) {
        1 -> "Keep it for today"
        2 -> "Keep both for today"
        else -> "Keep all $count for today"
    }
}
