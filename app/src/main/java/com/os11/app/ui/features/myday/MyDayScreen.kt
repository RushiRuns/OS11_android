package com.os11.app.ui.features.myday

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Star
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSProgressBar
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.theme.OS11Theme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyDayScreen(
    modifier: Modifier = Modifier,
    onNavigateToDayPlan: () -> Unit = {},
    viewModel: MyDayViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    var quickAddText by remember { mutableStateOf("") }
    val interactions = rememberTaskInteractions()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        // 1. Header: Date, Agenda icon, and Completion Summary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.logicalToday.ifEmpty { "Today" },
                        style = type.subViewTitle.copy(color = colors.textPrimary),
                    )
                    if (state.isAgendaEnabled) {
                        Spacer(modifier = Modifier.width(spacing.s2))
                        OSIconButton(
                            onClick = onNavigateToDayPlan,
                            contentDescription = "Day Plan",
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DateRange,
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        }
                    }
                }
                if (state.totalCount > 0) {
                    Text(
                        text = "${state.completedCount} of ${state.totalCount} completed",
                        style = type.meta.copy(color = colors.textSecondary),
                    )
                }
            }

            if (state.totalCount > 0) {
                Spacer(modifier = Modifier.height(spacing.s1))
                val progress = state.completedCount.toFloat() / state.totalCount.toFloat()
                OSProgressBar(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // 2. Inline quick add input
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
                placeholder = "Add task to My Day...",
            )
            OSIconButton(
                onClick = {
                    if (quickAddText.isNotBlank()) {
                        viewModel.addTaskToMyDay(quickAddText.trim())
                        quickAddText = ""
                    }
                },
                contentDescription = "Add task",
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = colors.accent,
                )
            }
        }

        // 3. Suggestions Section
        if (state.suggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { viewModel.toggleSuggestionsExpanded() }
                    .padding(horizontal = spacing.s4, vertical = spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        tint = colors.priorityMedium,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Suggestions (${state.suggestions.size})",
                        style = type.sectionHeader.copy(color = colors.textPrimary),
                    )
                }
                Icon(
                    imageVector = if (state.isSuggestionsExpanded) {
                        Icons.Outlined.KeyboardArrowDown
                    } else {
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight
                    },
                    contentDescription = if (state.isSuggestionsExpanded) "Collapse" else "Expand",
                    tint = colors.textTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (state.isSuggestionsExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    state.suggestions.take(5).forEach { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.s4, vertical = spacing.s1),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = suggestion.title,
                                style = type.body.copy(color = colors.textPrimary),
                                modifier = Modifier.weight(1f),
                            )
                            OSIconButton(
                                onClick = { viewModel.addSuggestionToMyDay(suggestion.id) },
                                contentDescription = "Add to My Day",
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = colors.accent,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Main Tasks List. While the first load is in flight show nothing, not the empty state.
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize())
        } else if (state.tasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.s4),
                contentAlignment = Alignment.Center,
            ) {
                OSEmptyState(
                    title = "Focus on today",
                    description = "Tasks you plan for today will appear here. Add from suggestions or type above.",
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(
                    items = state.tasks,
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

    TaskInteractionHost(interactions = interactions, visibleTasks = state.tasks)

    // Midnight Rollover Modal Sheet
    if (state.showRolloverSheet) {
        OSSheet(onDismissRequest = viewModel::dismissRollover) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.s4),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Previous My Day Tasks",
                    style = type.subViewTitle.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(spacing.s2))
                Text(
                    text = "You have ${state.uncompletedYesterdayTasks.size} incomplete tasks " +
                        "from your previous My Day. What would you like to do?",
                    style = type.body.copy(color = colors.textSecondary),
                )
                Spacer(modifier = Modifier.height(spacing.s4))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    OSButton(
                        onClick = { viewModel.handleRollover(keepForToday = true) },
                        variant = OSButtonVariant.Primary,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Keep for Today")
                    }
                    OSButton(
                        onClick = { viewModel.handleRollover(keepForToday = false) },
                        variant = OSButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Backlog")
                    }
                }
                Spacer(modifier = Modifier.height(spacing.s2))
                OSButton(
                    onClick = viewModel::dismissRollover,
                    variant = OSButtonVariant.Ghost,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Dismiss")
                }
            }
        }
    }
}
