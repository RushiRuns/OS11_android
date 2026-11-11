@file:Suppress("TooManyFunctions")

package com.os11.app.ui.features.goals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import com.os11.app.service.goal.CheckInEntry
import com.os11.app.service.goal.KeyResultEdit
import com.os11.app.service.goal.KeyResultItem
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSSegmented
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.KeyResultStatus

private val DECIMAL = KeyboardOptions(keyboardType = KeyboardType.Decimal)
private const val DEFAULT_TARGET = "100"
private const val DEFAULT_HABIT_DAYS = "3"

private fun kindLabel(kind: KeyResultKind) = when (kind) {
    KeyResultKind.METRIC -> "A number"
    KeyResultKind.WORK -> "Work I complete"
    KeyResultKind.HABIT -> "A habit"
}

/** Add or edit a key result. The reset-history box exists only when editing and is off unless chosen. */
/** What is typed into the key result form, kept apart from the screen so the form can be built and read simply. */
private class KeyResultForm(existing: KeyResultItem?) {
    var title by mutableStateOf(existing?.title.orEmpty())
    var kind by mutableStateOf(existing?.kind ?: KeyResultKind.METRIC)
    var start by mutableStateOf(existing.numberFor(KeyResultKind.METRIC) { it.startValue } ?: "0")
    var target by mutableStateOf(existing.numberFor(KeyResultKind.METRIC) { it.targetValue } ?: DEFAULT_TARGET)
    var unit by mutableStateOf(existing?.unit.orEmpty())
    var days by mutableStateOf(existing.numberFor(KeyResultKind.HABIT) { it.targetValue } ?: DEFAULT_HABIT_DAYS)
    var reset by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    /** Null when a number field does not hold a number. */
    fun toEdit(): KeyResultEdit? = when (kind) {
        KeyResultKind.METRIC -> {
            val s = parseNumber(start)
            val t = parseNumber(target)
            if (s == null || t == null) null else KeyResultEdit(title, kind, unit, s, t)
        }
        KeyResultKind.WORK -> KeyResultEdit(title, kind, null, 0.0, 0.0)
        KeyResultKind.HABIT -> parseNumber(days)?.let { KeyResultEdit(title, kind, null, 0.0, it) }
    }
}

private fun KeyResultItem?.numberFor(kind: KeyResultKind, pick: (KeyResultItem) -> Double): String? =
    this?.takeIf { it.kind == kind }?.let { formatNumber(pick(it)) }

/** Add or edit a key result. The reset-history box exists only when editing and is off unless chosen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyResultSheet(
    existing: KeyResultItem?,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (edit: KeyResultEdit, resetHistory: Boolean) -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val form = remember { KeyResultForm(existing) }

    OSSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text(
                if (existing == null) "New key result" else "Edit key result",
                style = type.subViewTitle.copy(color = colors.textPrimary),
            )
            OSSegmented(
                options = KeyResultKind.entries,
                selectedOption = form.kind,
                onOptionSelected = { form.kind = it },
                labelProvider = ::kindLabel,
            )
            OSTextField(
                value = form.title,
                onValueChange = { form.title = it },
                placeholder = titleHint(form.kind),
                modifier = Modifier.fillMaxWidth(),
            )
            KindFields(form)
            if (existing != null) ResetHistoryRow(form.reset) { form.reset = !form.reset }
            val shown = form.error ?: error
            if (shown != null) Text(shown, style = type.body.copy(color = colors.danger))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2), modifier = Modifier.fillMaxWidth()) {
                OSButton(onClick = onDismiss, variant = OSButtonVariant.Secondary, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                OSButton(
                    onClick = {
                        val edit = form.toEdit()
                        if (edit == null) form.error = "Enter a number." else onSave(edit, form.reset)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(if (existing == null) "Add key result" else "Save changes") }
            }
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

private fun titleHint(kind: KeyResultKind) = when (kind) {
    KeyResultKind.METRIC -> "e.g. Monthly revenue"
    KeyResultKind.WORK -> "e.g. Complete redesign"
    KeyResultKind.HABIT -> "e.g. Exercise 3 times a week"
}

/** The fields that depend on the kind: a number needs start, target and unit; a habit needs days per week. */
@Composable
private fun KindFields(form: KeyResultForm) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    when (form.kind) {
        KeyResultKind.METRIC -> MetricFields(
            start = form.start,
            target = form.target,
            unit = form.unit,
            onStart = { form.start = it },
            onTarget = { form.target = it },
            onUnit = { form.unit = it },
        )
        KeyResultKind.WORK -> Text(
            "Progress comes from the projects and tasks you link.",
            style = type.meta.copy(color = colors.textSecondary),
        )
        KeyResultKind.HABIT -> Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
            Text("Times per week", style = type.sectionLabel.copy(color = colors.textSecondary))
            OSTextField(
                value = form.days,
                onValueChange = { form.days = it },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Days per week to complete this habit", style = type.meta.copy(color = colors.textSecondary))
        }
    }
}

