package com.os11.app.ui.features.task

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.theme.OS11Theme

/** The simple presets, in the order they are listed. */
private val PRESETS = listOf(
    RecurrenceUnit.Day,
    RecurrenceUnit.Week,
    RecurrenceUnit.Month,
    RecurrenceUnit.Year,
)

/**
 * Bottom sheet for choosing how a task repeats. [onSelect] gets the new rule, or null for "Does not repeat".
 * The caller closes the sheet from [onSelect] or [onDismissRequest].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurrencePickerSheet(currentRule: String?, onSelect: (String?) -> Unit, onDismissRequest: () -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors

    val current = RecurrenceRules.parse(currentRule)
    var customUnit by remember { mutableStateOf(current?.unit ?: RecurrenceUnit.Day) }
    var customInterval by remember { mutableIntStateOf(current?.interval?.takeIf { it > 1 } ?: 2) }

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

            RecurrenceOptionRow(
                label = "Does not repeat",
                selected = currentRule == null,
                onClick = { onSelect(null) },
            )
            PRESETS.forEach { unit ->
                RecurrenceOptionRow(
                    label = RecurrenceRules.label(RecurrenceRules.build(unit, 1)),
                    selected = current == RecurrenceChoice(unit, 1),
                    onClick = { onSelect(RecurrenceRules.build(unit, 1)) },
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
                onClick = { onSelect(RecurrenceRules.build(customUnit, customInterval)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Repeat ${RecurrenceRules.label(RecurrenceRules.build(customUnit, customInterval)).lowercase()}")
            }
            Spacer(modifier = Modifier.height(spacing.s4))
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
