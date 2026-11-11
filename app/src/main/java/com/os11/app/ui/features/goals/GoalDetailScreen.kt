@file:Suppress("TooManyFunctions")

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.goal.KeyResultItem
import com.os11.app.service.goal.LinkedWorkItem
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSProgressRing
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.ObjectiveStatus

@Composable
fun GoalDetailScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GoalDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val goal = state.goal

    Column(modifier = modifier.fillMaxSize().background(colors.surfaceBase)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s2, vertical = spacing.s1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OSIconButton(onClick = onNavigateBack, contentDescription = "Back to goals") {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = colors.textPrimary)
            }
            Text(
                text = goal?.title ?: "Goal",
                style = type.subViewTitle.copy(color = colors.textPrimary),
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (goal != null) {
                OSIconButton(onClick = { viewModel.show(GoalDialog.EditGoal) }, contentDescription = "Edit goal") {
                    Icon(Icons.Default.Edit, contentDescription = null, tint = colors.textSecondary)
                }
                OSIconButton(onClick = { viewModel.show(GoalDialog.Actions) }, contentDescription = "Goal options") {
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = colors.textSecondary)
                }
            }
        }

        when {
            state.isLoading -> Unit
            goal == null -> OSEmptyState(
                title = "Goal not found",
                description = "It may have been deleted.",
                modifier = Modifier.padding(spacing.s4),
            )
            else -> GoalContent(goal, state, viewModel)
        }
    }

    if (goal != null) GoalDialogs(goal, state, viewModel, onNavigateBack)
}

@Composable
private fun GoalContent(goal: ObjectiveItem, state: GoalDetailUiState, viewModel: GoalDetailViewModel) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val areaName = state.areas.firstOrNull { it.id == goal.areaId }?.name
    val inactive = goal.status == ObjectiveStatus.ARCHIVED

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    OSProgressRing(progress = goal.progress / PERCENT, size = spacing.s12, strokeWidth = spacing.s1)
                    Column {
                        Text("${goal.progress}%", style = type.statNumber.copy(color = colors.textPrimary))
                        Text(progressLine(goal), style = type.meta.copy(color = healthColor(goal.health)))
                    }
                }
                Text(
                    listOfNotNull(periodText(goal), cadenceText(goal.cadence), areaName).joinToString(" · "),
                    style = type.meta.copy(color = colors.textSecondary),
                )
                stateText(goal)?.let { Text(it, style = type.meta.copy(color = stateColor(goal.state))) }
                if (!goal.notes.isNullOrBlank()) {
                    Text(goal.notes, style = type.body.copy(color = colors.textSecondary))
                }
                if (goal.status == ObjectiveStatus.ACTIVE && goal.keyResults.isNotEmpty()) {
                    OSButton(
                        onClick = { viewModel.show(GoalDialog.CheckIn) },
                        variant = if (goal.due.isDue) OSButtonVariant.Primary else OSButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Check in") }
                }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "KEY RESULTS",
                    style = type.sectionLabel.copy(color = colors.textSecondary),
                    modifier = Modifier.weight(1f),
                )
                if (!inactive) {
                    OSButton(
                        onClick = { viewModel.show(GoalDialog.KeyResult(null)) },
                        variant = OSButtonVariant.Secondary,
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                    ) { Text("Add") }
                }
            }
        }
        if (goal.keyResults.isEmpty()) {
            item {
                Text(
                    "No key results yet. Add one to measure progress toward this goal.",
                    style = type.body.copy(color = colors.textSecondary),
                )
            }
        }
        items(goal.keyResults, key = { it.id }) { kr ->
            KeyResultCard(kr, goal, viewModel)
        }
        item { Spacer(Modifier.height(spacing.s12)) }
    }
}

private const val PERCENT = 100f

