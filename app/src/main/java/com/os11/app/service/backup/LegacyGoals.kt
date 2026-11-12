package com.os11.app.service.backup

import com.os11.app.data.db.entities.KeyResultEntity
import com.os11.app.data.db.entities.ObjectiveEntity
import java.time.LocalDate

/**
 * Turns a goal from an old backup file (the single-number model, before database version 4) into an objective with
 * one metric key result, the same way `MIGRATION_3_4` converts the goals already in a database. Keep the two in step.
 */
internal object LegacyGoals {
    private const val DATE_LENGTH = 10
    private const val QUARTER_MONTHS = 3L
    private const val PROGRESS_SORT = 1000.0
    private const val WORK_SORT = 2000.0
    private const val DEFAULT_TARGET = 100.0

    fun progressKeyResultId(goalId: String) = "$goalId-progress"

    /** Id of the work key result that holds the tasks and projects a goal was linked to. */
    fun workKeyResultId(goalId: String) = "$goalId-work"

    fun objective(dto: GoalExportDto, now: String): ObjectiveEntity {
        val created = dto.createdAt ?: now
        val start = created.take(DATE_LENGTH)
        val reached = dto.targetValue > 0 && dto.currentValue >= dto.targetValue
        val updated = dto.updatedAt ?: now
        return ObjectiveEntity(
            id = dto.id,
            title = dto.title,
            notes = dto.description,
            periodKind = "custom",
            periodStart = start,
            periodEnd = periodEnd(start, dto.targetDate),
            cadence = "weekly",
            status = if (reached) "completed" else "active",
            completedAt = if (reached) updated else null,
            createdAt = created,
            updatedAt = updated,
        )
    }

    fun progressKeyResult(dto: GoalExportDto, now: String) = KeyResultEntity(
        id = progressKeyResultId(dto.id),
        objectiveId = dto.id,
        title = "Progress",
        kind = "metric",
        startValue = 0.0,
        targetValue = if (dto.targetValue != 0.0) dto.targetValue else DEFAULT_TARGET,
        currentValue = dto.currentValue,
        sortOrder = PROGRESS_SORT,
        createdAt = dto.createdAt ?: now,
        updatedAt = dto.updatedAt ?: now,
    )

    fun workKeyResult(dto: GoalExportDto, now: String) = KeyResultEntity(
        id = workKeyResultId(dto.id),
        objectiveId = dto.id,
        title = "Linked work",
        kind = "work",
        sortOrder = WORK_SORT,
        createdAt = dto.createdAt ?: now,
        updatedAt = dto.updatedAt ?: now,
    )

    /**
     * The top-level task a linked task counts through. Goals ignore subtasks, so a link to a subtask is moved up to its
     * top-level task (the migration does the same). [parentOf] maps a task id to its parent id for tasks in the file.
     */
    fun topLevelTask(taskId: String, parentOf: Map<String, String?>): String {
        var current = taskId
        val seen = mutableSetOf<String>()
        while (true) {
            val parent = parentOf[current] ?: return current
            if (parent !in parentOf || !seen.add(current)) return current
            current = parent
        }
    }

    /** The target date when it is on or after the start, otherwise three months after the start. */
    private fun periodEnd(start: String, targetDate: String?): String {
        val target = targetDate?.take(DATE_LENGTH)
        if (target != null && target.length == DATE_LENGTH && target >= start) return target
        return runCatching { LocalDate.parse(start).plusMonths(QUARTER_MONTHS).minusDays(1).toString() }
            .getOrDefault(start)
    }
}
