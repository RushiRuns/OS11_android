package com.os11.app.ui.features.task

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.attachment.AttachmentItem
import com.os11.app.service.tag.TagItem
import com.os11.app.service.task.TaskItem
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.theme.OS11Theme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * The shared task interactions every task list screen uses (ADR-A14): the detail sheet, the long-press actions
 * sheet and the single-task date picker.
 *
 * A screen creates one handle with [rememberTaskInteractions], calls [TaskInteractions.openDetail] and
 * [TaskInteractions.openActions] from its row callbacks, and draws [TaskInteractionHost] once.
 */
@Stable
class TaskInteractions internal constructor(internal val viewModel: TaskViewModel) {

    internal var datePickerTaskId by mutableStateOf<String?>(null)
        private set

    fun openDetail(taskId: String) = viewModel.openDetail(taskId)

    fun openActions(task: TaskUiModel) = viewModel.openActions(task)

    fun toggleStarred(task: TaskUiModel) = viewModel.toggleStarred(task.id, task.isStarred)

    fun openDatePicker(taskId: String) {
        datePickerTaskId = taskId
    }

    internal fun closeDatePicker() {
        datePickerTaskId = null
    }
}

/**
 * Remembers the handle. A screen that already owns a [TaskViewModel] (Inbox) passes it so both share one instance.
 */
@Composable
fun rememberTaskInteractions(viewModel: TaskViewModel = hiltViewModel()): TaskInteractions =
    remember(viewModel) { TaskInteractions(viewModel) }

/** Everything the host draws, as one immutable snapshot. */
@Immutable
data class TaskInteractionState(
    val detail: TaskItem? = null,
    val detailSubtasks: ImmutableList<TaskUiModel> = persistentListOf(),
    val detailTags: ImmutableList<TagItem> = persistentListOf(),
    val detailAttachments: ImmutableList<AttachmentItem> = persistentListOf(),
    val allTags: ImmutableList<TagItem> = persistentListOf(),
    val actionsTask: TaskUiModel? = null,
    val datePickerTaskId: String? = null,
    val supportsSelection: Boolean = false,
    val supportsSkipOccurrence: Boolean = false,
)

/**
 * What the host can ask for. Every method defaults to doing nothing, so previews and tests only override what they
 * check. The real implementation forwards to [TaskViewModel].
 */
@Suppress("TooManyFunctions")
interface TaskInteractionCallbacks {
    // Detail sheet
    fun onTitleChange(taskId: String, title: String) = Unit
    fun onNotesChange(taskId: String, notes: String) = Unit
    fun onDueDateChange(taskId: String, dueDate: String?) = Unit
    fun onPriorityChange(taskId: String, priority: Int) = Unit
    fun onCompletedChange(taskId: String, completed: Boolean) = Unit
    fun onAddSubtask(parentId: String, title: String) = Unit
    fun onAddTag(taskId: String, tagId: String) = Unit
    fun onRemoveTag(taskId: String, tagId: String) = Unit
    fun onCreateTag(taskId: String, name: String, parentTagId: String?) = Unit
    fun onAddFileAttachment(taskId: String, uri: Uri) = Unit
    fun onAddLinkAttachment(taskId: String, url: String, title: String?) = Unit
    fun onOpenAttachment(item: AttachmentItem) = Unit
    fun onDeleteAttachment(attachmentId: String) = Unit
    fun onCloseDetail() = Unit

    // Actions sheet
    fun onCloseActions() = Unit
    fun onToggleCompleted(task: TaskUiModel) = Unit
    fun onToggleStarred(task: TaskUiModel) = Unit
    fun onEditDetails(task: TaskUiModel) = Unit
    fun onChangeDate(task: TaskUiModel) = Unit
    fun onDuplicate(taskId: String) = Unit
    fun onIndent(taskId: String) = Unit
    fun onOutdent(taskId: String) = Unit
    fun onPromote(taskId: String) = Unit
    fun onTrash(taskId: String) = Unit
    fun onSelect(taskId: String) = Unit
    fun onSkipOccurrence(taskId: String) = Unit

    // Date picker
    fun onDatePicked(taskId: String, dueDate: String?) = Unit
    fun onDatePickerDismiss() = Unit
}

/**
 * Route: collects the ViewModel's state and forwards actions to it, then draws [TaskInteractionContent].
 *
 * [visibleTasks] is the list the screen shows, in order; Indent needs it to find the task above. Set
 * [supportsSelection] only on screens that draw a multi-select bar. Pass [onSkipOccurrence] to show "Skip
 * occurrence" for recurring tasks.
 */
