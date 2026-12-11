package com.os11.app.ui.features.task

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.os11.app.service.goal.KeyResultOption
import com.os11.app.service.tag.TagItem
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.OSTagDot
import com.os11.app.ui.components.OSTagDotVariant
import com.os11.app.ui.components.OSTagShape
import com.os11.app.ui.components.osPriorityMark
import com.os11.app.ui.components.osPriorityMarkColor
import com.os11.app.ui.theme.OS11Theme
import java.time.LocalDate

private val FieldLabelWidth = 84.dp
private const val STACK_FONT_SCALE = 1.5f
private val ClearTarget = 24.dp

// The field list of the task sheet (ADR-A16, D5): one labelled row per field, each with the control it always had.

/** One labelled row of the field list: label on the left, value on the right, a hairline under it. */
@Composable
internal fun FieldRow(
    label: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val line = colors.hairline
    val lineWidth = OS11Theme.spacing.px

    val rowModifier = modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .drawBehind {
            val y = size.height - lineWidth.toPx() / 2f
            drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = lineWidth.toPx())
        }
        .padding(horizontal = SheetGutter, vertical = 13.dp)
    val labelStyle = type.label.copy(color = colors.textSecondary)

    if (LocalDensity.current.fontScale >= STACK_FONT_SCALE) {
        // At a very large system text size the label would break mid-word in its narrow column, so it sits above.
        Column(modifier = rowModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = label, style = labelStyle)
            Box(modifier = Modifier.fillMaxWidth()) { content() }
        }
    } else {
        Row(modifier = rowModifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = label, style = labelStyle, modifier = Modifier.width(FieldLabelWidth).padding(top = 3.dp))
            Box(modifier = Modifier.weight(1f)) { content() }
        }
    }
}

@Composable
internal fun ClearButton(description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(ClearTarget)
            .clip(RoundedCornerShape(ClearTarget / 2))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = null,
            tint = OS11Theme.colors.textTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun FieldValue(text: String, set: Boolean, clearDescription: String?, onClear: () -> Unit = {}) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text,
            style = if (set) {
                type.bodyLarge.copy(color = colors.textPrimary)
            } else {
                type.bodyLarge.copy(color = colors.accentText, fontWeight = FontWeight.Medium)
            },
            modifier = Modifier.weight(1f),
        )
        if (set && clearDescription != null) ClearButton(description = clearDescription, onClick = onClear)
    }
}

@Composable
internal fun WhenField(
    dueDate: String?,
    dueTime: String?,
    today: LocalDate,
    onSetDateClick: () -> Unit,
    onClearDueDate: () -> Unit,
) {
    val label = TaskDetailFormat.whenLabel(dueDate, dueTime, today)
    FieldRow(label = "When", onClick = onSetDateClick) {
        FieldValue(
            text = label ?: "Add date",
            set = label != null,
            clearDescription = "Clear due date",
            onClear = onClearDueDate,
        )
    }
}

@Composable
internal fun RepeatField(
    recurrenceRule: String?,
    hasDueDate: Boolean,
    onRecurrenceRuleChange: ((String?) -> Unit)?,
    dueTime: String? = null,
    onRepeatWithTimeChange: ((rule: String, time: String?) -> Unit)? = null,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    var showPicker by remember { mutableStateOf(false) }
    // A repeat rule needs a due date to count from, so with no date there is nothing to pick yet.
    val canEdit = onRecurrenceRuleChange != null && (hasDueDate || recurrenceRule != null)
    val label = if (onRecurrenceRuleChange != null && !hasDueDate && recurrenceRule == null) {
        "Set a date first"
    } else {
        val time = TaskDetailFormat.timeLabel(dueTime).takeIf { recurrenceRule != null }
        RecurrenceRules.label(recurrenceRule) + if (time != null) " at $time" else ""
    }

    FieldRow(label = "Repeat", onClick = if (canEdit) ({ showPicker = true }) else null) {
        if (recurrenceRule != null && onRecurrenceRuleChange != null) {
            FieldValue(
                text = label,
                set = true,
                clearDescription = "Clear repeat rule",
                onClear = { onRecurrenceRuleChange.invoke(null) },
            )
        } else {
            Text(text = label, style = type.bodyLarge.copy(color = colors.textSecondary))
        }
    }

    if (showPicker && onRecurrenceRuleChange != null) {
        RecurrencePickerSheet(
            currentRule = recurrenceRule,
            onSelect = { rule ->
                showPicker = false
                onRecurrenceRuleChange(rule)
            },
            onDismissRequest = { showPicker = false },
            currentTime = dueTime,
            onSelectWithTime = onRepeatWithTimeChange?.let { change ->
                { rule, time ->
                    showPicker = false
                    change(rule, time)
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PriorityField(
    priority: OSPriority,
    choicesShown: Boolean,
    onToggleChoices: () -> Unit,
    onPriorityChange: (OSPriority) -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val mark = osPriorityMark(priority)
    val markColor = osPriorityMarkColor(priority)

    FieldRow(label = "Priority", onClick = onToggleChoices) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val value = buildAnnotatedString {
                if (mark != null) {
                    withStyle(SpanStyle(color = markColor, fontWeight = FontWeight.SemiBold)) { append("$mark ") }
                }
                append(priority.label)
            }
            Text(
                text = value,
                style = type.bodyLarge.copy(
                    color = if (priority == OSPriority.None) colors.textSecondary else colors.textPrimary,
                ),
            )
            if (choicesShown) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OSPriority.entries.forEach { choice ->
                        val choiceMark = osPriorityMark(choice)
                        OSChip(
                            label = if (choiceMark != null) "$choiceMark ${choice.label}" else choice.label,
                            selected = choice == priority,
                            onClick = { onPriorityChange(choice) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagsField(tags: List<TagItem>, onAddTagClick: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    FieldRow(label = "Tags") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tags.forEach { tag ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OSTagDot(
                        color = colors.tags.fromNameOrHex(tag.color),
                        shape = OSTagShape.fromTag(tag.name),
                        variant = OSTagDotVariant.PillDot,
                        contentDescriptionText = "Tag ${tag.name}",
                    )
                    Text(text = tag.name, style = type.bodyLarge.copy(color = colors.textPrimary))
                }
            }
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onAddTagClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+ Tag",
                    style = type.bodyLarge.copy(color = colors.accentText, fontWeight = FontWeight.Medium),
                )
            }
        }
    }
}

/** "Ship v1 · Ten customers": the goal, then the key result in the quiet colour. Tapping opens the picker. */
@Composable
internal fun GoalField(
    options: List<KeyResultOption>,
    currentKeyResultId: String?,
    currentLabel: String?,
    onChange: (String?) -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    var showPicker by remember { mutableStateOf(false) }
    val linked = currentKeyResultId != null

    FieldRow(label = "Goal", onClick = { showPicker = true }) {
        if (linked) {
            val (goal, keyResult) = TaskDetailFormat.goalParts(currentLabel ?: "Linked")
            Text(
                text = buildAnnotatedString {
                    append(goal)
                    if (keyResult != null) {
                        withStyle(SpanStyle(color = colors.textSecondary)) { append(" · $keyResult") }
                    }
                },
                style = type.bodyLarge.copy(color = colors.textPrimary),
            )
        } else {
            Text(text = "None", style = type.bodyLarge.copy(color = colors.textSecondary))
        }
    }

    if (showPicker) {
        KeyResultPickerSheet(
            options = options,
            currentKeyResultId = currentKeyResultId,
            onSelect = { id ->
                showPicker = false
                onChange(id)
            },
            onDismissRequest = { showPicker = false },
        )
    }
}
