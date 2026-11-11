package com.os11.app.ui.features.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSProgressRing
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.ObjectiveStatus

private const val PERCENT = 100f

@Composable
fun GoalsScreen(
    onOpenGoal: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GoalsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    var showCompleted by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }

    val open = state.goals.filter { it.status == ObjectiveStatus.ACTIVE || it.status == ObjectiveStatus.PAUSED }
    val completed = state.goals.filter { it.status == ObjectiveStatus.COMPLETED }
    val archived = state.goals.filter { it.status == ObjectiveStatus.ARCHIVED }

    Column(modifier = modifier.fillMaxSize().background(colors.surfaceBase)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s4, vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Goals", style = type.subViewTitle.copy(color = colors.textPrimary))
            OSIconButton(onClick = viewModel::openCreate, contentDescription = "New goal") {
                Icon(Icons.Default.Add, contentDescription = null, tint = colors.accent)
            }
        }

        if (!state.isGoalsEnabled) {
            Text(
                "The Goals module is turned off. Turn it on in Settings to use goals.",
                style = type.body.copy(color = colors.textSecondary),
                modifier = Modifier.padding(horizontal = spacing.s4, vertical = spacing.s2),
            )
        }

        if (!state.isLoading && state.goals.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(spacing.s4),
                contentAlignment = Alignment.Center,
            ) {
                OSEmptyState(
                    title = "No goals yet",
                    description = "Set one for this quarter, then add two or three key results.",
                    action = { OSButton(onClick = viewModel::openCreate) { Text("New goal") } },
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = spacing.s4),
                verticalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                items(open, key = { it.id }) { goal -> GoalRow(goal, state, viewModel, onOpenGoal) }
                collapsible("Completed", completed, showCompleted, {
                    showCompleted = !showCompleted
                }, state, viewModel, onOpenGoal)
                collapsible("Archived", archived, showArchived, {
                    showArchived = !showArchived
                }, state, viewModel, onOpenGoal)
                item { Spacer(Modifier.height(spacing.s12)) }
            }
        }
    }

    GoalsDialogs(state, viewModel, onOpenGoal)
}

private fun androidx.compose.foundation.lazy.LazyListScope.collapsible(
    title: String,
    goals: List<ObjectiveItem>,
    expanded: Boolean,
    onToggle: () -> Unit,
    state: GoalsUiState,
    viewModel: GoalsViewModel,
    onOpenGoal: (String) -> Unit,
) {
    if (goals.isEmpty()) return
    item(key = "header-$title") {
        val colors = OS11Theme.colors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget)
                .clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${if (expanded) "Hide" else "Show"} $title (${goals.size})",
                style = OS11Theme.type.sectionLabel.copy(color = colors.textSecondary),
            )
        }
    }
    if (expanded) items(goals, key = { it.id }) { goal -> GoalRow(goal, state, viewModel, onOpenGoal) }
}

@Composable
private fun GoalRow(goal: ObjectiveItem, state: GoalsUiState, viewModel: GoalsViewModel, onOpenGoal: (String) -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val radius = OS11Theme.radius
    val finished = goal.status == ObjectiveStatus.COMPLETED
    val canCheckIn = goal.status == ObjectiveStatus.ACTIVE && goal.keyResults.isNotEmpty()
    val count = goal.keyResults.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised, RoundedCornerShape(radius.md))
            .border(spacing.px, colors.borderSubtle, RoundedCornerShape(radius.md))
            .clickable(role = Role.Button) { onOpenGoal(goal.id) }
            .padding(spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s3)) {
            OSProgressRing(progress = goal.progress / PERCENT, size = spacing.s8, strokeWidth = spacing.s0_5)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    goal.title,
                    style = type.body.copy(color = if (finished) colors.textSecondary else colors.textPrimary),
                )
                Text(
                    "${periodText(
                        goal,
                    )} · ${cadenceText(goal.cadence)} · $count ${if (count == 1) "key result" else "key results"}",
                    style = type.meta.copy(color = colors.textSecondary),
                )
                stateText(goal)?.let { Text(it, style = type.meta.copy(color = stateColor(goal.state))) }
            }
            Text("${goal.progress}%", style = type.body.copy(color = colors.textPrimary))
            OSIconButton(onClick = { viewModel.openMenu(goal.id) }, contentDescription = "Goal options") {
                Icon(Icons.Default.MoreVert, contentDescription = null, tint = colors.textSecondary)
            }
        }
        if (canCheckIn) {
            OSButton(
                onClick = { viewModel.openCheckIn(goal.id) },
                variant = if (goal.due.isDue) OSButtonVariant.Primary else OSButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Check in") }
        }
    }
}

@Composable
private fun GoalsDialogs(state: GoalsUiState, viewModel: GoalsViewModel, onOpenGoal: (String) -> Unit) {
    if (state.isCreateOpen) {
        CreateGoalSheet(
            today = state.today,
            error = state.error,
            onDismiss = {
                viewModel.clearError()
                viewModel.closeCreate()
            },
            onCreate = { title, kind, start, end -> viewModel.createGoal(title, kind, start, end, onOpenGoal) },
        )
    }
    state.goals.firstOrNull { it.id == state.checkInGoalId }?.let { goal ->
        CheckInSheet(goal, onDismiss = viewModel::closeCheckIn, onSave = viewModel::recordCheckIns)
    }
    state.goals.firstOrNull { it.id == state.menuGoalId }?.let { goal ->
        GoalActionsSheet(
            goal = goal,
            onDismiss = viewModel::closeMenu,
            onStatus = { viewModel.setStatus(goal, it) },
            onDelete = { viewModel.delete(goal) },
        )
    }
}
