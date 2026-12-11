package com.os11.app.ui.features.task

import android.Manifest
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.app.NotificationManagerCompat
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.theme.OS11Theme
import java.time.LocalTime
import java.util.Locale

private const val DEFAULT_HOUR = 9

/** The simple presets, in the order they are listed. */
private val PRESETS = listOf(
    RecurrenceUnit.Day,
    RecurrenceUnit.Week,
    RecurrenceUnit.Month,
    RecurrenceUnit.Year,
)

/**
 * Bottom sheet for choosing how a task repeats. [onSelect] gets the new rule, or null for "Does not repeat".
 * With [onSelectWithTime] the sheet also asks for a time of day, and calls it instead when the time was changed.
 * The caller closes the sheet from [onSelect], [onSelectWithTime] or [onDismissRequest].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurrencePickerSheet(
    currentRule: String?,
    onSelect: (String?) -> Unit,
    onDismissRequest: () -> Unit,
    currentTime: String? = null,
    onSelectWithTime: ((rule: String, time: String?) -> Unit)? = null,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors

    val current = RecurrenceRules.parse(currentRule)
    var customUnit by remember { mutableStateOf(current?.unit ?: RecurrenceUnit.Day) }
    var customInterval by remember { mutableIntStateOf(current?.interval?.takeIf { it > 1 } ?: 2) }
    var time by remember { mutableStateOf(currentTime) }
    var showTimeDialog by remember { mutableStateOf(false) }

    val choose = { rule: String? ->
        if (rule != null && time != currentTime && onSelectWithTime != null) {
            onSelectWithTime(rule, time)
        } else {
            onSelect(rule)
        }
    }
    // A task that already repeats takes the new time straight away; otherwise it waits for "how often"
    val changeTime = { newTime: String? ->
        time = newTime
        if (currentRule != null) onSelectWithTime?.invoke(currentRule, newTime)
    }
    val setTime = rememberAskForNotificationsThen(changeTime)

    OSSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
        ) {
            Text(
                text = "Repeat",
                style = type.panelTitle.copy(color = colors.textPrimary),
                modifier = Modifier.padding(bottom = spacing.s2),
            )

            if (onSelectWithTime != null) {
                RepeatTimeRow(
                    time = time,
                    repeats = currentRule != null,
                    onClick = { showTimeDialog = true },
                    onClear = { changeTime(null) },
                )
                Spacer(modifier = Modifier.height(spacing.s2))
            }

            RecurrenceOptionRow(
                label = "Does not repeat",
                selected = currentRule == null,
                onClick = { choose(null) },
            )
            PRESETS.forEach { unit ->
                RecurrenceOptionRow(
                    label = RecurrenceRules.label(RecurrenceRules.build(unit, 1)),
                    selected = current == RecurrenceChoice(unit, 1),
                    onClick = { choose(RecurrenceRules.build(unit, 1)) },
                )
            }

            Spacer(modifier = Modifier.height(spacing.s3))
            Text(
                text = "Custom",
                style = type.sectionHeader.copy(color = colors.textSecondary),
            )
            Spacer(modifier = Modifier.height(spacing.s2))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(text = "Every", style = type.body.copy(color = colors.textPrimary))
                OSIconButton(
                    onClick = { customInterval = (customInterval - 1).coerceAtLeast(1) },
                    contentDescription = "Fewer",
                ) {
                    Text(text = "−", style = type.body.copy(color = colors.textPrimary))
                }
                Text(
                    text = customInterval.toString(),
                    style = type.body.copy(color = colors.textPrimary),
                    modifier = Modifier.semantics { contentDescription = "Interval $customInterval" },
                )
                OSIconButton(
                    onClick = { customInterval = (customInterval + 1).coerceAtMost(RecurrenceRules.MAX_INTERVAL) },
                    contentDescription = "More",
                ) {
                    Text(text = "+", style = type.body.copy(color = colors.textPrimary))
                }
            }
            Spacer(modifier = Modifier.height(spacing.s2))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                RecurrenceUnit.entries.forEach { unit ->
                    OSChip(
                        label = if (customInterval == 1) unit.singular else unit.plural,
                        selected = customUnit == unit,
                        onClick = { customUnit = unit },
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.s3))
            OSButton(
                onClick = { choose(RecurrenceRules.build(customUnit, customInterval)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Repeat ${RecurrenceRules.label(RecurrenceRules.build(customUnit, customInterval)).lowercase()}")
            }
            Spacer(modifier = Modifier.height(spacing.s4))
        }
    }

    if (showTimeDialog) {
        RepeatTimeDialog(
            initialTime = time,
            onConfirm = {
                showTimeDialog = false
                setTime(it)
            },
            onDismiss = { showTimeDialog = false },
        )
    }
}

/**
 * Android 13+ shows no notification until the person allows it, so a time that is set while notifications are off
 * asks for that first. [save] gets the time whatever the answer is.
 */
@Composable
private fun rememberAskForNotificationsThen(save: (String) -> Unit): (String) -> Unit {
    val context = LocalContext.current
    var waitingTime by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        waitingTime?.let(save)
        waitingTime = null
    }
    return { time ->
        val off = !NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (off && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            waitingTime = time
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            save(time)
        }
    }
}

@Composable
private fun RepeatTimeRow(time: String?, repeats: Boolean, onClick: () -> Unit, onClear: () -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val hint = when {
        time == null -> "Add a time to hide the task until then and get a reminder."
        repeats -> "The task stays hidden until then, and you get a reminder."
        else -> "Now choose how often it repeats."
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OS11Theme.radius.lg))
            .background(colors.surfaceCard)
            .padding(horizontal = spacing.s3, vertical = spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.s12)
                .clickable(role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = "Time",
                style = type.body.copy(color = colors.textPrimary),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = TaskDetailFormat.timeLabel(time) ?: "Add time",
                style = type.body.copy(color = colors.accentText),
            )
            if (time != null) ClearButton(description = "Clear repeat time", onClick = onClear)
        }
        Text(text = hint, style = type.meta.copy(color = colors.textSecondary))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RepeatTimeDialog(initialTime: String?, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val start = initialTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(DEFAULT_HOUR, 0)
    val state = rememberTimePickerState(
        initialHour = start.hour,
        initialMinute = start.minute,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OS11Theme.radius.sheet))
                .background(colors.surfaceRaised)
                .verticalScroll(rememberScrollState())
                .padding(spacing.s5),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Repeat time",
                style = type.panelTitle.copy(color = colors.textPrimary),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(spacing.s3))
            TimePicker(state = state, layoutType = TimePickerLayoutType.Vertical)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                OSButton(
                    onClick = onDismiss,
                    variant = OSButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel") }
                OSButton(
                    onClick = { onConfirm(String.format(Locale.US, "%02d:%02d", state.hour, state.minute)) },
                    modifier = Modifier.weight(1f),
                ) { Text("Set time") }
            }
        }
    }
}

@Composable
private fun RecurrenceOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.s12)
            .clickable(role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = type.body.copy(color = if (selected) colors.accent else colors.textPrimary),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = colors.accent,
            )
        }
    }
}

@Preview(name = "Repeat picker", showBackground = true)
@Composable
private fun RecurrencePickerSheetPreview() {
    OS11Theme {
        RecurrencePickerSheet(currentRule = "FREQ=WEEKLY;INTERVAL=2", onSelect = {}, onDismissRequest = {})
    }
}
