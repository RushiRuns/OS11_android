package com.os11.app.ui.features.project

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.area.AreaItem
import com.os11.app.service.project.SectionItem
import com.os11.app.ui.components.OSBackBar
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSConfirmDialog
import com.os11.app.ui.components.OSEditEntityDialog
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSInlineAddRow
import com.os11.app.ui.components.OSMoreButton
import com.os11.app.ui.components.OSSnackbarHost
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskSelectionBar
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.features.task.rememberTaskSelection
import com.os11.app.ui.theme.OS11Theme
import kotlinx.coroutines.launch

/** Where a task typed into the "add task" dialog goes: a section, or null for the unsectioned part of the project. */
private data class NewTaskTarget(val sectionId: String?)

/**
 * A project, as drawn on the "Project with OS11 character" board (ADR-A16, D5): a back chevron and a "more" button, the
 * project's card, and the sections. The views (List, Board, Timeline, Calendar, Table) are in the "more" menu; the
 * status chip is on the card; adding a task is the last row of the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
fun ProjectScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProjectViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var newTaskText by remember { mutableStateOf("") }
    val interactions = rememberTaskInteractions()
    val selection = rememberTaskSelection(interactions)
    var selectedTaskForDependencies by remember { mutableStateOf<TaskUiModel?>(null) }

    var newTaskTarget by remember { mutableStateOf<NewTaskTarget?>(null) }
    var showEditProjectDialog by remember { mutableStateOf(false) }
    var showMoveProjectDialog by remember { mutableStateOf(false) }
    var showDeleteProjectDialog by remember { mutableStateOf(false) }
    val areas by viewModel.areas.collectAsStateWithLifecycle()
    var showAddSectionDialog by remember { mutableStateOf(false) }
    var editingSectionForRename by remember { mutableStateOf<SectionItem?>(null) }
    var showMilestonesSheet by remember { mutableStateOf(false) }
    var projectMenuExpanded by remember { mutableStateOf(false) }
    var exportedCsvContent by remember { mutableStateOf<String?>(null) }

    val menuActions = ProjectMenuActions(
        onSelectView = viewModel::selectView,
        onAddSection = { showAddSectionDialog = true },
        onMilestones = { showMilestonesSheet = true },
        onEdit = { showEditProjectDialog = true },
        onMove = { showMoveProjectDialog = true },
        onDelete = { showDeleteProjectDialog = true },
        onExport = { viewModel.exportProjectToCsv { csv -> exportedCsvContent = csv } },
        onArchive = {
            viewModel.archiveProject()
            scope.launch { snackbarHostState.showSnackbar("Project archived") }
        },
        onUnarchive = viewModel::unarchiveProject,
    )
    val newTask = ProjectNewTask(
        text = newTaskText,
        onTextChange = { newTaskText = it },
        onAdd = {
            if (newTaskText.isNotBlank()) {
                viewModel.addTaskToProject(newTaskText.trim())
                newTaskText = ""
            }
        },
    )
    val listActions = ProjectListActions(
        onCompletedChange = { id, comp -> viewModel.setCompleted(id, comp) },
        onTaskClick = { interactions.openDetail(it.id) },
        selection = selection,
        onToggleStar = { viewModel.toggleStar(it) },
        onTaskWhen = interactions::openDatePicker,
        onToggleCollapse = { secId, coll -> viewModel.toggleSectionCollapse(secId, coll) },
        onRenameSection = { editingSectionForRename = it },
        onMoveSectionUp = { sec ->
            val ids = state.sections.map { it.id }.toMutableList()
            val idx = ids.indexOf(sec.id)
            if (idx > 0) {
                ids.removeAt(idx)
                ids.add(idx - 1, sec.id)
                viewModel.reorderSections(ids)
            }
        },
        onMoveSectionDown = { sec ->
            val ids = state.sections.map { it.id }.toMutableList()
            val idx = ids.indexOf(sec.id)
            if (idx in 0 until ids.size - 1) {
                ids.removeAt(idx)
                ids.add(idx + 1, sec.id)
                viewModel.reorderSections(ids)
            }
        },
        onDeleteSection = { sec -> viewModel.deleteSection(sec.id) },
        onAddSectionClick = { showAddSectionDialog = true },
        onAddTaskToSection = { secId -> newTaskTarget = NewTaskTarget(secId) },
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        OSBackBar(
            onBack = onNavigateBack,
            more = {
                Box {
                    OSMoreButton(description = "Project options", onClick = { projectMenuExpanded = true })
                    ProjectActionsMenu(
                        expanded = projectMenuExpanded,
                        onDismiss = { projectMenuExpanded = false },
                        selectedView = state.selectedView,
                        isArchived = state.project?.status == "archived",
                        actions = menuActions,
                    )
                }
            },
        )

        // Archived banner
        if (state.project?.status == "archived") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceRaised)
                    .padding(horizontal = spacing.s4, vertical = spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Icon(
                        imageVector = OSIcons.Archive,
                        contentDescription = null,
                        tint = colors.textSecondary,
                    )
                    Text(
                        text = "This project is archived",
                        style = type.body.copy(color = colors.textSecondary),
                    )
                }
                OSButton(
                    onClick = { viewModel.unarchiveProject() },
                ) {
                    Text("Unarchive")
                }
            }
        }

        // The active view
        Box(modifier = Modifier.weight(1f)) {
            when (state.selectedView) {
                "board" -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ProjectCompactTitle(state.project, state.completedCount, state.totalCount)
                        Box(modifier = Modifier.weight(1f)) {
                            ProjectBoardView(
                                sections = state.sections,
                                tasks = state.tasks,
                                onCompletedChange = { id, comp -> viewModel.setCompleted(id, comp) },
                                onTaskClick = { interactions.openDetail(it.id) },
                                selection = selection,
                                onMoveTaskToSection = { taskId, targetSecId ->
                                    viewModel.moveTaskToSection(taskId, targetSecId)
                                },
                                onAddTaskToSection = { secId -> newTaskTarget = NewTaskTarget(secId) },
                            )
                        }
                        OSInlineAddRow(
                            value = newTask.text,
                            onValueChange = newTask.onTextChange,
                            placeholder = "New task",
                            addDescription = "Add task",
                            icon = OSIcons.PlusCircle,
                            accentPlaceholder = true,
                            onAdd = newTask.onAdd,
                        )
                    }
                }
                "timeline" -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ProjectCompactTitle(state.project, state.completedCount, state.totalCount)
                        ProjectTimelineView(
                            tasks = state.tasks,
                            milestones = state.milestones,
                            dependencies = state.dependencies,
                            zoomWeeks = state.timelineZoomWeeks,
                            onToggleZoom = { viewModel.toggleTimelineZoom() },
                            onOpenMilestones = { showMilestonesSheet = true },
                            onOpenDependencies = { selectedTaskForDependencies = it },
                        )
                    }
                }
                "calendar" -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ProjectCompactTitle(state.project, state.completedCount, state.totalCount)
                        ProjectCalendarView(
                            tasks = state.tasks,
                            referenceDate = state.referenceDate,
                            selectedDate = state.selectedDate,
                            datesWithTasks = state.datesWithTasks,
                            onDateSelected = { viewModel.onDateSelected(it) },
                            onWeekOffsetChange = { viewModel.onWeekOffsetChange(it) },
                            onCompletedChange = { id, comp -> viewModel.setCompleted(id, comp) },
                            onTaskClick = { interactions.openDetail(it.id) },
                            selection = selection,
                            onToggleStar = { viewModel.toggleStar(it) },
                            onTaskWhen = interactions::openDatePicker,
                        )
                    }
                }
                else -> {
                    // "list" or "table"
                    ProjectListView(
                        sections = state.sections,
                        tasks = state.tasks,
                        actions = listActions,
                        newTask = newTask,
                        header = {
                            Column {
                                ProjectHeaderCard(
                                    project = state.project,
                                    areaName = state.areaName,
                                    areaColorIndex = state.areaColorIndex,
                                    completed = state.completedCount,
                                    total = state.totalCount,
                                    onStatusChange = viewModel::updateProjectStatus,
                                )
                                if (state.selectedView == "table") {
                                    Text(
                                        text = "Table View (List Layout)",
                                        style = type.meta.copy(color = colors.textTertiary),
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
        TaskSelectionBar(selection = selection, interactions = interactions, visibleTasks = state.tasks)

        OSSnackbarHost(hostState = snackbarHostState)
    }

    // Dialogs & Sheets
    state.project?.let { project ->
        if (showEditProjectDialog) {
            OSEditEntityDialog(
                title = "Edit project",
                initialName = project.name,
                initialIcon = project.icon,
                initialColor = project.color,
                onConfirm = viewModel::updateProject,
                onDismiss = { showEditProjectDialog = false },
            )
        }
        if (showMoveProjectDialog) {
            MoveProjectDialog(
                areas = areas,
                currentAreaId = project.areaId,
                onSelect = viewModel::moveToArea,
                onDismiss = { showMoveProjectDialog = false },
            )
        }
        if (showDeleteProjectDialog) {
            OSConfirmDialog(
                title = "Delete \"${project.name}\"?",
                message = "Its ${state.totalCount} tasks go to Trash and can be restored from there. " +
                    "You can also undo this right after.",
                confirmLabel = "Delete",
                onConfirm = { viewModel.deleteProject(onDeleted = onNavigateBack) },
                onDismiss = { showDeleteProjectDialog = false },
            )
        }
    }

    newTaskTarget?.let { target ->
        NewTaskDialog(
            onDismiss = { newTaskTarget = null },
            onConfirm = { title -> viewModel.addTaskToProject(title, target.sectionId) },
        )
    }

    if (showAddSectionDialog) {
        AddSectionDialog(
            onDismiss = { showAddSectionDialog = false },
            onConfirm = { name -> viewModel.createSection(name) },
        )
    }

    editingSectionForRename?.let { section ->
        RenameSectionDialog(
            initialName = section.name,
            onDismiss = { editingSectionForRename = null },
            onConfirm = { newName -> viewModel.renameSection(section.id, newName) },
        )
    }

    if (showMilestonesSheet) {
        ProjectMilestonesSheet(
            milestones = state.milestones,
            onToggleCompleted = { id, comp -> viewModel.toggleMilestoneCompleted(id, comp) },
            onDeleteMilestone = { id -> viewModel.deleteMilestone(id) },
            onCreateMilestone = { title, date -> viewModel.createMilestone(title, date) },
            onDismissRequest = { showMilestonesSheet = false },
        )
    }

    selectedTaskForDependencies?.let { task ->
        ProjectDependenciesSheet(
            task = task,
            allTasks = state.tasks,
            dependencies = state.dependencies,
            errorMessage = state.errorMessage,
            onAddDependency = { tId, depId -> viewModel.addDependency(tId, depId) },
            onRemoveDependency = { tId, depId -> viewModel.removeDependency(tId, depId) },
            onClearErrorMessage = { viewModel.clearErrorMessage() },
            onDismissRequest = {
                viewModel.clearErrorMessage()
                selectedTaskForDependencies = null
            },
        )
    }

    exportedCsvContent?.let { csv ->
        ExportCsvDialog(
            csv = csv,
            onShare = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, csv)
                    setType("text/plain")
                }
                context.startActivity(Intent.createChooser(sendIntent, "Share Project CSV"))
            },
            onDismiss = { exportedCsvContent = null },
        )
    }

    TaskInteractionHost(interactions = interactions, visibleTasks = state.tasks)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportCsvDialog(csv: String, onShare: () -> Unit, onDismiss: () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(OS11Theme.radius.lg))
                .background(colors.surfaceRaised)
                .padding(spacing.s4),
        ) {
            Text(
                text = "Export Project CSV",
                style = type.panelTitle.copy(color = colors.textPrimary),
            )
            Spacer(modifier = Modifier.height(spacing.s2))
            Text(
                text = "CSV data successfully generated (${csv.lines().size} lines).",
                style = type.body.copy(color = colors.textSecondary),
            )
            Spacer(modifier = Modifier.height(spacing.s4))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                OSButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Close")
                }
                OSButton(
                    onClick = {
                        onShare()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Share")
                }
            }
        }
    }
}

/** Picks the area a project moves to. Its open tasks follow it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoveProjectDialog(
    areas: List<AreaItem>,
    currentAreaId: String?,
    onSelect: (areaId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(OS11Theme.radius.lg))
                .background(colors.surfaceRaised)
                .padding(spacing.s4),
        ) {
            Text(text = "Move to area", style = type.panelTitle.copy(color = colors.textPrimary))
            Spacer(modifier = Modifier.height(spacing.s2))
            areas.forEach { area ->
                val isCurrent = area.id == currentAreaId
                Text(
                    text = if (isCurrent) "${area.name} (current)" else area.name,
                    style = type.body.copy(color = if (isCurrent) colors.textTertiary else colors.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = spacing.s12)
                        .clickable(enabled = !isCurrent, role = Role.Button) {
                            onSelect(area.id)
                            onDismiss()
                        }
                        .padding(vertical = spacing.s3),
                )
            }
        }
    }
}
