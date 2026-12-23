package com.os11.app.ui.features.task

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.os11.app.service.area.AreaService
import com.os11.app.service.attachment.AttachmentItem
import com.os11.app.service.attachment.AttachmentService
import com.os11.app.service.goal.GoalService
import com.os11.app.service.goal.KeyResultChoices
import com.os11.app.service.pomodoro.PomodoroService
import com.os11.app.service.project.ProjectService
import com.os11.app.service.reminder.ReminderService
import com.os11.app.service.tag.TagItem
import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskItem
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.task.TaskService
import com.os11.domain.id.DeterministicIds
import com.os11.domain.result.AppResult
import com.os11.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * ViewModel orchestrating core task management for Inbox and task views.
 * Strictly adheres to clean architecture: depends only on application services.
 */
@HiltViewModel
@Suppress("TooManyFunctions")
class TaskViewModel @Inject constructor(
    private val taskService: TaskService,
    private val tagService: TagService,
    private val clock: Clock,
    private val attachmentService: AttachmentService? = null,
    private val reminderService: ReminderService? = null,
    private val taskSchedulingService: TaskSchedulingService? = null,
    private val areaService: AreaService? = null,
    private val projectService: ProjectService? = null,
    private val pomodoroService: PomodoroService? = null,
    private val goalService: GoalService? = null,
) : ViewModel() {

    private val workspaceId = DeterministicIds.defaultWorkspaceId()

    private val _sortOption = MutableStateFlow(TaskSortOption.Manual)
    val sortOption: StateFlow<TaskSortOption> = _sortOption.asStateFlow()

    private val _filterOption = MutableStateFlow(TaskFilterOption.All)
    val filterOption: StateFlow<TaskFilterOption> = _filterOption.asStateFlow()

    private val _selectedDetailTask = MutableStateFlow<TaskItem?>(null)
    val selectedDetailTask: StateFlow<TaskItem?> = _selectedDetailTask.asStateFlow()

    private val _detailSubtasks = MutableStateFlow<ImmutableList<TaskUiModel>>(persistentListOf())
    val detailSubtasks: StateFlow<ImmutableList<TaskUiModel>> = _detailSubtasks.asStateFlow()

    private val _detailTags = MutableStateFlow<ImmutableList<TagItem>>(persistentListOf())
    val detailTags: StateFlow<ImmutableList<TagItem>> = _detailTags.asStateFlow()

    private val _detailAttachments = MutableStateFlow<ImmutableList<AttachmentItem>>(persistentListOf())
    val detailAttachments: StateFlow<ImmutableList<AttachmentItem>> = _detailAttachments.asStateFlow()

    private val _detailReminders = MutableStateFlow<ImmutableList<ReminderUiModel>>(persistentListOf())
    val detailReminders: StateFlow<ImmutableList<ReminderUiModel>> = _detailReminders.asStateFlow()

    val allTags: StateFlow<ImmutableList<TagItem>> = tagService.observeTagItems()
        .map { it.toImmutableList() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = persistentListOf(),
        )

    /** The places the "Move to" picker offers: Inbox, each area, and its projects. */
    private val moveTargetsSource: Flow<ImmutableList<MoveTarget>> =
        if (areaService != null && projectService != null) {
            combine(
                areaService.observeAreaItems(workspaceId),
                projectService.observeProjectItems(workspaceId),
            ) { areas, projects -> MoveTargets.build(areas, projects).toImmutableList() }
        } else {
            flowOf(persistentListOf<MoveTarget>(MoveTarget.Inbox))
        }

    val moveTargets: StateFlow<ImmutableList<MoveTarget>> = moveTargetsSource.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = persistentListOf<MoveTarget>(MoveTarget.Inbox),
    )

    /** For the "Goal" row of the task sheet: key results to choose from, and which task is on which. */
    val keyResultChoices: StateFlow<KeyResultChoices> =
        (goalService?.observeKeyResultChoices() ?: flowOf(KeyResultChoices())).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = KeyResultChoices(),
        )

    /** Attaches the task to a goal key result (moving it if it was on another), or detaches it with null. */
    fun setKeyResult(taskId: String, keyResultId: String?) {
        val service = goalService ?: return
        viewModelScope.launch {
            if (keyResultId == null) service.unlinkTask(taskId) else service.linkTask(keyResultId, taskId)
        }
    }

    private var detailTagsJob: Job? = null
    private var detailAttachmentsJob: Job? = null
    private var detailRemindersJob: Job? = null

    private val _selectedActionsTask = MutableStateFlow<TaskUiModel?>(null)
    val selectedActionsTask: StateFlow<TaskUiModel?> = _selectedActionsTask.asStateFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _selectedTaskIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedTaskIds: StateFlow<Set<String>> = _selectedTaskIds.asStateFlow()

    // True until the first inbox list arrives, so the screen can show nothing instead of flashing "Inbox Zero".
    private val _isInboxLoading = MutableStateFlow(true)
    val isInboxLoading: StateFlow<Boolean> = _isInboxLoading.asStateFlow()

    val inboxTasks: StateFlow<ImmutableList<TaskUiModel>> = combine(
        taskService.observeInboxTasks(),
        _sortOption,
        _filterOption,
    ) { rawTasks, sort, filter ->
        val filtered = filterTasks(rawTasks, filter)
        val sorted = sortTasks(filtered, sort)
        TaskTreeFlattener.flatten(
            tasks = sorted,
            todayIso = clock.today(),
        ).toImmutableList()
    }
        .onEach { _isInboxLoading.value = false }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = persistentListOf(),
        )

    fun setSort(sort: TaskSortOption) {
        _sortOption.value = sort
    }

    fun setFilter(filter: TaskFilterOption) {
        _filterOption.value = filter
    }

    fun createTask(title: String, workspaceId: String = this.workspaceId) {
        if (title.isBlank()) return
        viewModelScope.launch {
            taskService.createTask(
                title = title.trim(),
                workspaceId = workspaceId,
            )
        }
    }

    fun toggleCompleted(taskId: String, completed: Boolean) {
        viewModelScope.launch {
            taskService.setCompleted(taskId, completed)
        }
    }

    fun toggleStarred(taskId: String, current: Boolean) {
        viewModelScope.launch {
            taskService.setStarred(taskId, !current)
        }
    }

    /** Sets how long a task should take, in minutes; null takes the estimate away. */
    fun updateEstimate(taskId: String, minutes: Int?) {
        viewModelScope.launch {
            taskService.setEstimate(taskId, minutes)
        }
    }

    fun openDetail(taskId: String) {
        viewModelScope.launch {
            val item = taskService.getTaskItemById(taskId)
            _selectedDetailTask.value = item
            loadSubtasksForDetail(taskId)
            loadTagsForDetail(taskId)
            loadAttachmentsForDetail(taskId)
            loadRemindersForDetail(taskId)
        }
    }

    fun closeDetail() {
        detailTagsJob?.cancel()
        detailTagsJob = null
        detailAttachmentsJob?.cancel()
        detailAttachmentsJob = null
        detailRemindersJob?.cancel()
        detailRemindersJob = null
        _selectedDetailTask.value = null
        _detailSubtasks.value = persistentListOf()
        _detailTags.value = persistentListOf()
        _detailAttachments.value = persistentListOf()
        _detailReminders.value = persistentListOf()
    }

    private fun loadRemindersForDetail(taskId: String) {
        detailRemindersJob?.cancel()
        detailRemindersJob = viewModelScope.launch {
            reminderService?.observeItemsByTask(taskId)?.collect { items ->
                _detailReminders.value = items.map { it.toUiModel() }.toImmutableList()
            }
        }
    }

    /** Adds a reminder for [taskId]. A time that is unreadable or not in the future is ignored. */
    fun addReminder(taskId: String, choice: ReminderChoice, zone: ZoneId = ZoneId.systemDefault()) {
        val remindAt = ReminderPresets.resolve(choice, clock.nowInstant(), zone) ?: return
        viewModelScope.launch {
            reminderService?.createReminder(taskId, remindAt)
        }
    }

    /** Moves [taskIds] to [target]; subtasks travel with their parent (TaskService). Leaves selection mode. */
    fun moveTasks(taskIds: List<String>, target: MoveTarget) {
        if (taskIds.isEmpty()) return
        viewModelScope.launch {
            if (taskIds.size == 1) {
                taskService.moveTask(taskIds.single(), target.areaId, target.projectId)
            } else {
                taskService.bulkMove(taskIds, target.areaId, target.projectId)
            }
            if (_isSelectionMode.value) clearSelection()
        }
    }

    /** The Inbox's "Today" choice: due today and in My Day, so the task leaves the Inbox and shows on My Day. */
    fun scheduleForToday(taskId: String) {
        viewModelScope.launch {
            val today = clock.today()
            taskService.updateDueDate(id = taskId, dueDate = today)
            taskService.addToMyDay(taskId, today)
        }
    }

    fun setInMyDay(taskId: String, inMyDay: Boolean) {
        viewModelScope.launch {
            if (inMyDay) taskService.addToMyDay(taskId, clock.today()) else taskService.removeFromMyDay(taskId)
        }
    }

    /** Marks [taskId] as waiting on [waitingOn], with an optional follow-up date [followUpInDays] days from today. */
    fun setWaiting(taskId: String, waitingOn: String, followUpInDays: Int?) {
        if (waitingOn.isBlank()) return
        val followUpDate = followUpInDays?.let { LocalDate.parse(clock.today()).plusDays(it.toLong()).toString() }
        viewModelScope.launch {
            taskSchedulingService?.setWaiting(taskId, waitingOn.trim(), followUpDate)
        }
    }

    fun clearWaiting(taskId: String) {
        viewModelScope.launch { taskSchedulingService?.clearWaiting(taskId) }
    }

    fun moveToBucket(taskId: String, bucket: String) {
        viewModelScope.launch { taskSchedulingService?.moveToBucket(taskId, bucket) }
    }

    /** Starts a work session on [task]; the timer and its notification keep running when the app is closed. */
    fun startPomodoro(task: TaskUiModel) {
        viewModelScope.launch {
            pomodoroService?.startSession(taskId = task.id, taskTitle = task.title)
        }
    }

    /** Sets the repeat rule of [taskId], or removes it when [rule] is null, then refreshes the open sheet. */
    fun setRecurrence(taskId: String, rule: String?) {
        viewModelScope.launch {
            if (rule == null) {
                taskSchedulingService?.clearRecurrence(taskId)
            } else {
                taskSchedulingService?.setRecurrence(taskId, rule)
            }
            if (_selectedDetailTask.value?.id == taskId) {
                _selectedDetailTask.value = taskService.getTaskItemById(taskId)
            }
        }
    }

    /** Sets the repeat rule of [taskId] with the time it appears at, then refreshes the open sheet. */
    fun setRepeatWithTime(taskId: String, rule: String, time: String?) {
        viewModelScope.launch {
            taskSchedulingService?.setRepeatWithTime(taskId, rule, time)
            if (_selectedDetailTask.value?.id == taskId) {
                _selectedDetailTask.value = taskService.getTaskItemById(taskId)
            }
        }
    }

    fun deleteReminder(reminderId: String) {
        viewModelScope.launch {
            reminderService?.deleteReminder(reminderId)
        }
    }

    private fun loadTagsForDetail(taskId: String) {
        detailTagsJob?.cancel()
        detailTagsJob = viewModelScope.launch {
            tagService.observeTagsForTask(taskId).collect { entities ->
                _detailTags.value = entities.map { entity ->
                    TagItem(
                        id = entity.id,
                        name = entity.name,
                        color = entity.color,
                        parentTagId = entity.parentTagId,
                        sortOrder = entity.sortOrder,
                    )
                }.toImmutableList()
            }
        }
    }

    private fun loadSubtasksForDetail(parentId: String) {
        viewModelScope.launch {
            taskService.observeSubtasks(parentId).collect { subtasks ->
                val flattened = TaskTreeFlattener.flatten(
                    tasks = subtasks,
                    todayIso = clock.today(),
                )
                _detailSubtasks.value = flattened.toImmutableList()
            }
        }
    }

    private fun loadAttachmentsForDetail(taskId: String) {
        detailAttachmentsJob?.cancel()
        detailAttachmentsJob = viewModelScope.launch {
            attachmentService?.observeAttachments(taskId)?.collect { items ->
                _detailAttachments.value = items.toImmutableList()
            }
        }
    }

    fun addFileAttachment(taskId: String, uri: Uri, originalName: String? = null, mimeType: String? = null) {
        viewModelScope.launch {
            attachmentService?.addFileAttachment(taskId, uri, originalName, mimeType)
        }
    }

    fun addLinkAttachment(taskId: String, url: String, title: String? = null) {
        viewModelScope.launch {
            attachmentService?.addLinkAttachment(taskId, url, title)
        }
    }

    fun deleteAttachment(attachmentId: String) {
        viewModelScope.launch {
            attachmentService?.deleteAttachment(attachmentId)
        }
    }

    fun openAttachment(item: AttachmentItem, context: Context) {
        try {
            if (item.isLink && !item.linkUrl.isNullOrBlank()) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.linkUrl))
                context.startActivity(Intent.createChooser(intent, "Open Link"))
            } else if (!item.isLink && item.filePath != null) {
                val file = File(item.filePath)
                val shareableUri = attachmentService?.getShareableUri(file) ?: return
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(shareableUri, item.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Open with"))
            }
        } catch (_: Exception) {
            // Ignored if no matching activity handles intent
        }
    }

    fun updateTitle(taskId: String, title: String) {
        viewModelScope.launch {
            taskService.editTask(id = taskId, title = title)
            val current = _selectedDetailTask.value
            if (current != null && current.id == taskId) {
                _selectedDetailTask.value = current.copy(title = title)
            }
        }
    }

    fun updateNotes(taskId: String, notes: String) {
        viewModelScope.launch {
            taskService.editTask(id = taskId, notes = notes)
            val current = _selectedDetailTask.value
            if (current != null && current.id == taskId) {
                _selectedDetailTask.value = current.copy(notes = notes)
            }
        }
    }

    fun updateDueDate(taskId: String, dueDate: String?) {
        viewModelScope.launch {
            taskService.updateDueDate(id = taskId, dueDate = dueDate)
            val current = _selectedDetailTask.value
            if (current != null && current.id == taskId) {
                _selectedDetailTask.value = current.copy(dueDate = dueDate)
            }
        }
    }

    fun updatePriority(taskId: String, priority: Int) {
        viewModelScope.launch {
            taskService.editTask(id = taskId, priority = priority)
            val current = _selectedDetailTask.value
            if (current != null && current.id == taskId) {
                _selectedDetailTask.value = current.copy(priority = priority)
            }
        }
    }

    fun addSubtask(parentId: String, title: String) {
        viewModelScope.launch {
            taskService.addSubtask(parentId, title)
            loadSubtasksForDetail(parentId)
        }
    }

    fun openActions(task: TaskUiModel) {
        _selectedActionsTask.value = task
    }

    fun closeActions() {
        _selectedActionsTask.value = null
    }

    fun duplicateTask(taskId: String) {
        viewModelScope.launch {
            taskService.duplicateTask(taskId)
        }
    }

    fun indentSubtask(taskId: String, newParentId: String) {
        viewModelScope.launch {
            taskService.indentSubtask(taskId, newParentId)
        }
    }

    /** Nests [taskId] under the task shown directly above it in [visibleTasks]. Does nothing for the first row. */
    fun indentUnderPreviousTask(taskId: String, visibleTasks: List<TaskUiModel>) {
        val index = visibleTasks.indexOfFirst { it.id == taskId }
        if (index <= 0) return
        indentSubtask(taskId, visibleTasks[index - 1].id)
    }

    fun outdentSubtask(taskId: String) {
        viewModelScope.launch {
            taskService.outdentSubtask(taskId)
        }
    }

    fun promoteSubtask(taskId: String) {
        viewModelScope.launch {
            taskService.promoteSubtask(taskId)
        }
    }

    fun trashTask(taskId: String) {
        viewModelScope.launch {
            taskService.trashTask(taskId)
            if (_selectedDetailTask.value?.id == taskId) {
                closeDetail()
            }
        }
    }

    fun enterSelectionMode(initialTaskId: String? = null) {
        _isSelectionMode.value = true
        _selectedTaskIds.value = if (initialTaskId != null) setOf(initialTaskId) else emptySet()
    }

    fun toggleSelect(taskId: String) {
        val current = _selectedTaskIds.value
        val updated = if (current.contains(taskId)) current - taskId else current + taskId
        _selectedTaskIds.value = updated
        if (updated.isNotEmpty()) {
            _isSelectionMode.value = true
        }
    }

    fun selectAll(allIds: List<String>) {
        _selectedTaskIds.value = allIds.toSet()
        _isSelectionMode.value = true
    }

    fun toggleSelectAll(allIds: List<String>) {
        if (_selectedTaskIds.value.size >= allIds.size) {
            _selectedTaskIds.value = emptySet()
        } else {
            _selectedTaskIds.value = allIds.toSet()
            _isSelectionMode.value = true
        }
    }

    fun clearSelection() {
        _selectedTaskIds.value = emptySet()
        _isSelectionMode.value = false
    }

    fun bulkComplete(completed: Boolean) {
        val ids = _selectedTaskIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            taskService.bulkComplete(ids, completed)
            clearSelection()
        }
    }

    fun bulkTrash() {
        val ids = _selectedTaskIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            taskService.bulkTrash(ids)
            clearSelection()
        }
    }

    fun bulkMove(areaId: String?, projectId: String?, sectionId: String? = null) {
        val ids = _selectedTaskIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            taskService.bulkMove(ids, areaId, projectId, sectionId)
            clearSelection()
        }
    }

    /**
     * Gives every selected task the same "when": a day (with a time), no date when [dueDate] is null, or Someday when
     * the date sheet answers "someday". Goes through the scheduling rules a single task follows.
     */
    fun bulkSetDueDate(dueDate: String?, dueTime: String? = null) {
        val ids = _selectedTaskIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val scheduling = taskSchedulingService
            val someday = dueDate == "someday"
            val day = dueDate.takeUnless { someday }
            if (scheduling != null) {
                scheduling.bulkSchedule(ids, day, dueTime, bucket = if (someday) "someday" else null)
            } else {
                taskService.bulkSetDueDate(ids, day, dueTime)
            }
            clearSelection()
        }
    }

    /**
     * Attaches the tasks to a goal key result (moving them if they were on another), or detaches them with null.
     * Only the given [taskIds] change, which are the selected tasks unless the caller leaves some out (subtasks).
     */
    fun bulkSetKeyResult(keyResultId: String?, taskIds: List<String> = _selectedTaskIds.value.toList()) {
        val service = goalService ?: return
        if (taskIds.isEmpty()) return
        viewModelScope.launch {
            for (id in taskIds) {
                if (keyResultId == null) service.unlinkTask(id) else service.linkTask(keyResultId, id)
            }
            clearSelection()
        }
    }

    fun bulkSetPriority(priority: Int) {
        val ids = _selectedTaskIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            taskService.bulkSetPriority(ids, priority)
            clearSelection()
        }
    }

    fun addTagToTask(taskId: String, tagId: String) {
        viewModelScope.launch {
            tagService.addTagToTask(taskId, tagId)
        }
    }

    fun removeTagFromTask(taskId: String, tagId: String) {
        viewModelScope.launch {
            tagService.removeTagFromTask(taskId, tagId)
        }
    }

    fun createTagAndAddToTask(taskId: String, name: String, parentId: String?) {
        viewModelScope.launch {
            val res = tagService.getOrCreateTag(name, parentTagId = parentId)
            if (res is AppResult.Ok) {
                tagService.addTagToTask(taskId, res.value.id)
            }
        }
    }

    fun bulkAddTag(tagId: String) {
        val ids = _selectedTaskIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            tagService.bulkAddTag(ids, tagId)
            clearSelection()
        }
    }

    fun reorderTask(taskId: String, newSortOrder: Double) {
        viewModelScope.launch {
            taskService.reorderTask(taskId, newSortOrder)
        }
    }

    private fun filterTasks(tasks: List<TaskItem>, filter: TaskFilterOption): List<TaskItem> = when (filter) {
        TaskFilterOption.All -> tasks
        TaskFilterOption.ActiveOnly -> tasks.filter { !it.isCompleted }
        TaskFilterOption.CompletedOnly -> tasks.filter { it.isCompleted }
        TaskFilterOption.HighPriorityOnly -> tasks.filter { it.priority >= 3 }
        TaskFilterOption.HasDueDateOnly -> tasks.filter { !it.dueDate.isNullOrBlank() }
    }

    private fun sortTasks(tasks: List<TaskItem>, sort: TaskSortOption): List<TaskItem> {
        val sorted = when (sort) {
            TaskSortOption.Manual -> tasks.sortedBy { it.sortOrder }
            TaskSortOption.DueDate -> tasks.sortedWith(
                compareBy<TaskItem> { it.dueDate == null }.thenBy { it.dueDate },
            )
            TaskSortOption.Priority -> tasks.sortedByDescending { it.priority }
            TaskSortOption.Title -> tasks.sortedBy { it.title.lowercase() }
            TaskSortOption.CreatedAt -> tasks.sortedByDescending { it.createdAt }
        }
        // A pinned (starred) task always comes first; the sort is stable, so each side keeps its order
        return sorted.sortedByDescending { it.isStarred }
    }
}