@Composable
fun TaskInteractionHost(
    interactions: TaskInteractions,
    visibleTasks: List<TaskUiModel> = emptyList(),
    supportsSelection: Boolean = false,
    onSkipOccurrence: ((taskId: String) -> Unit)? = null,
) {
    val viewModel = interactions.viewModel
    val detail by viewModel.selectedDetailTask.collectAsStateWithLifecycle()
    val detailSubtasks by viewModel.detailSubtasks.collectAsStateWithLifecycle()
    val detailTags by viewModel.detailTags.collectAsStateWithLifecycle()
    val detailAttachments by viewModel.detailAttachments.collectAsStateWithLifecycle()
    val allTags by viewModel.allTags.collectAsStateWithLifecycle()
    val actionsTask by viewModel.selectedActionsTask.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val latestVisibleTasks by rememberUpdatedState(visibleTasks)
    val latestSkipOccurrence by rememberUpdatedState(onSkipOccurrence)
    val callbacks = remember(interactions, context) {
        ViewModelCallbacks(
            interactions = interactions,
            context = context,
            visibleTasks = { latestVisibleTasks },
            skipOccurrence = { taskId -> latestSkipOccurrence?.invoke(taskId) },
        )
    }

    TaskInteractionContent(
        state = TaskInteractionState(
            detail = detail,
            detailSubtasks = detailSubtasks,
            detailTags = detailTags,
            detailAttachments = detailAttachments,
            allTags = allTags,
            actionsTask = actionsTask,
            datePickerTaskId = interactions.datePickerTaskId,
            supportsSelection = supportsSelection,
            supportsSkipOccurrence = onSkipOccurrence != null,
        ),
        callbacks = callbacks,
    )
}

/** Stateless screen: draws whichever sheet [state] asks for. Previewable and testable without Hilt. */
@Composable
fun TaskInteractionContent(state: TaskInteractionState, callbacks: TaskInteractionCallbacks) {
    state.detail?.let { detail ->
        TaskDetailSheet(
            title = detail.title,
            notes = detail.notes,
            dueDate = detail.dueDate,
            dueTime = detail.dueTime,
            priority = detail.priority,
            isCompleted = detail.isCompleted,
            subtasks = state.detailSubtasks,
            tags = state.detailTags,
            allTags = state.allTags,
            attachments = state.detailAttachments,
            recurrenceRule = detail.recurrenceRule,
            onTitleChange = { callbacks.onTitleChange(detail.id, it) },
            onNotesChange = { callbacks.onNotesChange(detail.id, it) },
            onDueDateChange = { callbacks.onDueDateChange(detail.id, it) },
            onPriorityChange = { callbacks.onPriorityChange(detail.id, it) },
            onCompletedChange = { callbacks.onCompletedChange(detail.id, it) },
            onAddSubtask = { callbacks.onAddSubtask(detail.id, it) },
            onSubtaskCompletedChange = { subtaskId, completed -> callbacks.onCompletedChange(subtaskId, completed) },
            onAddTag = { callbacks.onAddTag(detail.id, it) },
            onRemoveTag = { callbacks.onRemoveTag(detail.id, it) },
            onCreateTag = { name, parentId -> callbacks.onCreateTag(detail.id, name, parentId) },
            onAddFileAttachment = { callbacks.onAddFileAttachment(detail.id, it) },
            onAddLinkAttachment = { url, title -> callbacks.onAddLinkAttachment(detail.id, url, title) },
            onOpenAttachment = callbacks::onOpenAttachment,
            onDeleteAttachment = callbacks::onDeleteAttachment,
            onDismissRequest = callbacks::onCloseDetail,
        )
    }

    state.actionsTask?.let { task ->
        TaskActionsSheet(
            task = task,
            onDismissRequest = callbacks::onCloseActions,
            onToggleCompleted = { callbacks.onToggleCompleted(task) },
            onToggleStarred = { callbacks.onToggleStarred(task) },
            onEdit = { callbacks.onEditDetails(task) },
            onChangeDate = { callbacks.onChangeDate(task) },
            onAddSubtask = { callbacks.onEditDetails(task) },
            onDuplicate = { callbacks.onDuplicate(task.id) },
            onIndent = { callbacks.onIndent(task.id) },
            onOutdent = { callbacks.onOutdent(task.id) },
            onPromote = { callbacks.onPromote(task.id) },
            onTrash = { callbacks.onTrash(task.id) },
            onSelect = if (state.supportsSelection) {
                { callbacks.onSelect(task.id) }
            } else {
                null
            },
            onSkipOccurrence = if (state.supportsSkipOccurrence) {
                { callbacks.onSkipOccurrence(task.id) }
            } else {
                null
            },
        )
    }

    state.datePickerTaskId?.let { taskId ->
        OSDatePickerSheet(
            onDismissRequest = callbacks::onDatePickerDismiss,
            onDateSelected = { date, _ -> callbacks.onDatePicked(taskId, date) },
        )
    }
}