@Composable
private fun ResetHistoryRow(checked: Boolean, onToggle: () -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget)
            .clickable(role = Role.Checkbox, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        OSCheckbox(checked = checked, onCheckedChange = null, contentDescription = "Reset check-in history")
        Column {
            Text("Reset check-in history", style = type.body.copy(color = colors.textPrimary))
            Text(
                "Deletes all check-ins and ticks. This cannot be undone.",
                style = type.meta.copy(color = colors.textSecondary),
            )
        }
    }
}

@Composable
private fun MetricFields(
    start: String,
    target: String,
    unit: String,
    onStart: (String) -> Unit,
    onTarget: (String) -> Unit,
    onUnit: (String) -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
            Text("Start", style = type.sectionLabel.copy(color = colors.textSecondary))
            OSTextField(value = start, onValueChange = onStart, keyboardOptions = DECIMAL)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
            Text("Target", style = type.sectionLabel.copy(color = colors.textSecondary))
            OSTextField(value = target, onValueChange = onTarget, keyboardOptions = DECIMAL)
        }
    }
    OSTextField(
        value = unit,
        onValueChange = onUnit,
        placeholder = "Unit, e.g. %, \$, ms (optional)",
        modifier = Modifier.fillMaxWidth(),
    )
    val s = parseNumber(start)
    val t = parseNumber(target)
    val hint = when {
        s == null || t == null -> null
        s == t -> "Start and target must differ"
        t > s -> "Goes up from ${formatNumber(s)} to ${formatNumber(t)}"
        else -> "Goes down from ${formatNumber(s)} to ${formatNumber(t)}"
    }
    if (hint != null) Text(hint, style = type.meta.copy(color = colors.textSecondary))
}

/** What is typed into the check-in sheet, per key result. */
private class CheckInDraft {
    val values = mutableStateMapOf<String, String>()
    val statuses = mutableStateMapOf<String, KeyResultStatus>()
    val notes = mutableStateMapOf<String, String>()
    val notesOpen = mutableStateMapOf<String, Boolean>()

    /** The chosen health, else the last check-in's, else the key result's own, else on track. */
    fun statusOf(kr: KeyResultItem): KeyResultStatus =
        statuses[kr.id] ?: kr.lastCheckIn?.status ?: kr.status ?: KeyResultStatus.ON_TRACK

    fun entryFor(kr: KeyResultItem) = CheckInEntry(
        keyResultId = kr.id,
        value = if (kr.kind ==
            KeyResultKind.METRIC
        ) {
            values[kr.id]?.let { parseNumber(it) } ?: kr.currentValue
        } else {
            null
        },
        status = statusOf(kr),
        note = notes[kr.id],
    )
}

