package com.os11.app.ui.features.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.os11.app.service.area.AreaItem
import com.os11.app.service.goal.GoalEdit
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.components.OSSegmented
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.OkrDates
import com.os11.domain.logic.okr.PeriodKind

private enum class PeriodChoice(val label: String) {
    THIS_QUARTER("This quarter"),
    NEXT_QUARTER("Next quarter"),
    CUSTOM("Custom"),
}

/** This quarter, next quarter, or two dates the person picks. Dates are `YYYY-MM-DD`. */
@Composable
internal fun PeriodPicker(
    today: String,
    kind: PeriodKind,
    start: String,
    end: String,
    onChange: (PeriodKind, String, String) -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val thisQuarter = remember(today) { OkrDates.quarterOf(today) }
    val nextQuarter = remember(today) { OkrDates.quarterOf(OkrDates.addDays(thisQuarter.end, 1)) }

    val selected = when {
        kind == PeriodKind.QUARTER && start == thisQuarter.start && end == thisQuarter.end -> PeriodChoice.THIS_QUARTER
        kind == PeriodKind.QUARTER && start == nextQuarter.start && end == nextQuarter.end -> PeriodChoice.NEXT_QUARTER
        else -> PeriodChoice.CUSTOM
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        Text("Period", style = type.sectionLabel.copy(color = colors.textSecondary))
        OSSegmented(
            options = PeriodChoice.entries,
            selectedOption = selected,
            onOptionSelected = { choice ->
                when (choice) {
                    PeriodChoice.THIS_QUARTER -> onChange(PeriodKind.QUARTER, thisQuarter.start, thisQuarter.end)
                    PeriodChoice.NEXT_QUARTER -> onChange(PeriodKind.QUARTER, nextQuarter.start, nextQuarter.end)
                    PeriodChoice.CUSTOM -> onChange(PeriodKind.CUSTOM, start, end)
                }
            },
            labelProvider = { it.label },
        )
        when (selected) {
            PeriodChoice.THIS_QUARTER -> QuarterSummary(thisQuarter.label, start, end)
            PeriodChoice.NEXT_QUARTER -> QuarterSummary(nextQuarter.label, start, end)
            PeriodChoice.CUSTOM -> CustomRange(start, end) { s, e -> onChange(PeriodKind.CUSTOM, s, e) }
        }
    }
}

@Composable
private fun QuarterSummary(label: String, start: String, end: String) {
    Text(
        "$label: ${shortDate(start)} to ${shortDate(end)}",
        style = OS11Theme.type.meta.copy(color = OS11Theme.colors.textSecondary),
    )
}

