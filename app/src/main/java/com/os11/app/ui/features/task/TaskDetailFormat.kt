package com.os11.app.ui.features.task

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

/** Where a task lives, for the line at the top of the task sheet. [areaIndex] picks the area's colour. */
data class SheetBreadcrumb(val area: String?, val project: String?, val areaIndex: Int?)

/** Pure text helpers for the task sheet, kept out of the composable so they can be tested. */
object TaskDetailFormat {
    private const val GOAL_SEPARATOR = " › "

    /**
     * "Today", "Tomorrow", "Yesterday", otherwise "Mon 14 Nov" (with the year when it is not this year), then the
     * time if there is one. Null when the task has no date. A date this cannot read is shown as it is stored.
     */
    fun whenLabel(
        dueDate: String?,
        dueTime: String?,
        today: LocalDate,
        locale: Locale = Locale.getDefault(),
    ): String? = if (dueDate.isNullOrBlank()) null else dueLabel(dueDate, dueTime, today, locale)

    /**
     * The date on a task row (a board row says "Yesterday", "Mon 16 Nov", "15:30"): today shows only its time, if
     * it has one, because the list already says it is today; other days are named as in [whenLabel]. Null when
     * there is nothing to say.
     */
    fun rowDueLabel(
        dueDate: String?,
        dueTime: String?,
        todayIso: String,
        locale: Locale = Locale.getDefault(),
    ): String? {
        val today = runCatching { LocalDate.parse(todayIso) }.getOrNull()
        return when {
            dueDate.isNullOrBlank() -> null
            today == null -> dueDate
            dueDate == todayIso -> timeLabel(dueTime, locale)
            else -> dueLabel(dueDate, dueTime, today, locale)
        }
    }

    private fun dueLabel(dueDate: String, dueTime: String?, today: LocalDate, locale: Locale): String {
        val date = try {
            LocalDate.parse(dueDate)
        } catch (_: DateTimeParseException) {
            return dueDate
        }
        val day = when (date) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> {
                val pattern = if (date.year == today.year) "EEE d MMM" else "EEE d MMM yyyy"
                date.format(DateTimeFormatter.ofPattern(pattern, locale))
            }
        }
        val time = timeLabel(dueTime, locale)
        return if (time == null) day else "$day · $time"
    }

    /** "19:00" as the phone writes times. Null for no time. */
    fun timeLabel(dueTime: String?, locale: Locale = Locale.getDefault()): String? {
        if (dueTime.isNullOrBlank()) return null
        return try {
            LocalTime.parse(dueTime).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
        } catch (_: DateTimeParseException) {
            dueTime
        }
    }

    /** "Launch v1 > Revenue" becomes ("Launch v1", "Revenue"); a label with no separator has no second part. */
    fun goalParts(label: String): Pair<String, String?> {
        val index = label.indexOf(GOAL_SEPARATOR)
        if (index < 0) return label to null
        return label.substring(0, index) to label.substring(index + GOAL_SEPARATOR.length)
    }

    /**
     * The area and project names for a task, found in the Move to list. The area comes from the task, or from its
     * project when the task has none. Null when the task is in the Inbox.
     */
    fun breadcrumb(areaId: String?, projectId: String?, targets: List<MoveTarget>): SheetBreadcrumb? {
        val project = projectId?.let { id ->
            targets.filterIsInstance<MoveTarget.Project>().firstOrNull { it.id == id }
        }
        val areas = targets.filterIsInstance<MoveTarget.Area>()
        val effectiveAreaId = areaId ?: project?.areaId
        val areaIndex = areas.indexOfFirst { it.id == effectiveAreaId }.takeIf { it >= 0 }
        val areaName = areaIndex?.let { areas[it].name }
        if (areaName == null && project == null) return null
        return SheetBreadcrumb(area = areaName, project = project?.name, areaIndex = areaIndex)
    }
}
