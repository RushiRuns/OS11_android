package com.os11.app.service.goal

import com.os11.app.data.db.dao.WorkProjectRow
import com.os11.app.data.db.dao.WorkTaskRow
import com.os11.app.data.db.entities.KeyResultEntity
import com.os11.app.data.db.entities.KrCheckInEntity
import com.os11.app.data.db.entities.KrHabitLogEntity
import com.os11.app.data.db.entities.ObjectiveEntity
import com.os11.app.data.repository.OkrRepository
import com.os11.app.di.IoDispatcher
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.IdGenerator
import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.KeyResultStatus
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.OkrCalculator
import com.os11.domain.logic.okr.OkrCheckIn
import com.os11.domain.logic.okr.OkrDates
import com.os11.domain.logic.okr.OkrHabitLog
import com.os11.domain.logic.okr.OkrKeyResult
import com.os11.domain.logic.okr.OkrMetrics
import com.os11.domain.logic.okr.OkrObjective
import com.os11.domain.logic.okr.OkrValidation
import com.os11.domain.logic.okr.OkrValidationError
import com.os11.domain.logic.okr.PeriodKind
import com.os11.domain.logic.okr.WorkProject
import com.os11.domain.logic.okr.WorkTask
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import com.os11.domain.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val RECENT_CHECK_INS = 3

/** The length of the `yyyy-MM-dd` start of an ISO timestamp. */
private const val DATE_LENGTH = 10

/**
 * Goals: objectives with key results (metric, work or habit), check-ins, and the tasks and projects attached to them.
 * All the numbers come from `:domain`'s [OkrCalculator]; this class loads rows, calls it, and writes changes.
 * Everything that can be undone registers with [UndoManager] (delete a goal or key result, change a goal's status,
 * record a check-in), so screens never ask "are you sure".
 */