/** Forwards every action to the [TaskViewModel]; the only place the host touches it. */
private class ViewModelCallbacks(
    private val interactions: TaskInteractions,
    private val context: Context,
    private val visibleTasks: () -> List<TaskUiModel>,
    private val skipOccurrence: (String) -> Unit,
) : TaskInteractionCallbacks {

    private val viewModel get() = interactions.viewModel

    override fun onTitleChange(taskId: String, title: String) = viewModel.updateTitle(taskId, title)

    override fun onNotesChange(taskId: String, notes: String) = viewModel.updateNotes(taskId, notes)

    override fun onDueDateChange(taskId: String, dueDate: String?) = viewModel.updateDueDate(taskId, dueDate)

    override fun onPriorityChange(taskId: String, priority: Int) = viewModel.updatePriority(taskId, priority)

    override fun onCompletedChange(taskId: String, completed: Boolean) = viewModel.toggleCompleted(taskId, completed)

    override fun onAddSubtask(parentId: String, title: String) = viewModel.addSubtask(parentId, title)

    override fun onAddTag(taskId: String, tagId: String) = viewModel.addTagToTask(taskId, tagId)

    override fun onRemoveTag(taskId: String, tagId: String) = viewModel.removeTagFromTask(taskId, tagId)

    override fun onCreateTag(taskId: String, name: String, parentTagId: String?) =
        viewModel.createTagAndAddToTask(taskId, name, parentTagId)

    override fun onAddFileAttachment(taskId: String, uri: Uri) = viewModel.addFileAttachment(taskId, uri)

    override fun onAddLinkAttachment(taskId: String, url: String, title: String?) =
        viewModel.addLinkAttachment(taskId, url, title)

    override fun onOpenAttachment(item: AttachmentItem) = viewModel.openAttachment(item, context)

    override fun onDeleteAttachment(attachmentId: String) = viewModel.deleteAttachment(attachmentId)

    override fun onCloseDetail() = viewModel.closeDetail()

    override fun onCloseActions() = viewModel.closeActions()

    override fun onToggleCompleted(task: TaskUiModel) = viewModel.toggleCompleted(task.id, !task.isCompleted)

    override fun onToggleStarred(task: TaskUiModel) = viewModel.toggleStarred(task.id, task.isStarred)

    override fun onEditDetails(task: TaskUiModel) {
        viewModel.closeActions()
        viewModel.openDetail(task.id)
    }

    override fun onChangeDate(task: TaskUiModel) {
        viewModel.closeActions()
        interactions.openDatePicker(task.id)
    }

    override fun onDuplicate(taskId: String) = viewModel.duplicateTask(taskId)

    override fun onIndent(taskId: String) = viewModel.indentUnderPreviousTask(taskId, visibleTasks())

    override fun onOutdent(taskId: String) = viewModel.outdentSubtask(taskId)

    override fun onPromote(taskId: String) = viewModel.promoteSubtask(taskId)

    override fun onTrash(taskId: String) = viewModel.trashTask(taskId)

    override fun onSelect(taskId: String) = viewModel.enterSelectionMode(taskId)

    override fun onSkipOccurrence(taskId: String) = skipOccurrence(taskId)

    override fun onDatePicked(taskId: String, dueDate: String?) {
        viewModel.updateDueDate(taskId, dueDate)
        interactions.closeDatePicker()
    }

    override fun onDatePickerDismiss() = interactions.closeDatePicker()
}

@Preview(name = "Actions sheet", showBackground = true)
@Composable
private fun TaskInteractionContentActionsPreview() {
    OS11Theme {
        TaskInteractionContent(
            state = TaskInteractionState(actionsTask = TaskUiModel(id = "task-1", title = "Write the weekly report")),
            callbacks = object : TaskInteractionCallbacks {},
        )
    }
}

@Preview(name = "Date picker", showBackground = true)
@Composable
private fun TaskInteractionContentDatePickerPreview() {
    OS11Theme {
        TaskInteractionContent(
            state = TaskInteractionState(datePickerTaskId = "task-1"),
            callbacks = object : TaskInteractionCallbacks {},
        )
    }
}
