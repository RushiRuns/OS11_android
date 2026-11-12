package com.os11.app.ui.features.planned

import com.os11.app.service.task.TaskItem
import com.os11.app.ui.components.calendar.DayMarker
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_MARKERS = 3
private const val WEEK_DAYS = 6L

/** Pure rules for the Planned screen, kept out of the view model and the screen so they can be tested. */
object PlannedLogic {
    /**
     * The index of the task's area among all areas, which picks its colour (the same order Browse uses). A task in a
     * project takes the project's area when it has none of its own. Null when it has no area.
     */
    fun areaIndex(
        areaId: String?,
        projectId: String?,
        areaOrder: Map<String, Int>,
        projectAreaIds: Map<String, String?>,
    ): Int? {
        val resolved = areaId ?: projectId?.let { projectAreaIds[it] }
        return resolved?.let { areaOrder[it] }
    }

    /**
     * The marks under each day: a past day with something unfinished gets one red mark; a day from today on gets one
     * mark per area it has tasks in (at most three, in the order the areas appear).
     */
    fun dayMarkers(
        tasks: List<TaskItem>,
        todayIso: String,
        areaIndexOf: (TaskItem) -> Int?,
    ): Map<String, List<DayMarker>> = tasks
        .filter { !it.isCompleted && it.dueDate != null }
        .groupBy { it.dueDate.orEmpty() }
        .mapValues { (date, onDay) ->
            if (date < todayIso) {
                listOf(DayMarker(areaIndex = null, overdue = true))
            } else {
                onDay.map(areaIndexOf).distinct().sortedBy { it ?: -1 }.take(MAX_MARKERS)
                    .map { DayMarker(areaIndex = it) }
            }
        }

    /** How many unfinished tasks are due in the Monday to Sunday week that contains [anyDayInWeek]. */
    fun weekCount(tasks: List<TaskItem>, anyDayInWeek: LocalDate): Int {
        val start = anyDayInWeek.with(DayOfWeek.MONDAY).toString()
        val end = anyDayInWeek.with(DayOfWeek.MONDAY).plusDays(WEEK_DAYS).toString()
        return tasks.count { !it.isCompleted && it.dueDate != null && it.dueDate >= start && it.dueDate <= end }
    }

    /** "7 tasks this week", "1 task this week", or "3 tasks, week of 16 Nov" for another week. */
    fun weekLabel(count: Int, anyDayInWeek: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String {
        val noun = if (count == 1) "task" else "tasks"
        val monday = anyDayInWeek.with(DayOfWeek.MONDAY)
        return if (monday == today.with(DayOfWeek.MONDAY)) {
            "$count $noun this week"
        } else {
            "$count $noun, week of ${monday.format(DateTimeFormatter.ofPattern("d MMM", locale))}"
        }
    }

    /** "Wed 11 Nov". */
    fun dayLabel(date: LocalDate, locale: Locale = Locale.getDefault()): String =
        date.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
}
