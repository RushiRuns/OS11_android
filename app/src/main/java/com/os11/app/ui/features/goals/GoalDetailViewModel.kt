package com.os11.app.ui.features.goals

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.os11.app.service.area.AreaItem
import com.os11.app.service.area.AreaService
import com.os11.app.service.goal.CheckInEntry
import com.os11.app.service.goal.GoalEdit
import com.os11.app.service.goal.GoalService
import com.os11.app.service.goal.KeyResultEdit
import com.os11.app.service.goal.KeyResultItem
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.service.project.ProjectService
import com.os11.app.service.settings.SettingsService
import com.os11.app.service.task.TaskService
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.okr.KeyResultStatus
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.result.AppResult
import com.os11.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val SUBSCRIPTION_TIMEOUT_MS = 5000L

/** Which dialog on the detail screen is open. At most one at a time. */
sealed interface GoalDialog {
    data object None : GoalDialog
    data object EditGoal : GoalDialog
    data object Actions : GoalDialog
    data object CheckIn : GoalDialog

    /** [keyResultId] null means a new key result. */
    data class KeyResult(val keyResultId: String?) : GoalDialog
    data class LinkWork(val keyResultId: String) : GoalDialog
}

data class GoalDetailUiState(
    val goal: ObjectiveItem? = null,
    val isLoading: Boolean = true,
    val areas: List<AreaItem> = emptyList(),
    val today: String = "",
    val dialog: GoalDialog = GoalDialog.None,
    val projectOptions: List<LinkOption> = emptyList(),
    val taskOptions: List<LinkOption> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
@Suppress("TooManyFunctions")
class GoalDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val goalService: GoalService,
    areaService: AreaService,
    taskService: TaskService,
    projectService: ProjectService,
    private val settingsService: SettingsService,
    clock: Clock,
) : ViewModel() {

    private val goalId: String = checkNotNull(savedStateHandle["goalId"])
    private val today = MutableStateFlow(clock.today())
    private val dialog = MutableStateFlow<GoalDialog>(GoalDialog.None)
    private val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch { today.value = settingsService.calculateLogicalToday() }
    }

    private val allGoals = goalService.observeGoals(today)

    private data class Source(val goals: List<ObjectiveItem>, val areas: List<AreaItem>, val today: String)

    private val source = combine(
        allGoals,
        areaService.observeAreaItems(DeterministicIds.defaultWorkspaceId()),
        today,
    ) { goals, areas, day -> Source(goals, areas, day) }

    private val workOptions = combine(
        taskService.observeAllTasks(),
        projectService.observeProjectItems(DeterministicIds.defaultWorkspaceId()),
        allGoals,
        dialog,
    ) { tasks, projects, goals, dlg ->
        val target =
            (dlg as? GoalDialog.LinkWork)?.keyResultId
                ?: return@combine emptyList<LinkOption>() to emptyList<LinkOption>()
        val keyResults = goals.flatMap { it.keyResults }
        val taskHome = keyResults.flatMap { kr -> kr.linkedTasks.map { it.id to kr } }.toMap()
        val projectHome = keyResults.flatMap { kr -> kr.linkedProjects.map { it.id to kr } }.toMap()
        val projectOptions = projects.filter { it.status != "archived" && projectHome[it.id]?.id != target }
            .map { LinkOption(it.id, it.name, projectHome[it.id]?.let { kr -> "In ${kr.title}" }) }
        val taskOptions = tasks.filter { !it.isCompleted && it.parentTaskId == null && taskHome[it.id]?.id != target }
            .map { LinkOption(it.id, it.title, taskHome[it.id]?.let { kr -> "In ${kr.title}" }) }
        projectOptions to taskOptions
    }

    val uiState: StateFlow<GoalDetailUiState> = combine(
        source,
        workOptions,
        dialog,
        error,
    ) { src, (projectOptions, taskOptions), dlg, err ->
        GoalDetailUiState(
            goal = src.goals.firstOrNull { it.id == goalId },
            isLoading = false,
            areas = src.areas,
            today = src.today,
            dialog = dlg,
            projectOptions = projectOptions,
            taskOptions = taskOptions,
            error = err,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), GoalDetailUiState())

    fun show(next: GoalDialog) {
        error.value = null
        dialog.value = next
    }

    fun close() {
        error.value = null
        dialog.value = GoalDialog.None
    }

    /** Runs [action]; on success closes the dialog, on failure keeps it open and shows the message. */
    private fun <T> launchAndClose(action: suspend () -> AppResult<T>) {
        viewModelScope.launch {
            when (val result = action()) {
                is AppResult.Ok -> close()
                is AppResult.Err -> error.value = result.error.userMessage()
            }
        }
    }

    fun saveGoal(edit: GoalEdit) = launchAndClose { goalService.updateGoal(goalId, edit) }

    fun setStatus(goal: ObjectiveItem, status: ObjectiveStatus) {
        viewModelScope.launch {
            close()
            goalService.setGoalStatus(goal.id, status, statusUndoLabel(goal.title, status))
        }
    }

    fun deleteGoal(onDeleted: () -> Unit) {
        viewModelScope.launch {
            close()
            if (goalService.deleteGoal(goalId).isOk) onDeleted()
        }
    }

    fun saveKeyResult(keyResultId: String?, edit: KeyResultEdit, resetHistory: Boolean) = launchAndClose {
        if (keyResultId == null) {
            goalService.addKeyResult(goalId, edit)
        } else {
            goalService.updateKeyResult(keyResultId, edit, resetHistory)
        }
    }

    fun deleteKeyResult(keyResultId: String) {
        viewModelScope.launch { goalService.deleteKeyResult(keyResultId) }
    }

    fun recordCheckIns(entries: List<CheckInEntry>) = launchAndClose {
        goalService.recordCheckIns(entries, today.value)
    }

    /** The quick "update number" on a metric key result: a check-in that keeps its current health. */
    fun quickUpdate(keyResult: KeyResultItem, value: Double) {
        viewModelScope.launch {
            val status = keyResult.status ?: KeyResultStatus.ON_TRACK
            val entry = CheckInEntry(keyResult.id, value, status, null)
            goalService.recordCheckIns(listOf(entry), today.value)
        }
    }

    fun toggleHabitToday(keyResultId: String) {
        viewModelScope.launch { goalService.toggleHabit(keyResultId, today.value) }
    }

    fun linkTask(keyResultId: String, taskId: String) = linkAndClose { goalService.linkTask(keyResultId, taskId) }

    fun linkProject(keyResultId: String, projectId: String) =
        linkAndClose { goalService.linkProject(keyResultId, projectId) }

    private fun linkAndClose(action: suspend () -> AppResult<Unit>) {
        viewModelScope.launch {
            action()
            close()
        }
    }

    fun unlinkTask(taskId: String) {
        viewModelScope.launch { goalService.unlinkTask(taskId) }
    }

    fun unlinkProject(projectId: String) {
        viewModelScope.launch { goalService.unlinkProject(projectId) }
    }
}
