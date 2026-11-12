package com.os11.domain.logic.okr

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/**
 * Progress of a key result and of a goal, 0 to 100. Ported from the desktop's `okr.ts`; the same inputs must give the
 * same numbers (see the shared vectors in `okr_vectors.json`).
 */
object OkrProgress {
    private const val PERCENT = 100
    private const val DAYS_PER_WEEK = 7
    private const val RECENT_DAYS = 7

    /** Tasks that count for work key results: not trashed and not subtasks. */
    class WorkIndex(tasks: List<WorkTask>, projects: List<WorkProject>) {
        val tasksByKeyResult: Map<String, List<WorkTask>>
        val tasksByProject: Map<String, List<WorkTask>>
        val projectsByKeyResult: Map<String, List<WorkProject>>

        init {
            val counted = tasks.filter { !it.isTrashed && it.parentTaskId == null }
            tasksByKeyResult = counted.filter { it.keyResultId != null }.groupBy { it.keyResultId!! }
            tasksByProject = counted.filter { it.projectId != null }.groupBy { it.projectId!! }
            projectsByKeyResult = projects.filter { !it.isArchived && it.keyResultId != null }
                .groupBy { it.keyResultId!! }
        }
    }

    /**
     * Done and total for a work key result: its own tasks plus the tasks of its projects, each task counted once.
     * A linked project with no tasks counts as one item, done when the project is completed.
     */
    fun workRollup(keyResultId: String, index: WorkIndex): WorkRollup {
        val seen = LinkedHashMap<String, WorkTask>()
        index.tasksByKeyResult[keyResultId].orEmpty().forEach { seen.putIfAbsent(it.id, it) }

        val emptyProjects = mutableListOf<WorkProject>()
        for (project in index.projectsByKeyResult[keyResultId].orEmpty()) {
            val projectTasks = index.tasksByProject[project.id].orEmpty()
            if (projectTasks.isEmpty()) {
                emptyProjects += project
            } else {
                projectTasks.forEach {
                    seen.putIfAbsent(it.id, it)
                }
            }
        }

        val done = seen.values.count { it.isCompleted } + emptyProjects.count { it.isCompleted }
        val total = seen.size + emptyProjects.size
        val progress = if (total == 0) 0 else (done.toDouble() / total * PERCENT).roundToInt()
        return WorkRollup(done = done, total = total, progress = progress, taskIds = seen.keys.toList())
    }

    /**
     * Habit statistics for one key result: [KeyResult.targetValue] is the number of days per week to aim for.
     * The week streak counts consecutive weeks that met the target, up to and including the current week.
     */
    fun habitStats(
        keyResult: OkrKeyResult,
        logs: List<OkrHabitLog>,
        periodStart: String,
        periodEnd: String,
        today: String,
        weekStartsOn: DayOfWeek = DayOfWeek.MONDAY,
    ): HabitStats {
        val perWeek = if (keyResult.targetValue == 0.0) 1.0 else keyResult.targetValue
        val totalTarget = perWeek * OkrDates.weeksInPeriod(periodStart, periodEnd)

        val logged: Set<LocalDate> = logs
            .filter { it.keyResultId == keyResult.id && it.logDate >= periodStart && it.logDate <= periodEnd }
            .map { OkrDates.parse(it.logDate) }
            .toSet()

        val todayDate = OkrDates.parse(today)
        val recent = (RECENT_DAYS - 1 downTo 0).map { logged.contains(todayDate.minusDays(it.toLong())) }

        val currentWeekStart = todayDate.with(TemporalAdjusters.previousOrSame(weekStartsOn))
        val ticksIn = { weekStart: LocalDate ->
            logged.count {
                it >= weekStart &&
                    it <= weekStart.plusDays(DAYS_PER_WEEK - 1L)
            }
        }
        val thisWeek = ticksIn(currentWeekStart)

        var streak = if (thisWeek >= perWeek) 1 else 0
        val earliest = OkrDates.parse(periodStart).with(TemporalAdjusters.previousOrSame(weekStartsOn))
        var weekStart = currentWeekStart.minusDays(DAYS_PER_WEEK.toLong())
        while (!weekStart.isBefore(earliest) && ticksIn(weekStart) >= perWeek) {
            streak++
            weekStart = weekStart.minusDays(DAYS_PER_WEEK.toLong())
        }

        val progress = if (totalTarget > 0) minOf(1.0, logged.size / totalTarget) else 0.0
        return HabitStats(thisWeek, streak, logged.size, progress, recent)
    }

    /** 0 to 100. [work] and [habit] are the already computed figures for those kinds. */
    fun keyResultProgress(keyResult: OkrKeyResult, work: WorkRollup? = null, habit: HabitStats? = null): Int =
        when (keyResult.kind) {
            KeyResultKind.METRIC -> metricProgress(keyResult.startValue, keyResult.targetValue, keyResult.currentValue)
            KeyResultKind.WORK -> work?.progress?.coerceIn(0, PERCENT) ?: 0
            KeyResultKind.HABIT -> habit?.let { (it.progress.coerceIn(0.0, 1.0) * PERCENT).roundToInt() } ?: 0
        }

    /** Works for goals that go up (start below target) and goals that go down (latency 120 to 30). */
    fun metricProgress(start: Double, target: Double, current: Double): Int {
        if (target == start) return 0
        val raw = if (target > start) (current - start) / (target - start) else (start - current) / (start - target)
        return (raw.coerceIn(0.0, 1.0) * PERCENT).roundToInt()
    }

    /** Plain average of the key results' progress; a goal with no key results is 0. */
    fun objectiveProgress(keyResultIds: List<String>, progressById: Map<String, Int>): Int {
        if (keyResultIds.isEmpty()) return 0
        val total = keyResultIds.sumOf { (progressById[it] ?: 0).coerceIn(0, PERCENT) }
        return (total.toDouble() / keyResultIds.size).roundToInt()
    }
}
