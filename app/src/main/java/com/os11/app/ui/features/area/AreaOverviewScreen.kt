package com.os11.app.ui.features.area

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.project.ProjectItem
import com.os11.app.ui.components.OSConfirmDialog
import com.os11.app.ui.components.OSEditEntityDialog
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.theme.OS11Theme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AreaOverviewScreen(
    onNavigateBack: () -> Unit,
    onProjectClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AreaOverviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    var quickAddText by remember { mutableStateOf("") }
    val interactions = rememberTaskInteractions()
    var menuExpanded by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val message by viewModel.message.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        // 1. Header with back button and Area name
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                OSIconButton(
                    onClick = onNavigateBack,
                    contentDescription = "Back",
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = null,
                        tint = colors.textPrimary,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                )
                Text(
                    text = state.area?.name ?: "Area Overview",
                    style = type.subViewTitle.copy(color = colors.textPrimary),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${state.totalTaskCount} tasks",
                    style = type.meta.copy(color = colors.textSecondary),
                )
                Box {
                    OSIconButton(onClick = { menuExpanded = true }, contentDescription = "Area options") {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = null,
                            tint = colors.textPrimary,
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Edit name, icon, color") },
                            onClick = {
                                menuExpanded = false
                                showEditDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete area...") },
                            onClick = {
                                menuExpanded = false
                                showDeleteDialog = true
                            },
                        )
                    }
                }
            }
        }

        // 2. Project Cards Carousel / Row
        if (state.projects.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.s2),
            ) {
                Text(
                    text = "Projects (${state.projects.size})",
                    style = type.sectionHeader.copy(color = colors.textPrimary),
                    modifier = Modifier.padding(horizontal = spacing.s4),
                )
                Spacer(modifier = Modifier.height(spacing.s2))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = spacing.s4),
                ) {
                    items(
                        items = state.projects,
                        key = { it.id },
                    ) { project ->
                        ProjectOverviewCard(
                            project = project,
                            onClick = { onProjectClick(project.id) },
                        )
                    }
                }
            }
        }

        // 3. Loose Tasks Header & Inline Add
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OSTextField(
                value = quickAddText,
                onValueChange = { quickAddText = it },
                modifier = Modifier.weight(1f),
                placeholder = "Add loose task in this area...",
            )
            OSIconButton(
                onClick = {
                    if (quickAddText.isNotBlank()) {
                        viewModel.addLooseTask(quickAddText.trim())
                        quickAddText = ""
                    }
                },
                contentDescription = "Add loose task",
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = colors.accent,
                )
            }
        }

        // 4. Loose Tasks List
        if (state.looseTasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.s4),
                contentAlignment = Alignment.Center,
            ) {
                OSEmptyState(
                    title = "No loose tasks",
                    description = "Tasks not associated with a project in this area will appear here.",
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(
                    items = state.looseTasks,
                    key = { it.id },
                    contentType = { "task_row" },
                ) { task ->
                    TaskRow(
                        task = task,
                        onCompletedChange = { viewModel.setCompleted(task.id, it) },
                        onClick = { interactions.openDetail(task.id) },
                        onLongClick = { interactions.openActions(task) },
                        onStarClick = { viewModel.toggleStar(task.id) },
                        onWhenClick = { interactions.openDatePicker(task.id) },
                    )
                }
            }
        }
    }

    TaskInteractionHost(interactions = interactions, visibleTasks = state.looseTasks)

    state.area?.let { area ->
        if (showEditDialog) {
            OSEditEntityDialog(
                title = "Edit area",
                initialName = area.name,
                initialIcon = area.icon,
                initialColor = area.color,
                onConfirm = viewModel::updateArea,
                onDismiss = { showEditDialog = false },
            )
        }
        if (showDeleteDialog) {
            OSConfirmDialog(
                title = "Delete \"${area.name}\"?",
                message = "An area can only be deleted when it has no projects or tasks, and it cannot be the last " +
                    "one. You can undo this right after.",
                confirmLabel = "Delete",
                onConfirm = { viewModel.deleteArea(onDeleted = onNavigateBack) },
                onDismiss = { showDeleteDialog = false },
            )
        }
    }

    message?.let { reason ->
        OSConfirmDialog(
            title = "Can't do that",
            message = reason,
            confirmLabel = "OK",
            onConfirm = {},
            onDismiss = viewModel::clearMessage,
        )
    }
}

@Composable
private fun ProjectOverviewCard(project: ProjectItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val radius = OS11Theme.radius

    Column(
        modifier = modifier
            .size(width = 140.dp, height = 80.dp)
            .clip(RoundedCornerShape(radius.md))
            .background(colors.surfaceRaised)
            .border(spacing.px, colors.borderSubtle, RoundedCornerShape(radius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(spacing.s3),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = project.name,
            style = type.body.copy(color = colors.textPrimary),
            maxLines = 1,
        )
        Text(
            text = project.status.replaceFirstChar { it.uppercase() },
            style = type.meta.copy(color = colors.textSecondary),
        )
    }
}
