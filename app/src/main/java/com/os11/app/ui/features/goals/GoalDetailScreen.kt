@file:Suppress("TooManyFunctions")

package com.os11.app.ui.features.goals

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.goal.KeyResultItem
import com.os11.app.service.goal.LinkedWorkItem
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSActionButton
import com.os11.app.ui.components.OSBackBar
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSMoreButton
import com.os11.app.ui.components.OSProgressRing
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.features.browse.HeadingAction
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

    Column(modifier = modifier.fillMaxSize().background(colors.surfaceGroup)) {
        OSBackBar(
            onBack = onNavigateBack,
            more = {
                if (goal != null) {
                    Row {
                        OSActionButton(OSIcons.Edit, "Edit goal") { viewModel.show(GoalDialog.EditGoal) }
                        OSMoreButton("Goal options") { viewModel.show(GoalDialog.Actions) }
                    }
                }
            },
        )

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
    val palette = colors.areaColors
    val areaIndex = state.areas.indexOfFirst { it.id == goal.areaId }
    val ringColor = if (areaIndex >= 0) palette[areaIndex % palette.size] else colors.accent

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        item {
            GoalHeader(
                goal = goal,
                areaName = areaName,
                ringColor = ringColor,
                onCheckIn = { viewModel.show(GoalDialog.CheckIn) },
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Key results",
                    style = type.label.copy(color = colors.textSecondary, fontWeight = FontWeight.Medium),
                    modifier = Modifier.weight(1f),
                )
                if (!inactive) {
                    HeadingAction(
                        label = "+ Add",
                        onClick = { viewModel.show(GoalDialog.KeyResult(null)) },
                        description = "Add key result",
                    )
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
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceCard)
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
                OSProgressRing(
                    progress = kr.progress / PERCENT,
                    size = 28.dp,
                    strokeWidth = 3.5.dp,
                    trackColor = colors.progressTrack,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(kr.title, style = type.bodyLarge.copy(color = colors.textPrimary, fontWeight = FontWeight.Medium))
                Text(subtitle(kr), style = type.label.copy(color = colors.textSecondary))
            }
            Text(
                "${kr.progress}%",
                style = type.bodyLarge.copy(color = healthColor(kr.status), fontWeight = FontWeight.SemiBold),
            )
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
            KeyResultTextAction("Edit", OS11Theme.colors.accentText, "Edit key result") {
                viewModel.show(GoalDialog.KeyResult(kr.id))
            }
            KeyResultTextAction("Delete", OS11Theme.colors.textOverdue, "Delete key result") {
                viewModel.deleteKeyResult(kr.id)
            }
        }
    }
}

/** "Edit" and "Delete" under an opened key result: plain coloured words, as on the Goal details board. */
@Composable
private fun KeyResultTextAction(
    label: String,
    color: androidx.compose.ui.graphics.Color,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = OS11Theme.type.panelTitle.copy(color = color, fontWeight = FontWeight.Medium))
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
        if (kr.kind == KeyResultKind.WORK) "Work" else "Supporting work",
        style = type.label.copy(color = colors.textSecondary, fontWeight = FontWeight.Medium),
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
    Text("History", style = type.label.copy(color = colors.textSecondary, fontWeight = FontWeight.Medium))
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
