package com.os11.app.service.task

import com.os11.app.data.db.dao.SlimTask
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.files.AttachmentStorageManager
import com.os11.app.data.repository.CountsRepository
import com.os11.app.data.repository.TaskRepository
import com.os11.app.di.IoDispatcher
import com.os11.app.service.goal.HabitAutoTick
import com.os11.app.service.note.NoteSanitizer
import com.os11.app.service.undo.UndoManager
import com.os11.app.service.undo.UndoToken
import com.os11.domain.id.IdGenerator
import com.os11.domain.logic.scheduling.EstimateText
import com.os11.domain.logic.validation.TaskValidation
import com.os11.domain.logic.validation.TaskValidationInput
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import com.os11.domain.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Subtask completion statistics for task lists and task detail headers.
 */
data class SubtaskProgress(val completed: Int, val total: Int) {
    val formatted: String get() = "$completed/$total"
}

@Singleton
@Suppress("TooManyFunctions", "TooGenericExceptionCaught", "LargeClass")
class TaskService @Inject constructor(
    private val taskRepository: TaskRepository,
    private val countsRepository: CountsRepository,
    private val undoManager: UndoManager,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val taskSchedulingService: TaskSchedulingService? = null,
    private val attachmentStorageManager: AttachmentStorageManager? = null,
    private val habitAutoTick: HabitAutoTick? = null,
) {
    fun observeById(id: String): Flow<TaskEntity?> = taskRepository.observeById(id)
    fun observeAllSlim(): Flow<List<SlimTask>> = taskRepository.observeAllSlim()
    fun observeInboxSlim(): Flow<List<SlimTask>> = taskRepository.observeInboxSlim()
    fun observeMyDaySlim(date: String = clock.today()): Flow<List<SlimTask>> = taskRepository.observeMyDaySlim(date)
    fun observeByProjectSlim(projectId: String): Flow<List<SlimTask>> = taskRepository.observeByProjectSlim(projectId)
    fun observeByAreaSlim(areaId: String): Flow<List<SlimTask>> = taskRepository.observeByAreaSlim(areaId)
    fun observeSubtasksSlim(parentId: String): Flow<List<SlimTask>> = taskRepository.observeSubtasksSlim(parentId)
    fun observeTrashSlim(): Flow<List<SlimTask>> = taskRepository.observeTrashSlim()
    fun observeActiveTaskCount(): Flow<Int> = taskRepository.observeActiveTaskCount()

    fun observeInboxTasks(): Flow<List<TaskItem>> = taskRepository.observeInboxSlim().asWorkingList()

    fun observeAllTasks(): Flow<List<TaskItem>> =
        taskRepository.observeAllSlim().map { list -> list.map { it.toTaskItem() } }

    /** [observeAllTasks] without the repeating tasks that are still waiting for their time. */
    fun observeAllWorkingTasks(): Flow<List<TaskItem>> = taskRepository.observeAllSlim().asWorkingList()

    /** My Day for the day plan, which also shows tasks that are waiting for their time. */
    fun observeDayPlanTasks(date: String = clock.today()): Flow<List<TaskItem>> =
        taskRepository.observeMyDaySlim(date).map { list -> list.map { it.toTaskItem() } }

    /** A list the user works from: a repeating task with a time is not in it until then. */
    private fun Flow<List<SlimTask>>.asWorkingList(): Flow<List<TaskItem>> =
        map { list -> list.map { it.toTaskItem() } }.withoutWaiting(taskRepository.observeWaitingRepeats(clock))

    fun observeTrashTasks(): Flow<List<TaskItem>> =
        taskRepository.observeTrashSlim().map { list -> list.map { it.toTaskItem() } }

    fun observeImportantTasks(): Flow<List<TaskItem>> = taskRepository.observeImportantSlim().asWorkingList()

    fun observePlannedTasks(): Flow<List<TaskItem>> =
        taskRepository.observePlannedSlim().map { list -> list.map { it.toTaskItem() } }

    fun observeCompletedTasks(): Flow<List<TaskItem>> =
        taskRepository.observeCompletedSlim().map { list -> list.map { it.toTaskItem() } }

    fun observeMyDayTasks(date: String = clock.today()): Flow<List<TaskItem>> =
        taskRepository.observeMyDaySlim(date).asWorkingList()

    fun observeMyDaySuggestions(today: String = clock.today()): Flow<List<TaskItem>> =
        taskRepository.observeMyDaySuggestions(today).asWorkingList()

    fun observeTasksByProject(projectId: String): Flow<List<TaskItem>> =
        taskRepository.observeByProjectSlim(projectId).asWorkingList()

    fun observeTasksByArea(areaId: String): Flow<List<TaskItem>> =
        taskRepository.observeByAreaSlim(areaId).asWorkingList()

    fun observeBrowseCounts(today: String = clock.today()): Flow<BrowseCountsItem> =
        countsRepository.observeBrowseCounts(today).combine(
            taskRepository.observeWaitingRepeats(clock),
        ) { counts, waiting ->
            BrowseCountsItem(
                inboxCount = counts.inboxCount,
                myDayCount = counts.myDayCount - waiting.count { it.myDayDate == today || it.dueDate == today },
                plannedCount = counts.plannedCount,
                importantCount = counts.importantCount - waiting.count { it.isStarred },
                anytimeCount = counts.anytimeCount,
                somedayCount = counts.somedayCount,
                waitingForCount = counts.waitingForCount - waiting.count { it.waitingSince != null },
                completedCount = counts.completedCount,
                trashCount = counts.trashCount,
            )
        }

    fun observeSubtasks(parentId: String): Flow<List<TaskItem>> =
        taskRepository.observeSubtasksSlim(parentId).map { list -> list.map { it.toTaskItem() } }

    fun observeBucketTasks(bucket: String): Flow<List<TaskItem>> =
        taskRepository.observeBucketSlim(bucket).asWorkingList()

    fun observeWaitingTasks(): Flow<List<TaskItem>> = taskRepository.observeWaitingSlim().asWorkingList()

    suspend fun addToMyDay(taskId: String, date: String = clock.today()): AppResult<UndoToken> =
        withContext(ioDispatcher) {
            try {
                val existing = taskRepository.getById(taskId)
                    ?: return@withContext AppResult.err(AppError.NotFound)
                val previousDate = existing.myDayDate
                val updated = existing.copy(
                    myDayDate = date,
                    updatedAt = clock.nowIso(),
                )
                taskRepository.saveTask(updated)
                val token = undoManager.registerUndo("Added to My Day") {
                    val current = taskRepository.getById(taskId)
                    if (current != null) {
                        taskRepository.saveTask(current.copy(myDayDate = previousDate, updatedAt = clock.nowIso()))
                    }
                    AppResult.ok(Unit)
                }
                AppResult.ok(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    suspend fun removeFromMyDay(taskId: String): AppResult<UndoToken> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(taskId)
                ?: return@withContext AppResult.err(AppError.NotFound)
            val previousDate = existing.myDayDate
            val previousStart = existing.scheduledStartMin
            val previousDuration = existing.scheduledDurationMin
            val updated = existing.copy(
                myDayDate = null,
                scheduledStartMin = null,
                scheduledDurationMin = null,
                updatedAt = clock.nowIso(),
            )
            taskRepository.saveTask(updated)
            val token = undoManager.registerUndo("Removed from My Day") {
                val current = taskRepository.getById(taskId)
                if (current != null) {
                    taskRepository.saveTask(
                        current.copy(
                            myDayDate = previousDate,
                            scheduledStartMin = previousStart,
                            scheduledDurationMin = previousDuration,
                            updatedAt = clock.nowIso(),
                        ),
                    )
                }
                AppResult.ok(Unit)
            }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun getIncompleteYesterdayMyDay(today: String = clock.today()): List<TaskItem> = withContext(ioDispatcher) {
        taskRepository.getIncompleteMyDayBefore(today).map { it.toTaskItem() }
    }

    suspend fun performRollover(uncompletedTaskIds: List<String>, targetDate: String?): AppResult<Unit> =
        withContext(ioDispatcher) {
            try {
                val nowIso = clock.nowIso()
                for (id in uncompletedTaskIds) {
                    val task = taskRepository.getById(id) ?: continue
                    taskRepository.saveTask(
                        task.copy(
                            myDayDate = targetDate,
                            scheduledStartMin = null,
                            scheduledDurationMin = null,
                            updatedAt = nowIso,
                        ),
                    )
                }
                AppResult.ok(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    suspend fun scheduleTimeBlock(taskId: String, startMin: Int, durationMin: Int): AppResult<Unit> =
        withContext(ioDispatcher) {
            try {
                val task = taskRepository.getById(taskId) ?: return@withContext AppResult.err(AppError.NotFound)
                val validationErrors = TaskValidation.validate(
                    TaskValidationInput(
                        title = task.title,
                        scheduledStartMin = startMin,
                        scheduledDurationMin = durationMin,
                    ),
                )
                if (validationErrors.isNotEmpty()) {
                    return@withContext AppResult.err(AppError.Validation("schedule", validationErrors.first().message))
                }

                val updated = task.copy(
                    myDayDate = task.myDayDate ?: clock.today(),
                    scheduledStartMin = startMin,
                    scheduledDurationMin = durationMin,
                    updatedAt = clock.nowIso(),
                )
                taskRepository.saveTask(updated)
                AppResult.ok(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    suspend fun removeScheduledTimeBlock(taskId: String): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            val task = taskRepository.getById(taskId) ?: return@withContext AppResult.err(AppError.NotFound)
            val updated = task.copy(
                scheduledStartMin = null,
                scheduledDurationMin = null,
                updatedAt = clock.nowIso(),
            )
            taskRepository.saveTask(updated)
            AppResult.ok(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun addTasksToDayPlan(taskIds: List<String>, dayStartMin: Int = DEFAULT_DAY_START_MIN): AppResult<Unit> =
        withContext(ioDispatcher) {
            try {
                val today = clock.today()
                val existingMyDay = taskRepository.getIncompleteMyDayBefore(
                    java.time.LocalDate.parse(today).plusDays(1).toString(),
                ).filter { it.myDayDate == today }

                val scheduled = existingMyDay
                    .filter { it.scheduledStartMin != null && it.scheduledDurationMin != null }
                    .sortedBy { it.scheduledStartMin }

                var nextSlot = maxOf(0, dayStartMin)

                for (taskId in taskIds) {
                    val task = taskRepository.getById(taskId) ?: continue
                    val rawEst = task.estimatedMinutes ?: DEFAULT_TASK_DURATION_MIN
                    val snapped = ((rawEst + SNAP_ROUNDING_OFFSET_MIN) / SNAP_INTERVAL_MIN) * SNAP_INTERVAL_MIN
                    val duration = snapped.coerceIn(MIN_SCHEDULE_DURATION_MIN, MAX_SCHEDULE_DURATION_MIN)
                    val assignedSlot = findNextFreeSlot(scheduled, nextSlot, duration)

                    val updated = task.copy(
                        myDayDate = today,
                        scheduledStartMin = assignedSlot,
                        scheduledDurationMin = duration,
                        updatedAt = clock.nowIso(),
                    )
                    taskRepository.saveTask(updated)
                    nextSlot = assignedSlot + duration
                }
                AppResult.ok(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    private fun findNextFreeSlot(scheduled: List<TaskEntity>, preferredStart: Int, duration: Int): Int {
        var candidate = (preferredStart / SNAP_INTERVAL_MIN) * SNAP_INTERVAL_MIN
        val maxStart = MAX_DAY_MINUTES - duration
        while (candidate <= maxStart) {
            val candidateEnd = candidate + duration
            val collision = scheduled.firstOrNull { block ->
                val blockStart = block.scheduledStartMin ?: return@firstOrNull false
                val blockDuration = block.scheduledDurationMin ?: return@firstOrNull false
                val blockEnd = blockStart + blockDuration
                candidate < blockEnd && candidateEnd > blockStart
            }
            if (collision == null) {
                return candidate
            }
            val blockStart = collision.scheduledStartMin ?: 0
            val blockDuration = collision.scheduledDurationMin ?: 0
            val nextCandidate = blockStart + blockDuration
            val snappedNext = ((nextCandidate + SNAP_INTERVAL_MIN - 1) / SNAP_INTERVAL_MIN) * SNAP_INTERVAL_MIN
            if (snappedNext <= candidate) {
                candidate += SNAP_INTERVAL_MIN
            } else {
                candidate = snappedNext
            }
        }
        return minOf(preferredStart, maxStart).coerceAtLeast(0)
    }

    suspend fun getTaskItemById(id: String): TaskItem? = withContext(ioDispatcher) {
        taskRepository.getById(id)?.toTaskItem()
    }

    fun observeSubtaskProgress(parentId: String): Flow<SubtaskProgress> =
        taskRepository.observeSubtasksSlim(parentId).map { subtasks ->
            val total = subtasks.size
            val completed = subtasks.count { it.isCompleted }
            SubtaskProgress(completed = completed, total = total)
        }

    suspend fun getById(id: String): TaskEntity? = withContext(ioDispatcher) {
        taskRepository.getById(id)
    }

    suspend fun createTask(
        title: String,
        workspaceId: String,
        areaId: String? = null,
        projectId: String? = null,
        sectionId: String? = null,
        parentId: String? = null,
        dueDate: String? = null,
        dueTime: String? = null,
        bucket: String? = null,
        priority: Int = 0,
        notes: String = "",
    ): AppResult<TaskEntity> = withContext(ioDispatcher) {
        val validationErrors = TaskValidation.validate(
            TaskValidationInput(
                title = title,
                dueDate = dueDate,
                bucket = bucket,
                priority = priority,
            ),
        )
        if (validationErrors.isNotEmpty()) {
            val first = validationErrors.first()
            return@withContext AppResult.err(AppError.Validation("title", first.message))
        }

        try {
            val now = clock.nowIso()
            val sanitizedNotes = NoteSanitizer.sanitize(notes)
            val task = TaskEntity(
                id = idGenerator.randomId(),
                title = title.trim(),
                notes = sanitizedNotes.ifBlank { null },
                workspaceId = workspaceId,
                areaId = areaId,
                projectId = projectId,
                sectionId = sectionId,
                parentTaskId = parentId,
                dueDate = dueDate,
                dueTime = dueTime,
                bucket = bucket,
                priority = priority,
                createdAt = now,
                updatedAt = now,
            )
            val saved = taskRepository.saveTask(task)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun editTask(
        id: String,
        title: String? = null,
        notes: String? = null,
        dueDate: String? = null,
        dueTime: String? = null,
        priority: Int? = null,
        bucket: String? = null,
    ): AppResult<TaskEntity> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            val updatedTitle = title?.trim() ?: existing.title
            val updatedDueDate = if (dueDate != null) dueDate.ifBlank { null } else existing.dueDate
            val updatedDueTime = if (dueTime != null) dueTime.ifBlank { null } else existing.dueTime
            val updatedPriority = priority ?: existing.priority
            val updatedBucket = if (bucket != null) bucket.ifBlank { null } else existing.bucket

            val validationErrors = TaskValidation.validate(
                TaskValidationInput(
                    title = updatedTitle,
                    dueDate = updatedDueDate,
                    bucket = updatedBucket,
                    priority = updatedPriority,
                ),
            )
            if (validationErrors.isNotEmpty()) {
                val first = validationErrors.first()
                return@withContext AppResult.err(AppError.Validation("title", first.message))
            }

            val sanitizedNotes = if (notes != null) NoteSanitizer.sanitize(notes) else existing.notes

            val updated = existing.copy(
                title = updatedTitle,
                notes = sanitizedNotes?.ifBlank { null },
                dueDate = updatedDueDate,
                dueTime = updatedDueTime,
                priority = updatedPriority,
                bucket = updatedBucket,
                updatedAt = clock.nowIso(),
            )
            val saved = taskRepository.saveTask(updated)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun setCompleted(id: String, completed: Boolean): AppResult<UndoToken> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            // A repeat with no date (the computer can save one) still makes the next copy
            val isRecurring = existing.recurrenceRule != null
            if (completed && isRecurring && taskSchedulingService != null) {
                val recurringResult = taskSchedulingService.completeRecurringTask(id)
                if (recurringResult.isOk) {
                    tickLinkedHabits(listOf(id))
                    val token = undoManager.registerUndo(description = "Task completed") {
                        val current = taskRepository.getById(id) ?: return@registerUndo AppResult.err(AppError.NotFound)
                        taskRepository.saveTask(
                            current.copy(
                                isCompleted = false,
                                completedAt = null,
                                updatedAt = clock.nowIso(),
                            ),
                        )
                        AppResult.ok(Unit)
                    }
                    return@withContext AppResult.ok(token)
                }
            }

            val now = clock.nowIso()
            val updated = existing.copy(
                isCompleted = completed,
                completedAt = if (completed) now else null,
                updatedAt = now,
            )
            taskRepository.saveTask(updated)
            tickLinkedHabits(listOf(id), completed)

            val token = undoManager.registerUndo(
                description = if (completed) "Task completed" else "Task uncompleted",
            ) {
                val current = taskRepository.getById(id) ?: return@registerUndo AppResult.err(AppError.NotFound)
                taskRepository.saveTask(
                    current.copy(
                        isCompleted = !completed,
                        completedAt = if (!completed) clock.nowIso() else null,
                        updatedAt = clock.nowIso(),
                    ),
                )
                AppResult.ok(Unit)
            }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    /** A completed task on a habit key result counts as doing the habit today. Best effort, see [HabitAutoTick]. */
    private suspend fun tickLinkedHabits(taskIds: Collection<String>, completed: Boolean = true) {
        if (completed) habitAutoTick?.onCompleted(taskIds)
    }

    suspend fun setStarred(id: String, starred: Boolean): AppResult<TaskEntity> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            val updated = existing.copy(
                isStarred = starred,
                updatedAt = clock.nowIso(),
            )
            val saved = taskRepository.saveTask(updated)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    /** Sets how long a task should take, in minutes (1 to 24 hours); null, or a value out of range, takes it away. */
    suspend fun setEstimate(id: String, minutes: Int?): AppResult<TaskEntity> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            val updated = existing.copy(
                estimatedMinutes = minutes?.takeIf { it in 1..EstimateText.MAX_MINUTES },
                updatedAt = clock.nowIso(),
            )
            val saved = taskRepository.saveTask(updated)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun toggleStar(id: String): AppResult<TaskEntity> = withContext(ioDispatcher) {
        val existing = taskRepository.getById(id)
            ?: return@withContext AppResult.err(AppError.NotFound)
        setStarred(id, !existing.isStarred)
    }

    suspend fun duplicateTask(id: String): AppResult<TaskEntity> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            val now = clock.nowIso()
            val cloned = existing.copy(
                id = idGenerator.randomId(),
                title = "${existing.title} (Copy)",
                isCompleted = false,
                completedAt = null,
                createdAt = now,
                updatedAt = now,
            )
            val saved = taskRepository.saveTask(cloned)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun moveTask(
        id: String,
        areaId: String?,
        projectId: String?,
        sectionId: String? = null,
    ): AppResult<UndoToken> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            val previous = linkedMapOf<String, TaskPlacement>()
            placeTask(existing.id, areaId, projectId, sectionId, clock.nowIso(), previous, detachFromParent = true)

            val token = undoManager.registerUndo(description = "Task moved") { restorePlacements(previous) }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun moveTaskToSection(id: String, sectionId: String?): AppResult<UndoToken> = withContext(ioDispatcher) {
        val existing = taskRepository.getById(id)
            ?: return@withContext AppResult.err(AppError.NotFound)
        moveTask(
            id = id,
            areaId = existing.areaId,
            projectId = existing.projectId,
            sectionId = sectionId,
        )
    }

    /** Where a task was before a move: enough to put it, and its place in the hierarchy, back. */
    private data class TaskPlacement(
        val areaId: String?,
        val projectId: String?,
        val sectionId: String?,
        val parentTaskId: String?,
    )

    /**
     * Puts [id] in the given place and takes its subtasks, at any depth, along with it. A task moved on its own to
     * another area or project leaves its parent ([detachFromParent]), as on the desktop. [previous] collects where
     * each touched task was, for Undo; a task already in it has been handled in this move.
     */
    @Suppress("LongParameterList")
    private suspend fun placeTask(
        id: String,
        areaId: String?,
        projectId: String?,
        sectionId: String?,
        now: String,
        previous: MutableMap<String, TaskPlacement>,
        detachFromParent: Boolean,
    ) {
        if (id in previous) return
        val task = taskRepository.getById(id) ?: return
        var parentId = task.parentTaskId
        if (detachFromParent && parentId != null) {
            val parent = taskRepository.getById(parentId)
            if (parent != null && (parent.areaId != areaId || parent.projectId != projectId)) parentId = null
        }
        previous[id] = TaskPlacement(task.areaId, task.projectId, task.sectionId, task.parentTaskId)
        taskRepository.saveTask(
            task.copy(
                areaId = areaId,
                projectId = projectId,
                sectionId = sectionId,
                parentTaskId = parentId,
                updatedAt = now,
            ),
        )
        for (child in taskRepository.getSubtasks(id)) {
            placeTask(child.id, areaId, projectId, sectionId, now, previous, detachFromParent = false)
        }
    }

    private suspend fun hasSelectedAncestor(id: String, selected: Set<String>): Boolean {
        var parentId = taskRepository.getById(id)?.parentTaskId
        var steps = 0
        while (parentId != null && steps < MAX_PARENT_DEPTH) {
            if (parentId in selected) return true
            parentId = taskRepository.getById(parentId)?.parentTaskId
            steps++
        }
        return false
    }

    private suspend fun restorePlacements(previous: Map<String, TaskPlacement>): AppResult<Unit> {
        for ((id, placement) in previous) {
            val task = taskRepository.getById(id) ?: continue
            taskRepository.saveTask(
                task.copy(
                    areaId = placement.areaId,
                    projectId = placement.projectId,
                    sectionId = placement.sectionId,
                    parentTaskId = placement.parentTaskId,
                    updatedAt = clock.nowIso(),
                ),
            )
        }
        return AppResult.ok(Unit)
    }

    suspend fun updateDueDate(id: String, dueDate: String?, dueTime: String? = null): AppResult<UndoToken> {
        if (taskSchedulingService != null) {
            return if (dueDate != null) {
                // A repeating task keeps its time of day when only its date is changed
                val time = dueTime
                    ?: taskRepository.getById(id)?.takeIf { it.recurrenceRule != null && !it.allDay }?.dueTime
                taskSchedulingService.scheduleDate(id, dueDate, time)
            } else {
                taskSchedulingService.clearSchedule(id)
            }
        }
        return withContext(ioDispatcher) {
            try {
                val existing = taskRepository.getById(id)
                    ?: return@withContext AppResult.err(AppError.NotFound)

                val previousDueDate = existing.dueDate
                val previousDueTime = existing.dueTime

                val updated = existing.copy(
                    dueDate = dueDate,
                    dueTime = dueTime,
                    updatedAt = clock.nowIso(),
                )
                taskRepository.saveTask(updated)

                val token = undoManager.registerUndo(description = "Due date changed") {
                    val current = taskRepository.getById(id) ?: return@registerUndo AppResult.err(AppError.NotFound)
                    taskRepository.saveTask(
                        current.copy(
                            dueDate = previousDueDate,
                            dueTime = previousDueTime,
                            updatedAt = clock.nowIso(),
                        ),
                    )
                    AppResult.ok(Unit)
                }
                AppResult.ok(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }
    }

    suspend fun addSubtask(parentId: String, title: String): AppResult<TaskEntity> = withContext(ioDispatcher) {
        try {
            val parent = taskRepository.getById(parentId)
                ?: return@withContext AppResult.err(AppError.NotFound)

            createTask(
                title = title,
                workspaceId = parent.workspaceId,
                areaId = parent.areaId,
                projectId = parent.projectId,
                sectionId = parent.sectionId,
                parentId = parentId,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun promoteSubtask(subtaskId: String): AppResult<TaskEntity> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(subtaskId)
                ?: return@withContext AppResult.err(AppError.NotFound)

            if (existing.parentTaskId == null) {
                return@withContext AppResult.ok(existing)
            }

            val updated = existing.copy(
                parentTaskId = null,
                updatedAt = clock.nowIso(),
            )
            val saved = taskRepository.saveTask(updated)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun indentSubtask(subtaskId: String, newParentId: String): AppResult<TaskEntity> =
        withContext(ioDispatcher) {
            try {
                val existing = taskRepository.getById(subtaskId)
                    ?: return@withContext AppResult.err(AppError.NotFound)

                // Walk ancestor chain of newParentId to verify no cycle
                var currentAncestorId: String? = newParentId
                val visited = mutableSetOf<String>()
                while (currentAncestorId != null) {
                    if (currentAncestorId == subtaskId || !visited.add(currentAncestorId)) {
                        return@withContext AppResult.err(
                            AppError.RuleViolation("Cannot nest task inside its own subtask"),
                        )
                    }
                    currentAncestorId = taskRepository.getById(currentAncestorId)?.parentTaskId
                }

                val updated = existing.copy(
                    parentTaskId = newParentId,
                    updatedAt = clock.nowIso(),
                )
                val saved = taskRepository.saveTask(updated)
                AppResult.ok(saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    suspend fun outdentSubtask(subtaskId: String): AppResult<TaskEntity> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(subtaskId)
                ?: return@withContext AppResult.err(AppError.NotFound)

            val currentParentId = existing.parentTaskId ?: return@withContext AppResult.ok(existing)
            val currentParent = taskRepository.getById(currentParentId)

            val newParentId = currentParent?.parentTaskId
            val updated = existing.copy(
                parentTaskId = newParentId,
                updatedAt = clock.nowIso(),
            )
            val saved = taskRepository.saveTask(updated)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun trashTask(id: String): AppResult<UndoToken> = withContext(ioDispatcher) {
        try {
            taskRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            taskRepository.trashTask(id)

            val token = undoManager.registerUndo(
                description = "Task moved to trash",
            ) {
                taskRepository.restoreTask(id)
                AppResult.ok(Unit)
            }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun restoreTask(id: String): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            taskRepository.restoreTask(id)
            AppResult.ok(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun deletePermanently(id: String): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            taskRepository.deletePermanently(id)
            attachmentStorageManager?.deleteTaskAttachments(id)
            AppResult.ok(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun emptyTrash(): AppResult<Int> = withContext(ioDispatcher) {
        try {
            val trashed = taskRepository.getTrashedTasks()
            for (task in trashed) {
                taskRepository.deletePermanently(task.id)
                attachmentStorageManager?.deleteTaskAttachments(task.id)
            }
            AppResult.ok(trashed.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun purgeTrashOlderThan(cutoffIso: String): AppResult<Int> = withContext(ioDispatcher) {
        try {
            val expired = taskRepository.getTrashedTasksOlderThan(cutoffIso)
            for (task in expired) {
                taskRepository.deletePermanently(task.id)
                attachmentStorageManager?.deleteTaskAttachments(task.id)
            }
            AppResult.ok(expired.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun reorderTask(taskId: String, newSortOrder: Double): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            val existing = taskRepository.getById(taskId)
                ?: return@withContext AppResult.err(AppError.NotFound)
            val updated = existing.copy(
                sortOrder = newSortOrder,
                updatedAt = clock.nowIso(),
            )
            taskRepository.saveTask(updated)
            AppResult.ok(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun bulkComplete(taskIds: List<String>, completed: Boolean): AppResult<UndoToken> =
        withContext(ioDispatcher) {
            if (taskIds.isEmpty()) {
                return@withContext AppResult.err(
                    AppError.Validation("taskIds", "No tasks specified"),
                )
            }
            try {
                val now = clock.nowIso()
                val previousStates = mutableMapOf<String, Pair<Boolean, String?>>()
                for (id in taskIds) {
                    val task = taskRepository.getById(id) ?: continue
                    previousStates[id] = Pair(task.isCompleted, task.completedAt)
                    val updated = task.copy(
                        isCompleted = completed,
                        completedAt = if (completed) now else null,
                        updatedAt = now,
                    )
                    taskRepository.saveTask(updated)
                }
                tickLinkedHabits(previousStates.keys, completed)
                val token = undoManager.registerUndo(
                    description = if (completed) {
                        "${previousStates.size} tasks completed"
                    } else {
                        "${previousStates.size} tasks uncompleted"
                    },
                ) {
                    for ((id, prev) in previousStates) {
                        val task = taskRepository.getById(id) ?: continue
                        taskRepository.saveTask(
                            task.copy(
                                isCompleted = prev.first,
                                completedAt = prev.second,
                                updatedAt = clock.nowIso(),
                            ),
                        )
                    }
                    AppResult.ok(Unit)
                }
                AppResult.ok(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    suspend fun bulkTrash(taskIds: List<String>): AppResult<UndoToken> = withContext(ioDispatcher) {
        if (taskIds.isEmpty()) {
            return@withContext AppResult.err(
                AppError.Validation("taskIds", "No tasks specified"),
            )
        }
        try {
            val trashedIds = mutableListOf<String>()
            for (id in taskIds) {
                taskRepository.getById(id) ?: continue
                taskRepository.trashTask(id)
                trashedIds.add(id)
            }
            val token = undoManager.registerUndo(
                description = "${trashedIds.size} tasks moved to trash",
            ) {
                for (id in trashedIds) {
                    taskRepository.restoreTask(id)
                }
                AppResult.ok(Unit)
            }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun bulkMove(
        taskIds: List<String>,
        areaId: String?,
        projectId: String?,
        sectionId: String? = null,
    ): AppResult<UndoToken> = withContext(ioDispatcher) {
        if (taskIds.isEmpty()) {
            return@withContext AppResult.err(
                AppError.Validation("taskIds", "No tasks specified"),
            )
        }
        try {
            val now = clock.nowIso()
            val previous = linkedMapOf<String, TaskPlacement>()
            val selected = taskIds.toSet()
            for (id in taskIds) {
                // A task whose parent (or grandparent) is also selected travels with that parent, so skip it here.
                if (hasSelectedAncestor(id, selected)) continue
                placeTask(id, areaId, projectId, sectionId, now, previous, detachFromParent = true)
            }
            val moved = taskIds.count { it in previous }
            val token = undoManager.registerUndo(description = "$moved tasks moved") { restorePlacements(previous) }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun bulkSetDueDate(
        taskIds: List<String>,
        dueDate: String?,
        dueTime: String? = null,
    ): AppResult<UndoToken> = withContext(ioDispatcher) {
        if (taskIds.isEmpty()) {
            return@withContext AppResult.err(
                AppError.Validation("taskIds", "No tasks specified"),
            )
        }
        try {
            val now = clock.nowIso()
            val previousDates = mutableMapOf<String, Pair<String?, String?>>()
            for (id in taskIds) {
                val task = taskRepository.getById(id) ?: continue
                previousDates[id] = Pair(task.dueDate, task.dueTime)
                val updated = task.copy(
                    dueDate = dueDate,
                    dueTime = dueTime,
                    updatedAt = now,
                )
                taskRepository.saveTask(updated)
            }
            val token = undoManager.registerUndo(
                description = "Due date updated for ${previousDates.size} tasks",
            ) {
                for ((id, prev) in previousDates) {
                    val task = taskRepository.getById(id) ?: continue
                    taskRepository.saveTask(
                        task.copy(
                            dueDate = prev.first,
                            dueTime = prev.second,
                            updatedAt = clock.nowIso(),
                        ),
                    )
                }
                AppResult.ok(Unit)
            }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    suspend fun bulkSetPriority(taskIds: List<String>, priority: Int): AppResult<UndoToken> =
        withContext(ioDispatcher) {
            if (taskIds.isEmpty()) {
                return@withContext AppResult.err(
                    AppError.Validation("taskIds", "No tasks specified"),
                )
            }
            try {
                val now = clock.nowIso()
                val previousPriorities = mutableMapOf<String, Int>()
                for (id in taskIds) {
                    val task = taskRepository.getById(id) ?: continue
                    previousPriorities[id] = task.priority
                    val updated = task.copy(
                        priority = priority,
                        updatedAt = now,
                    )
                    taskRepository.saveTask(updated)
                }
                val token = undoManager.registerUndo(
                    description = "Priority updated for ${previousPriorities.size} tasks",
                ) {
                    for ((id, prev) in previousPriorities) {
                        val task = taskRepository.getById(id) ?: continue
                        taskRepository.saveTask(
                            task.copy(
                                priority = prev,
                                updatedAt = clock.nowIso(),
                            ),
                        )
                    }
                    AppResult.ok(Unit)
                }
                AppResult.ok(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    companion object {
        const val DEFAULT_DAY_START_MIN = 360
        const val DEFAULT_TASK_DURATION_MIN = 30
        const val MIN_SCHEDULE_DURATION_MIN = 15
        const val MAX_SCHEDULE_DURATION_MIN = 480
        const val MAX_DAY_MINUTES = 1440
        const val SNAP_INTERVAL_MIN = 15
        const val SNAP_ROUNDING_OFFSET_MIN = 7
        private const val MAX_PARENT_DEPTH = 64
    }
}
