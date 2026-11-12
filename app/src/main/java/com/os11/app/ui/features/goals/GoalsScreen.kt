package com.os11.app.ui.features.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSListHeader
import com.os11.app.ui.features.browse.HeadingAction
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.ObjectiveStatus

private val ListBottomSpace = 96.dp

/**
 * Goals, as drawn on the "Goals with OS11 character" board (ADR-A16, D5): the My Day header with "+ New goal" at the
 * end of the quiet line, then one card per goal, then "Show n completed" and "Show n archived".
 */
@Composable
fun GoalsScreen(
    onOpenGoal: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GoalsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    var showCompleted by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }

    val open = state.goals.filter { it.status == ObjectiveStatus.ACTIVE || it.status == ObjectiveStatus.PAUSED }
    val completed = state.goals.filter { it.status == ObjectiveStatus.COMPLETED }
    val archived = state.goals.filter { it.status == ObjectiveStatus.ARCHIVED }
    val areaOf = goalAreas(state)

    Column(modifier = modifier.fillMaxSize().background(colors.surfaceGroup)) {
        OSListHeader(
            title = "Goals",
            subtitle = goalsSubtitle(
                today = state.today,
                goals = state.goals,
                emphasis = SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.SemiBold),
            ),
            trailing = {
                HeadingAction(label = "+ New goal", onClick = viewModel::openCreate, description = "New goal")
            },
        )

        if (!state.isGoalsEnabled) {
            Text(
                "The Goals module is turned off. Turn it on in Settings to use goals.",
                style = OS11Theme.type.body.copy(color = colors.textSecondary),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (!state.isLoading && state.goals.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                OSEmptyState(
                    title = "No goals yet",
                    description = "Set one for this quarter, then add two or three key results.",
                    action = { OSButton(onClick = viewModel::openCreate) { Text("New goal") } },
                )
            }
        } else {
            val actionsFor = { goal: ObjectiveItem ->
                GoalCardActions(
                    onOpen = { onOpenGoal(goal.id) },
                    onCheckIn = { viewModel.openCheckIn(goal.id) },
                    onMenu = { viewModel.openMenu(goal.id) },
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = ListBottomSpace),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(open, key = { it.id }) { goal -> GoalCard(goal, areaOf(goal), actionsFor(goal)) }
                collapsible("completed", completed, showCompleted, {
                    showCompleted = !showCompleted
                }, areaOf, actionsFor)
                collapsible("archived", archived, showArchived, { showArchived = !showArchived }, areaOf, actionsFor)
            }
        }
    }

    GoalsDialogs(state, viewModel, onOpenGoal)
}

/** Each goal's area, by name and by its place in the area list (which picks its colour). */
private fun goalAreas(state: GoalsUiState): (ObjectiveItem) -> GoalArea? {
    val byId = state.areas.withIndex().associate { (index, area) -> area.id to GoalArea(area.name, index) }
    return { goal -> goal.areaId?.let(byId::get) }
}

private fun LazyListScope.collapsible(
    word: String,
    goals: List<ObjectiveItem>,
    expanded: Boolean,
    onToggle: () -> Unit,
    areaOf: (ObjectiveItem) -> GoalArea?,
    actionsFor: (ObjectiveItem) -> GoalCardActions,
) {
    if (goals.isEmpty()) return
    item(key = "header-$word") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = OS11Theme.layout.minTouchTarget)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                "${if (expanded) "Hide" else "Show"} ${goals.size} $word",
                style = OS11Theme.type.rowMeta.copy(color = OS11Theme.colors.textSecondary),
            )
        }
    }
    if (expanded) items(goals, key = { it.id }) { goal -> GoalCard(goal, areaOf(goal), actionsFor(goal)) }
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