/** One card per key result, the ones checked in longest ago first. Saving records one check-in for each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CheckInSheet(goal: ObjectiveItem, onDismiss: () -> Unit, onSave: (List<CheckInEntry>) -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val keyResults = remember(goal.id) { goal.keyResults.sortedBy { it.lastCheckIn?.checkedInOn.orEmpty() } }
    val draft = remember { CheckInDraft() }

    OSSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text("Check in", style = type.subViewTitle.copy(color = colors.textPrimary))
            Text(goal.title, style = type.meta.copy(color = colors.textSecondary))
            keyResults.forEach { kr -> CheckInCard(kr, draft) }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2), modifier = Modifier.fillMaxWidth()) {
                OSButton(onClick = onDismiss, variant = OSButtonVariant.Secondary, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                OSButton(onClick = { onSave(keyResults.map(draft::entryFor)) }, modifier = Modifier.weight(1f)) {
                    Text("Save check-in")
                }
            }
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

@Composable
private fun CheckInCard(kr: KeyResultItem, draft: CheckInDraft) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val status = draft.statusOf(kr)
    val unitSuffix = kr.unit?.let { " $it" }.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        Text(kr.title, style = type.body.copy(color = colors.textPrimary))
        kr.lastCheckIn?.let { last ->
            val lastValue = last.value?.let { "${formatNumber(it)}$unitSuffix on " }.orEmpty()
            Text(
                "Last: $lastValue${shortDate(last.checkedInOn)}",
                style = type.meta.copy(color = colors.textSecondary),
            )
        }
        if (kr.kind == KeyResultKind.METRIC) {
            OSTextField(
                value = draft.values[kr.id] ?: formatNumber(kr.currentValue),
                onValueChange = { draft.values[kr.id] = it },
                keyboardOptions = DECIMAL,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = kr.unit?.let { u -> { Text(u, style = type.meta.copy(color = colors.textSecondary)) } },
            )
        }
        OSSegmented(
            options = KeyResultStatus.entries,
            selectedOption = status,
            onOptionSelected = {
                draft.statuses[kr.id] = it
                if (it != KeyResultStatus.ON_TRACK) draft.notesOpen[kr.id] = true
            },
            labelProvider = { statusText(it) },
        )
        CheckInNote(kr, draft, status)
    }
}

/** The note box appears by itself when a key result is at risk or off track, and on request otherwise. */
@Composable
private fun CheckInNote(kr: KeyResultItem, draft: CheckInDraft, status: KeyResultStatus) {
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val worried = status != KeyResultStatus.ON_TRACK
    if (draft.notesOpen[kr.id] == true || worried) {
        OSTextField(
            value = draft.notes[kr.id].orEmpty(),
            onValueChange = { draft.notes[kr.id] = it },
            placeholder = if (worried) "What is putting this at risk or off track?" else "Add note...",
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget)
                .clickable(role = Role.Button) { draft.notesOpen[kr.id] = true },
            contentAlignment = Alignment.CenterStart,
        ) { Text("+ Add note", style = type.meta.copy(color = colors.textLink)) }
    }
}

/** A project or task that can be attached to a key result. [note] says where it is attached now, if anywhere. */
data class LinkOption(val id: String, val title: String, val note: String?)

private enum class LinkTab(val label: String) { PROJECTS("Projects"), TASKS("Tasks") }

private const val MAX_LINK_RESULTS = 50

/** Pick a project or task to count toward [keyResult]. Choosing one links it at once; a second key result loses it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinkWorkSheet(
    keyResult: KeyResultItem,
    projects: List<LinkOption>,
    tasks: List<LinkOption>,
    onDismiss: () -> Unit,
    onLinkProject: (String) -> Unit,
    onLinkTask: (String) -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    var tab by remember { mutableStateOf(LinkTab.PROJECTS) }
    var query by remember { mutableStateOf("") }
    val options = (if (tab == LinkTab.PROJECTS) projects else tasks)
        .filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }
    val shown = options.take(MAX_LINK_RESULTS)

    OSSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text("Link work", style = type.subViewTitle.copy(color = colors.textPrimary))
            Text(keyResult.title, style = type.meta.copy(color = colors.textSecondary))
            OSSegmented(
                options = LinkTab.entries,
                selectedOption = tab,
                onOptionSelected = { tab = it },
                labelProvider = { it.label },
            )
            OSTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search projects and tasks",
                modifier = Modifier.fillMaxWidth(),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.s20)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (shown.isEmpty()) {
                    Text(
                        if (tab == LinkTab.PROJECTS) "No projects found" else "No tasks found",
                        style = type.body.copy(color = colors.textSecondary),
                        modifier = Modifier.padding(vertical = spacing.s4),
                    )
                }
                shown.forEach { option ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget)
                            .clickable(role = Role.Button) {
                                if (tab == LinkTab.PROJECTS) onLinkProject(option.id) else onLinkTask(option.id)
                            }
                            .padding(vertical = spacing.s2),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(option.title, style = type.body.copy(color = colors.textPrimary))
                        option.note?.let { Text(it, style = type.meta.copy(color = colors.textSecondary)) }
                    }
                }
                if (options.size > MAX_LINK_RESULTS) {
                    Text("Type to narrow", style = type.meta.copy(color = colors.textSecondary))
                }
            }
            Spacer(Modifier.height(spacing.s2))
        }
    }
}
