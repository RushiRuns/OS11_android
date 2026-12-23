package com.os11.app.ui.features.smartlists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.os11.app.service.area.AreaService
import com.os11.app.service.project.ProjectService
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.task.TaskService
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSInlineAddRow
import com.os11.app.ui.components.OSListHeader
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.components.countText
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.TaskSelectionBar
import com.os11.app.ui.features.task.TaskTreeFlattener
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.features.task.rememberTaskSelection
import com.os11.app.ui.features.task.rememberTickedRows
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.id.DeterministicIds
import com.os11.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Used in the Waiting For list when a task is added without saying who it is waiting on. */
private const val UNKNOWN_WAITING_ON = "Someone"

@HiltViewModel
class BucketTasksViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val taskService: TaskService,
    private val taskSchedulingService: TaskSchedulingService,
    private val areaService: AreaService,
    private val projectService: ProjectService,
    private val clock: Clock,
) : ViewModel() {

    val bucketType: String = savedStateHandle["bucketType"] ?: "anytime"
    private val workspaceId = DeterministicIds.defaultWorkspaceId()

    private val sourceFlow = if (bucketType == "waiting") {
        taskService.observeWaitingTasks()
    } else {
        taskService.observeBucketTasks(bucketType)
    }

    val tasks: StateFlow<List<TaskUiModel>> = combine(
        sourceFlow,
        areaService.observeAreaItems(workspaceId),
        projectService.observeProjectItems(workspaceId),
    ) { rawTasks, areas, projects ->
        val projectMap = projects.associate { it.id to it.name }
        val areaMap = areas.associate { it.id to it.name }
        TaskTreeFlattener.flatten(
            tasks = rawTasks,
            todayIso = clock.today(),
            projectNames = projectMap,
            areaNames = areaMap,
        ).toImmutableList()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList(),
    )

    /** [waitingOn] only matters in the Waiting For list; blank means the person is not known yet. */
    fun addTask(title: String, waitingOn: String = "") {
        if (title.isBlank()) return
        viewModelScope.launch {
            val result = taskService.createTask(
                title = title.trim(),
                workspaceId = workspaceId,
            )
            val taskId = result.getOrNull()?.id
            if (taskId != null) {
                if (bucketType == "waiting") {
                    taskSchedulingService.setWaiting(taskId, waitingOn.trim().ifEmpty { UNKNOWN_WAITING_ON }, null)
                } else {
                    taskSchedulingService.moveToBucket(taskId, bucketType)
                }
            }
        }
    }

    fun setCompleted(taskId: String, completed: Boolean) {
        viewModelScope.launch { taskService.setCompleted(taskId, completed) }
    }

    fun toggleStar(taskId: String) {
        viewModelScope.launch { taskService.toggleStar(taskId) }
    }

    fun skipOccurrence(id: String) {
        viewModelScope.launch { taskSchedulingService.skipOccurrence(id) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BucketTasksScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BucketTasksViewModel = hiltViewModel(),
) {
    val bucketType = viewModel.bucketType
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    val interactions = rememberTaskInteractions()
    val selection = rememberTaskSelection(interactions)
    var newTaskTitle by remember { mutableStateOf("") }
    var waitingOnName by remember { mutableStateOf("") }
    val ticked = rememberTickedRows()
    val shown = ticked.apply(tasks)

    val screenTitle = when (bucketType) {
        "waiting" -> "Waiting For"
        "someday" -> "Someday"
        else -> "Anytime"
    }

    val emptyMessage = when (bucketType) {
        "waiting" -> "No delegated or blocked tasks waiting for someone."
        "someday" -> "No ideas or future projects parked in Someday."
        else -> "No tasks scheduled for anytime execution."
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        OSListHeader(title = screenTitle, subtitle = countText(tasks.size, "task"), onBack = onNavigateBack)

        // Quick add row
        OSInlineAddRow(
            value = newTaskTitle,
            onValueChange = { newTaskTitle = it },
            placeholder = "Add a task to $screenTitle",
            addDescription = "Add task",
            onAdd = {
                if (newTaskTitle.isNotBlank()) {
                    viewModel.addTask(newTaskTitle, waitingOnName)
                    newTaskTitle = ""
                    waitingOnName = ""
                }
            },
        )
        if (bucketType == "waiting") {
            OSTextField(
                value = waitingOnName,
                onValueChange = { waitingOnName = it },
                placeholder = "Waiting on (optional, default: $UNKNOWN_WAITING_ON)",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s4),
            )
        }

        // Task list
        if (shown.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.s4),
                contentAlignment = Alignment.Center,
            ) {
                OSEmptyState(
                    title = "Nothing here",
                    description = emptyMessage,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = spacing.s4),
            ) {
                items(
                    items = shown,
                    key = { it.id },
                ) { task ->
                    TaskRow(
                        task = task,
                        onCompletedChange = { completed ->
                            ticked.mark(shown, task.id, completed)
                            viewModel.setCompleted(task.id, completed)
                        },
                        onClick = { interactions.openDetail(task.id) },
                        onLongClick = { selection.onLongPress(task.id) },
                        isSelectionMode = selection.isActive,
                        isSelected = selection.isSelected(task.id),
                        onSelectionChange = { selection.toggle(task.id) },
                        onStarClick = {
                            viewModel.toggleStar(task.id)
                        },
                        onWhenClick = { interactions.openDatePicker(task.id) },
                    )
                }
            }
        }
        TaskSelectionBar(selection = selection, interactions = interactions, visibleTasks = tasks)
    }

    TaskInteractionHost(
        interactions = interactions,
        visibleTasks = tasks,
        onSkipOccurrence = viewModel::skipOccurrence,
    )
}