@Singleton
@Suppress("TooGenericExceptionCaught", "TooManyFunctions")
class GoalService @Inject constructor(
    private val repository: OkrRepository,
    private val undoManager: UndoManager,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private class Rows(
        val objectives: List<ObjectiveEntity>,
        val keyResults: List<KeyResultEntity>,
        val checkIns: List<KrCheckInEntity>,
        val habitLogs: List<KrHabitLogEntity>,
    )

    /** Every goal with its key results and figures, as of [today] (`YYYY-MM-DD`, the user's logical day). */
    fun observeGoals(today: Flow<String>): Flow<List<ObjectiveItem>> {
        val rows = combine(
            repository.observeObjectives(),
            repository.observeKeyResults(),
            repository.observeCheckIns(),
            repository.observeHabitLogs(),
        ) { o, k, c, h -> Rows(o, k, c, h) }
        val work = combine(repository.observeWorkTasks(), repository.observeWorkProjects()) { t, p -> t to p }
        return combine(rows, work, today) { r, (tasks, projects), day -> buildItems(r, tasks, projects, day) }
            .flowOn(ioDispatcher)
    }

    /** Feeds the "Goal" row of the task sheet. Light: no progress figures, so it is cheap to keep collecting. */
    fun observeKeyResultChoices(): Flow<KeyResultChoices> = combine(
        repository.observeObjectives(),
        repository.observeKeyResults(),
        repository.observeWorkTasks(),
    ) { objectives, keyResults, tasks ->
        val goalById = objectives.associateBy { it.id }
        val byGoal = keyResults.groupBy { it.objectiveId }
        val options = objectives.filter { it.status == ObjectiveStatus.ACTIVE.value }.flatMap { goal ->
            byGoal[goal.id].orEmpty().map { kr ->
                KeyResultOption(kr.id, goal.title, kr.title, KeyResultKind.fromValue(kr.kind) ?: KeyResultKind.METRIC)
            }
        }
        val labels = keyResults.mapNotNull { kr ->
            goalById[kr.objectiveId]?.let { kr.id to "${it.title} \u203a ${kr.title}" }
        }.toMap()
        KeyResultChoices(
            options = options,
            labelByKeyResult = labels,
            keyResultByTask = tasks.filter { it.keyResultId != null }.associate { it.id to it.keyResultId!! },
        )
    }.flowOn(ioDispatcher)

    fun observeGoal(id: String, today: Flow<String>): Flow<ObjectiveItem?> =
        observeGoals(today).map { list -> list.firstOrNull { it.id == id } }

    private fun buildItems(
        rows: Rows,
        tasks: List<WorkTaskRow>,
        projects: List<WorkProjectRow>,
        today: String,
    ): List<ObjectiveItem> {
        val metrics = OkrCalculator.compute(
            objectives = rows.objectives.map { it.toDomain() },
            keyResults = rows.keyResults.map { it.toDomain() },
            checkIns = rows.checkIns.map { OkrCheckIn(it.keyResultId, it.checkedInOn) },
            habitLogs = rows.habitLogs.map { OkrHabitLog(it.keyResultId, it.logDate) },
            tasks = tasks.map { WorkTask(it.id, it.projectId, it.keyResultId, it.isCompleted, false, null) },
            projects = projects.map {
                WorkProject(it.id, it.keyResultId, it.status == "archived", it.status == "completed")
            },
            today = today,
        )
        val checkInsByKr = rows.checkIns.map { it.toItem() }.groupBy { it.keyResultId }
        val keyResultsByObjective = rows.keyResults.groupBy { it.objectiveId }.mapValues { (_, list) ->
            list.map { keyResultItem(it, metrics, checkInsByKr[it.id].orEmpty(), tasks, projects) }
        }
        return rows.objectives.map { objectiveItem(it, metrics, keyResultsByObjective[it.id].orEmpty()) }
    }

    private fun keyResultItem(
        entity: KeyResultEntity,
        metrics: OkrMetrics,
        history: List<CheckInItem>,
        tasks: List<WorkTaskRow>,
        projects: List<WorkProjectRow>,
    ): KeyResultItem {
        val rollup = metrics.workRollups[entity.id]
        return KeyResultItem(
            id = entity.id,
            objectiveId = entity.objectiveId,
            title = entity.title,
            kind = KeyResultKind.fromValue(entity.kind) ?: KeyResultKind.METRIC,
            unit = entity.unit,
            startValue = entity.startValue,
            targetValue = entity.targetValue,
            currentValue = entity.currentValue,
            status = KeyResultStatus.fromValue(entity.status),
            progress = metrics.keyResultProgress[entity.id] ?: 0,
            workDone = rollup?.done ?: 0,
            workTotal = rollup?.total ?: 0,
            habit = metrics.habitStats[entity.id],
            lastCheckIn = history.firstOrNull(),
            recentCheckIns = history.take(RECENT_CHECK_INS),
            linkedTasks = tasks.filter { it.keyResultId == entity.id }
                .map { LinkedWorkItem(it.id, it.title, it.isCompleted) },
            linkedProjects = projects.filter { it.keyResultId == entity.id }
                .map { LinkedWorkItem(it.id, it.name, it.status == "completed") },
        )
    }

    private fun objectiveItem(
        entity: ObjectiveEntity,
        metrics: OkrMetrics,
        keyResults: List<KeyResultItem>,
    ): ObjectiveItem {
        val periodKind = PeriodKind.fromValue(entity.periodKind) ?: PeriodKind.CUSTOM
        return ObjectiveItem(
            id = entity.id,
            title = entity.title,
            notes = entity.notes,
            areaId = entity.areaId,
            periodKind = periodKind,
            periodStart = entity.periodStart,
            periodEnd = entity.periodEnd,
            quarterLabel = OkrDates.quarterOf(entity.periodStart).label.takeIf { periodKind == PeriodKind.QUARTER },
            cadence = ObjectiveCadence.fromValue(entity.cadence) ?: ObjectiveCadence.WEEKLY,
            status = ObjectiveStatus.fromValue(entity.status) ?: ObjectiveStatus.ACTIVE,
            progress = metrics.objectiveProgress[entity.id] ?: 0,
            health = metrics.objectiveHealth[entity.id],
            state = metrics.objectiveState[entity.id],
            due = metrics.objectiveDue.getValue(entity.id),
            pace = metrics.objectivePace.getValue(entity.id),
            keyResults = keyResults,
        )
    }

    // --- goals ---

    /** Creates a goal that checks in weekly. Returns its id. */
    suspend fun createGoal(
        title: String,
        periodKind: PeriodKind,
        periodStart: String,
        periodEnd: String,
    ): AppResult<String> = guarded {
        OkrValidation.validateObjective(title, periodStart, periodEnd)?.let { return@guarded it.toResult() }
        val now = clock.nowIso()
        val id = idGenerator.randomId()
        repository.saveObjective(
            ObjectiveEntity(
                id = id,
                title = title.trim(),
                periodKind = periodKind.value,
                periodStart = periodStart,
                periodEnd = periodEnd,
                createdAt = now,
                updatedAt = now,
            ),
        )
        AppResult.ok(id)
    }

    suspend fun updateGoal(id: String, edit: GoalEdit): AppResult<Unit> = guarded {
        OkrValidation.validateObjective(edit.title, edit.periodStart, edit.periodEnd)?.let {
            return@guarded it.toResult()
        }
        val existing = repository.getObjective(id) ?: return@guarded AppResult.err(AppError.NotFound)
        repository.saveObjective(
            existing.copy(
                title = edit.title.trim(),
                notes = edit.notes?.trim()?.ifBlank { null },
                areaId = edit.areaId,
                periodKind = edit.periodKind.value,
                periodStart = edit.periodStart,
                periodEnd = edit.periodEnd,
                cadence = edit.cadence.value,
                updatedAt = clock.nowIso(),
            ),
        )
        AppResult.ok(Unit)
    }

    /** Complete, pause, archive or reopen a goal. Undo puts the previous status (and completion time) back. */
    suspend fun setGoalStatus(id: String, status: ObjectiveStatus, undoLabel: String): AppResult<Unit> = guarded {
        val existing = repository.getObjective(id) ?: return@guarded AppResult.err(AppError.NotFound)
        val now = clock.nowIso()
        val wasCompleted = existing.status == ObjectiveStatus.COMPLETED.value
        val completedAt = when {
            status == ObjectiveStatus.COMPLETED && !wasCompleted -> now
            status != ObjectiveStatus.COMPLETED && wasCompleted -> null
            else -> existing.completedAt
        }
        repository.saveObjective(existing.copy(status = status.value, completedAt = completedAt, updatedAt = now))
        undoManager.registerUndo(undoLabel) {
            repository.saveObjective(existing.copy(updatedAt = clock.nowIso()))
            AppResult.ok(Unit)
        }
        AppResult.ok(Unit)
    }

    /** Deletes the goal, its key results and history, and detaches its tasks and projects. Undo restores all of it. */
    suspend fun deleteGoal(id: String): AppResult<Unit> = guarded {
        val snapshot = repository.snapshotObjective(id) ?: return@guarded AppResult.err(AppError.NotFound)
        repository.deleteObjective(id)
        undoManager.registerUndo("Deleted goal \"${snapshot.objective.title}\"") {
            repository.restoreObjective(snapshot)
            AppResult.ok(Unit)
        }
        AppResult.ok(Unit)
    }

    // --- key results ---

    suspend fun addKeyResult(objectiveId: String, edit: KeyResultEdit): AppResult<String> = guarded {
        OkrValidation.validateKeyResult(edit.title, edit.kind, edit.start, edit.target)?.let {
            return@guarded it.toResult()
        }
        if (repository.getObjective(objectiveId) == null) return@guarded AppResult.err(AppError.NotFound)
        val now = clock.nowIso()
        val id = idGenerator.randomId()
        repository.saveKeyResult(
            normalised(
                KeyResultEntity(
                    id = id,
                    objectiveId = objectiveId,
                    title = edit.title.trim(),
                    kind = edit.kind.value,
                    unit = edit.unit?.trim()?.ifBlank { null },
                    startValue = edit.start,
                    targetValue = edit.target,
                    currentValue = edit.start,
                    sortOrder = repository.nextKeyResultSortOrder(objectiveId),
                    createdAt = now,
                    updatedAt = now,
                ),
            ),
        )
        AppResult.ok(id)
    }

    /**
     * Saves a key result. With [resetHistory] its check-ins and habit ticks are deleted and the figure goes back to the
     * start value; that cannot be undone, so the form must make the user choose it on purpose.
     */
    suspend fun updateKeyResult(id: String, edit: KeyResultEdit, resetHistory: Boolean): AppResult<Unit> = guarded {
        OkrValidation.validateKeyResult(edit.title, edit.kind, edit.start, edit.target)?.let {
            return@guarded it.toResult()
        }
        val existing = repository.getKeyResult(id) ?: return@guarded AppResult.err(AppError.NotFound)
        var updated = existing.copy(
            title = edit.title.trim(),
            kind = edit.kind.value,
            unit = edit.unit?.trim()?.ifBlank { null },
            startValue = edit.start,
            targetValue = edit.target,
            updatedAt = clock.nowIso(),
        )
        if (resetHistory) updated = updated.copy(currentValue = edit.start, status = null)
        updated = normalised(updated)
        if (resetHistory) repository.resetHistory(updated) else repository.saveKeyResult(updated)
        AppResult.ok(Unit)
    }

    suspend fun deleteKeyResult(id: String): AppResult<Unit> = guarded {
        val snapshot = repository.snapshotKeyResult(id) ?: return@guarded AppResult.err(AppError.NotFound)
        repository.deleteKeyResult(id)
        undoManager.registerUndo("Deleted key result \"${snapshot.keyResult.title}\"") {
            repository.restoreKeyResult(snapshot)
            AppResult.ok(Unit)
        }
        AppResult.ok(Unit)
    }

    /** A habit has no start or current value and a work key result has no numbers at all. */
    private fun normalised(kr: KeyResultEntity): KeyResultEntity = when (kr.kind) {
        KeyResultKind.HABIT.value -> kr.copy(startValue = 0.0, currentValue = 0.0)
        KeyResultKind.WORK.value -> kr.copy(startValue = 0.0, targetValue = 0.0, currentValue = 0.0)
        else -> kr
    }

    // --- check-ins and habits ---

    /**
     * Records one check-in per entry, dated [today]. Unlike the desktop, only a metric key result stores a number
     * (a work or habit check-in has no value, so history never shows a meaningless "0"). Undo removes the check-ins
     * and puts each key result's figure and status back.
     */
    suspend fun recordCheckIns(entries: List<CheckInEntry>, today: String): AppResult<Unit> = guarded {
        if (entries.isEmpty()) return@guarded AppResult.ok(Unit)
        val now = clock.nowIso()
        val previous = LinkedHashMap<String, KeyResultEntity>()
        val updated = LinkedHashMap<String, KeyResultEntity>()
        val checkIns = mutableListOf<KrCheckInEntity>()
        for (entry in entries) {
            val kr = updated[entry.keyResultId] ?: repository.getKeyResult(entry.keyResultId)
                ?: return@guarded AppResult.err(AppError.NotFound)
            previous.putIfAbsent(kr.id, kr)
            val isMetric = kr.kind == KeyResultKind.METRIC.value
            checkIns += KrCheckInEntity(
                id = idGenerator.randomId(),
                keyResultId = kr.id,
                checkedInOn = today,
                value = if (isMetric) entry.value ?: kr.currentValue else null,
                status = entry.status.value,
                note = entry.note?.trim()?.ifBlank { null },
                createdAt = now,
            )
            updated[kr.id] = kr.copy(
                currentValue = if (isMetric) entry.value ?: kr.currentValue else kr.currentValue,
                status = entry.status.value,
                updatedAt = now,
            )
        }
        repository.applyCheckIns(checkIns, updated.values.toList())
        undoManager.registerUndo("Check-in recorded") {
            repository.revertCheckIns(checkIns.map { it.id }, previous.values.toList())
            AppResult.ok(Unit)
        }
        AppResult.ok(Unit)
    }

    /** Ticks [date] for a habit key result, or un-ticks it if it was ticked. Returns true when it is now ticked. */
    suspend fun toggleHabit(keyResultId: String, date: String): AppResult<Boolean> = guarded {
        val kr = repository.getKeyResult(keyResultId) ?: return@guarded AppResult.err(AppError.NotFound)
        if (kr.kind != KeyResultKind.HABIT.value) {
            return@guarded AppResult.err(AppError.RuleViolation("Only a habit key result can be ticked"))
        }
        AppResult.ok(repository.toggleHabitLog(keyResultId, date, clock.nowIso()))
    }

    // --- work attached to a key result (one key result per task or project; linking again moves it) ---

    suspend fun linkTask(keyResultId: String, taskId: String): AppResult<Unit> = guarded {
        repository.setTaskKeyResult(taskId, keyResultId)
        AppResult.ok(Unit)
    }

    suspend fun unlinkTask(taskId: String): AppResult<Unit> = guarded {
        repository.setTaskKeyResult(taskId, null)
        AppResult.ok(Unit)
    }

    suspend fun linkProject(keyResultId: String, projectId: String): AppResult<Unit> = guarded {
        repository.setProjectKeyResult(projectId, keyResultId)
        AppResult.ok(Unit)
    }

    suspend fun unlinkProject(projectId: String): AppResult<Unit> = guarded {
        repository.setProjectKeyResult(projectId, null)
        AppResult.ok(Unit)
    }

    // --- helpers ---

    private suspend fun <T> guarded(block: suspend () -> AppResult<T>): AppResult<T> = withContext(ioDispatcher) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    private fun OkrValidationError.toResult(): AppResult<Nothing> = AppResult.err(
        when (this) {
            OkrValidationError.GOAL_TITLE_BLANK -> AppError.Validation("title", "Goal title is required.")
            OkrValidationError.PERIOD_DATES_MISSING ->
                AppError.Validation("period", "Both start and end dates are required.")
            OkrValidationError.PERIOD_END_BEFORE_START ->
                AppError.Validation("period", "End date must be on or after the start date.")
            OkrValidationError.KEY_RESULT_TITLE_BLANK ->
                AppError.Validation("title", "Key result title is required.")
            OkrValidationError.METRIC_TARGET_EQUALS_START ->
                AppError.Validation("target", "Target value must be different from start value.")
            OkrValidationError.HABIT_DAYS_OUT_OF_RANGE ->
                AppError.Validation("target", "Habit frequency must be between 1 and 7 days per week.")
        },
    )

    private fun ObjectiveEntity.toDomain() = OkrObjective(
        id = id,
        status = ObjectiveStatus.fromValue(status) ?: ObjectiveStatus.ACTIVE,
        periodStart = periodStart,
        periodEnd = periodEnd,
        cadence = ObjectiveCadence.fromValue(cadence) ?: ObjectiveCadence.WEEKLY,
        startedOn = createdAt.take(DATE_LENGTH).takeIf { it.length == DATE_LENGTH },
    )

    private fun KeyResultEntity.toDomain() = OkrKeyResult(
        id = id,
        objectiveId = objectiveId,
        kind = KeyResultKind.fromValue(kind) ?: KeyResultKind.METRIC,
        startValue = startValue,
        targetValue = targetValue,
        currentValue = currentValue,
        status = KeyResultStatus.fromValue(status),
    )

    private fun KrCheckInEntity.toItem() = CheckInItem(
        id = id,
        keyResultId = keyResultId,
        checkedInOn = checkedInOn,
        value = value,
        status = KeyResultStatus.fromValue(status) ?: KeyResultStatus.ON_TRACK,
        note = note,
    )
}