private fun progressLine(goal: ObjectiveItem): String {
    if (goal.keyResults.isEmpty()) return "No key results yet"
    val count = goal.keyResults.size
    val noun = if (count == 1) "key result" else "key results"
    val health = statusText(goal.health)
    val due = when {
        goal.due.isOverdue -> " · Check-in overdue"
        goal.due.isDue -> " · Check-in due"
        else -> ""
    }
    return "of $count $noun · $health$due"
}

@Composable
private fun KeyResultCard(kr: KeyResultItem, goal: ObjectiveItem, viewModel: GoalDetailViewModel) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val radius = OS11Theme.radius
    var expanded by remember { mutableStateOf(false) }
    val editable = goal.status != ObjectiveStatus.ARCHIVED

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised, RoundedCornerShape(radius.md))
            .border(spacing.px, colors.borderSubtle, RoundedCornerShape(radius.md))
            .padding(spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget)
                .clickable(role = Role.Button) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (kr.kind == KeyResultKind.HABIT) {
                val tickedToday = kr.habit?.recentDays?.lastOrNull() == true
                OSCheckbox(
                    checked = tickedToday,
                    onCheckedChange = { viewModel.toggleHabitToday(kr.id) },
                    enabled = editable,
                    contentDescription = if (tickedToday) "Un-tick today" else "Tick today",
                )
            } else {
                OSProgressRing(progress = kr.progress / PERCENT, size = spacing.s6, strokeWidth = spacing.s0_5)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(kr.title, style = type.body.copy(color = colors.textPrimary))
                Text(subtitle(kr), style = type.meta.copy(color = colors.textSecondary))
            }
            Text("${kr.progress}%", style = type.body.copy(color = healthColor(kr.status)))
        }
        if (expanded) KeyResultDetails(kr, goal, editable, viewModel)
    }
}

private fun subtitle(kr: KeyResultItem): String {
    val main = when (kr.kind) {
        KeyResultKind.METRIC ->
            "${formatNumber(kr.currentValue)} of ${formatNumber(kr.targetValue)}${kr.unit?.let { " $it" }.orEmpty()}"
        KeyResultKind.WORK -> "${kr.workDone} of ${kr.workTotal} done"
        KeyResultKind.HABIT -> {
            val streak = kr.habit?.weekStreak ?: 0
            "${kr.habit?.weekCount ?: 0} of ${formatNumber(kr.targetValue)} this week" +
                if (streak > 0) " · $streak week streak" else ""
        }
    }
    return "$main · ${statusText(kr.status)}"
}

@Composable
private fun KeyResultDetails(
    kr: KeyResultItem,
    goal: ObjectiveItem,
    editable: Boolean,
    viewModel: GoalDetailViewModel,
) {
    val spacing = OS11Theme.spacing
    if (kr.kind == KeyResultKind.METRIC && editable && goal.status == ObjectiveStatus.ACTIVE) {
        QuickUpdate(kr, viewModel)
    }
    LinkedWork(kr, editable, viewModel)
    History(kr)
    if (editable) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2), modifier = Modifier.fillMaxWidth()) {
            OSButton(
                onClick = { viewModel.show(GoalDialog.KeyResult(kr.id)) },
                variant = OSButtonVariant.Secondary,
                modifier = Modifier.weight(1f),
            ) { Text("Edit") }
            OSButton(
                onClick = { viewModel.deleteKeyResult(kr.id) },
                variant = OSButtonVariant.Secondary,
                modifier = Modifier.weight(1f),
            ) { Text("Delete") }
        }
    }
}

