package com.os11.app.ui.features.goals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.os11.app.service.area.AreaItem
import com.os11.app.service.area.AreaService
import com.os11.app.service.goal.CheckInEntry
import com.os11.app.service.goal.GoalService
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.service.settings.SettingsService
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.PeriodKind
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

data class GoalsUiState(
    val goals: List<ObjectiveItem> = emptyList(),
    val areas: List<AreaItem> = emptyList(),
    val today: String = "",
    val isGoalsEnabled: Boolean = true,
    val isLoading: Boolean = true,
    val isCreateOpen: Boolean = false,
    /** The goal whose check-in sheet is open. */
    val checkInGoalId: String? = null,
    /** The goal whose action menu is open. */
    val menuGoalId: String? = null,
    val error: String? = null,
)

@HiltViewModel
@Suppress("TooManyFunctions")
class GoalsViewModel @Inject constructor(
    private val goalService: GoalService,
    private val areaService: AreaService,
    private val settingsService: SettingsService,
    clock: Clock,
) : ViewModel() {

    private val today = MutableStateFlow(clock.today())
    private val isCreateOpen = MutableStateFlow(false)
    private val checkInGoalId = MutableStateFlow<String?>(null)
    private val menuGoalId = MutableStateFlow<String?>(null)
    private val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch { today.value = settingsService.calculateLogicalToday() }
    }

    private data class Data(
        val goals: List<ObjectiveItem>,
        val areas: List<AreaItem>,
        val today: String,
        val enabled: Boolean,
    )

    private val data = combine(
        goalService.observeGoals(today),
        areaService.observeAreaItems(DeterministicIds.defaultWorkspaceId()),
        today,
        settingsService.observeModuleEnabled("goals"),
    ) { goals, areas, day, enabled -> Data(goals, areas, day, enabled) }

    private data class Ui(val create: Boolean, val checkIn: String?, val menu: String?, val error: String?)

    val uiState: StateFlow<GoalsUiState> = combine(
        data,
        combine(isCreateOpen, checkInGoalId, menuGoalId, error) { c, i, m, e -> Ui(c, i, m, e) },
    ) { d, ui ->
        GoalsUiState(
            goals = d.goals,
            areas = d.areas,
            today = d.today,
            isGoalsEnabled = d.enabled,
            isLoading = false,
            isCreateOpen = ui.create,
            checkInGoalId = ui.checkIn,
            menuGoalId = ui.menu,
            error = ui.error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), GoalsUiState())

    fun openCreate() {
        isCreateOpen.value = true
    }

    fun closeCreate() {
        isCreateOpen.value = false
    }

    fun openCheckIn(goalId: String) {
        checkInGoalId.value = goalId
    }

    fun closeCheckIn() {
        checkInGoalId.value = null
    }

    fun openMenu(goalId: String) {
        menuGoalId.value = goalId
    }

    fun closeMenu() {
        menuGoalId.value = null
    }

    fun clearError() {
        error.value = null
    }

    /** Creates the goal and reports its id so the screen can open it. Shows the validation message otherwise. */
    fun createGoal(title: String, kind: PeriodKind, start: String, end: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val result = goalService.createGoal(title, kind, start, end)
            val id = result.getOrNull()
            if (id != null) {
                isCreateOpen.value = false
                onCreated(id)
            } else {
                error.value = (result as? AppResult.Err)?.error?.userMessage()
            }
        }
    }

    fun setStatus(goal: ObjectiveItem, status: ObjectiveStatus) {
        viewModelScope.launch {
            menuGoalId.value = null
            goalService.setGoalStatus(goal.id, status, statusUndoLabel(goal.title, status))
        }
    }

    fun delete(goal: ObjectiveItem) {
        viewModelScope.launch {
            menuGoalId.value = null
            goalService.deleteGoal(goal.id)
        }
    }

    fun recordCheckIns(entries: List<CheckInEntry>) {
        viewModelScope.launch {
            val result = goalService.recordCheckIns(entries, today.value)
            checkInGoalId.value = null
            (result as? AppResult.Err)?.let { error.value = it.error.userMessage() }
        }
    }
}

internal fun statusUndoLabel(title: String, status: ObjectiveStatus): String = when (status) {
    ObjectiveStatus.COMPLETED -> "Completed \"$title\""
    ObjectiveStatus.PAUSED -> "Paused \"$title\""
    ObjectiveStatus.ARCHIVED -> "Archived \"$title\""
    ObjectiveStatus.ACTIVE -> "Reopened \"$title\""
}