/** Two buttons that each open a date picker. */
@Composable
private fun CustomRange(start: String, end: String, onChange: (start: String, end: String) -> Unit) {
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(OS11Theme.spacing.s2), modifier = Modifier.fillMaxWidth()) {
        OSButton(
            onClick = { pickingStart = true },
            variant = OSButtonVariant.Secondary,
            modifier = Modifier.weight(1f),
        ) { Text("From ${shortDate(start)}") }
        OSButton(
            onClick = { pickingEnd = true },
            variant = OSButtonVariant.Secondary,
            modifier = Modifier.weight(1f),
        ) { Text("To ${shortDate(end)}") }
    }
    if (pickingStart) {
        OSDatePickerSheet(
            onDismissRequest = { pickingStart = false },
            onDateSelected = { date, _ ->
                pickingStart = false
                if (date != null) onChange(date, end)
            },
            initialDate = start,
        )
    }
    if (pickingEnd) {
        OSDatePickerSheet(
            onDismissRequest = { pickingEnd = false },
            onDateSelected = { date, _ ->
                pickingEnd = false
                if (date != null) onChange(start, date)
            },
            initialDate = end,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateGoalSheet(
    today: String,
    error: String?,
    onDismiss: () -> Unit,
    onCreate: (title: String, kind: PeriodKind, start: String, end: String) -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val quarter = remember(today) { OkrDates.quarterOf(today) }
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(PeriodKind.QUARTER) }
    var start by remember { mutableStateOf(quarter.start) }
    var end by remember { mutableStateOf(quarter.end) }

    OSSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text("New goal", style = type.subViewTitle.copy(color = colors.textPrimary))
            Text(
                "Check in weekly. You can change this on the goal.",
                style = type.meta.copy(color = colors.textSecondary),
            )
            OSTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "e.g. Launch OS11 v1",
                modifier = Modifier.fillMaxWidth(),
            )
            PeriodPicker(today, kind, start, end) { k, s, e ->
                kind = k
                start = s
                end = e
            }
            if (error != null) Text(error, style = type.body.copy(color = colors.danger))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2), modifier = Modifier.fillMaxWidth()) {
                OSButton(onClick = onDismiss, variant = OSButtonVariant.Secondary, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                OSButton(onClick = { onCreate(title, kind, start, end) }, modifier = Modifier.weight(1f)) {
                    Text("Create goal")
                }
            }
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditGoalSheet(
    goal: ObjectiveItem,
    areas: List<AreaItem>,
    today: String,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (GoalEdit) -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    var title by remember { mutableStateOf(goal.title) }
    var notes by remember { mutableStateOf(goal.notes.orEmpty()) }
    var areaId by remember { mutableStateOf(goal.areaId) }
    var kind by remember { mutableStateOf(goal.periodKind) }
    var start by remember { mutableStateOf(goal.periodStart) }
    var end by remember { mutableStateOf(goal.periodEnd) }
    var cadence by remember { mutableStateOf(goal.cadence) }

    OSSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text("Edit goal", style = type.subViewTitle.copy(color = colors.textPrimary))
            OSTextField(value = title, onValueChange = { title = it }, modifier = Modifier.fillMaxWidth())
            OSTextField(
                value = notes,
                onValueChange = { notes = it },
                placeholder = "Why this matters",
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
            PeriodPicker(today, kind, start, end) { k, s, e ->
                kind = k
                start = s
                end = e
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                Text("Rhythm", style = type.sectionLabel.copy(color = colors.textSecondary))
                OSSegmented(
                    options = ObjectiveCadence.entries,
                    selectedOption = cadence,
                    onOptionSelected = { cadence = it },
                    labelProvider = { cadenceChoiceText(it) },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                Text("Area", style = type.sectionLabel.copy(color = colors.textSecondary))
                OSChip(label = "No area", selected = areaId == null, onClick = { areaId = null })
                areas.forEach { area ->
                    OSChip(label = area.name, selected = areaId == area.id, onClick = { areaId = area.id })
                }
            }
            if (error != null) Text(error, style = type.body.copy(color = colors.danger))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2), modifier = Modifier.fillMaxWidth()) {
                OSButton(onClick = onDismiss, variant = OSButtonVariant.Secondary, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                OSButton(
                    onClick = { onSave(GoalEdit(title, notes, areaId, kind, start, end, cadence)) },
                    modifier = Modifier.weight(1f),
                ) { Text("Save") }
            }
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

/** Complete, pause, archive or delete a goal. Every one of these can be undone, so none asks first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalActionsSheet(
    goal: ObjectiveItem,
    onDismiss: () -> Unit,
    onStatus: (ObjectiveStatus) -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    OSSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(goal.title, style = type.subViewTitle.copy(color = colors.textPrimary))
            val done = goal.status == ObjectiveStatus.COMPLETED
            val paused = goal.status == ObjectiveStatus.PAUSED
            val archived = goal.status == ObjectiveStatus.ARCHIVED
            ActionRow(if (done) "Reopen goal" else "Mark completed") {
                onStatus(if (done) ObjectiveStatus.ACTIVE else ObjectiveStatus.COMPLETED)
            }
            ActionRow(if (paused) "Resume goal" else "Pause goal") {
                onStatus(if (paused) ObjectiveStatus.ACTIVE else ObjectiveStatus.PAUSED)
            }
            ActionRow(if (archived) "Unarchive goal" else "Archive goal") {
                onStatus(if (archived) ObjectiveStatus.ACTIVE else ObjectiveStatus.ARCHIVED)
            }
            ActionRow("Delete goal", onClick = onDelete)
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

@Composable
private fun ActionRow(label: String, onClick: () -> Unit) {
    OSButton(onClick = onClick, variant = OSButtonVariant.Secondary, modifier = Modifier.fillMaxWidth()) {
        Text(label)
    }
}