/** A metric key result can be moved on from here without opening the check-in sheet. */
@Composable
private fun QuickUpdate(kr: KeyResultItem, viewModel: GoalDetailViewModel) {
    var number by remember(kr.currentValue) { mutableStateOf(formatNumber(kr.currentValue)) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(OS11Theme.spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OSTextField(
            value = number,
            onValueChange = { number = it },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
            placeholder = "Update number",
        )
        OSButton(onClick = { parseNumber(number)?.let { viewModel.quickUpdate(kr, it) } }) { Text("Update") }
    }
}

@Composable
private fun LinkedWork(kr: KeyResultItem, editable: Boolean, viewModel: GoalDetailViewModel) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    Text(
        if (kr.kind == KeyResultKind.WORK) "WORK" else "SUPPORTING WORK",
        style = type.sectionLabel.copy(color = colors.textSecondary),
    )
    if (kr.linkedTasks.isEmpty() && kr.linkedProjects.isEmpty()) {
        Text("No linked tasks or projects yet.", style = type.meta.copy(color = colors.textSecondary))
    }
    kr.linkedProjects.forEach { WorkRow("Project: ${it.title}", it, editable) { viewModel.unlinkProject(it.id) } }
    kr.linkedTasks.forEach { WorkRow(it.title, it, editable) { viewModel.unlinkTask(it.id) } }
    if (editable) {
        OSButton(
            onClick = { viewModel.show(GoalDialog.LinkWork(kr.id)) },
            variant = OSButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Link work") }
    }
}

/** The last three check-ins, newest first. */
@Composable
private fun History(kr: KeyResultItem) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    Text("HISTORY", style = type.sectionLabel.copy(color = colors.textSecondary))
    if (kr.recentCheckIns.isEmpty()) {
        Text("No check-ins yet.", style = type.meta.copy(color = colors.textSecondary))
    }
    val unitSuffix = kr.unit?.let { " $it" }.orEmpty()
    kr.recentCheckIns.forEach { c ->
        val value = c.value?.let { " · ${formatNumber(it)}$unitSuffix" }.orEmpty()
        val note = c.note?.let { " · $it" }.orEmpty()
        Text(
            "${shortDate(c.checkedInOn)}$value · ${statusText(c.status)}$note",
            style = type.meta.copy(color = colors.textSecondary),
        )
    }
}

@Composable
private fun WorkRow(label: String, item: LinkedWorkItem, editable: Boolean, onUnlink: () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Box(
            modifier = Modifier.size(
                spacing.s2,
            ).clip(CircleShape).background(if (item.isCompleted) colors.success else colors.borderStrong),
        )
        Text(
            label,
            style = type.body.copy(color = if (item.isCompleted) colors.textSecondary else colors.textPrimary),
            modifier = Modifier.weight(1f),
        )
        if (editable) {
            OSIconButton(onClick = onUnlink, contentDescription = "Unlink") {
                Icon(Icons.Default.Close, contentDescription = null, tint = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun GoalDialogs(
    goal: ObjectiveItem,
    state: GoalDetailUiState,
    viewModel: GoalDetailViewModel,
    onDeleted: () -> Unit,
) {
    when (val dialog = state.dialog) {
        GoalDialog.None -> Unit
        GoalDialog.EditGoal -> EditGoalSheet(
            goal,
            state.areas,
            state.today,
            state.error,
            viewModel::close,
            viewModel::saveGoal,
        )
        GoalDialog.Actions -> GoalActionsSheet(
            goal = goal,
            onDismiss = viewModel::close,
            onStatus = { viewModel.setStatus(goal, it) },
            onDelete = { viewModel.deleteGoal(onDeleted) },
        )
        GoalDialog.CheckIn -> CheckInSheet(goal, viewModel::close, viewModel::recordCheckIns)
        is GoalDialog.KeyResult -> KeyResultSheet(
            existing = goal.keyResults.firstOrNull { it.id == dialog.keyResultId },
            error = state.error,
            onDismiss = viewModel::close,
            onSave = { edit, reset -> viewModel.saveKeyResult(dialog.keyResultId, edit, reset) },
        )
        is GoalDialog.LinkWork -> goal.keyResults.firstOrNull { it.id == dialog.keyResultId }?.let { kr ->
            LinkWorkSheet(
                keyResult = kr,
                projects = state.projectOptions,
                tasks = state.taskOptions,
                onDismiss = viewModel::close,
                onLinkProject = { viewModel.linkProject(kr.id, it) },
                onLinkTask = { viewModel.linkTask(kr.id, it) },
            )
        }
    }
}
