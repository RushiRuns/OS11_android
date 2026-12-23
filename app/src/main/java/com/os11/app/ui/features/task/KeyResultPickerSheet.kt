package com.os11.app.ui.features.task

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.os11.app.service.goal.KeyResultOption
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.KeyResultKind

/**
 * Choose which goal key result a task counts toward, or none. Lists the key results of active goals, grouped by goal.
 * A task belongs to at most one key result, so choosing another moves it. For several tasks at once, set [markCurrent]
 * to false (no row is ticked) and [noneLabel] to the words for taking the key result away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyResultPickerSheet(
    options: List<KeyResultOption>,
    currentKeyResultId: String?,
    onSelect: (String?) -> Unit,
    onDismissRequest: () -> Unit,
    noneLabel: String = "None (no goal)",
    markCurrent: Boolean = true,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors

    OSSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            Text("Goal", style = type.subViewTitle.copy(color = colors.textPrimary))
            PickerRow(
                title = noneLabel,
                subtitle = null,
                selected = markCurrent && currentKeyResultId == null,
                onClick = { onSelect(null) },
            )
            if (options.isEmpty()) {
                Text(
                    "No key results yet. Add a goal with key results first.",
                    style = type.meta.copy(color = colors.textSecondary),
                    modifier = Modifier.padding(vertical = spacing.s3),
                )
            }
            options.groupBy { it.goalTitle }.forEach { (goalTitle, keyResults) ->
                Text(
                    goalTitle.uppercase(),
                    style = type.sectionLabel.copy(color = colors.textSecondary),
                    modifier = Modifier.padding(top = spacing.s3),
                )
                keyResults.forEach { option ->
                    PickerRow(
                        title = option.title,
                        subtitle = kindText(option.kind),
                        selected = markCurrent && option.keyResultId == currentKeyResultId,
                        onClick = { onSelect(option.keyResultId) },
                    )
                }
            }
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

private fun kindText(kind: KeyResultKind) = when (kind) {
    KeyResultKind.METRIC -> "Number"
    KeyResultKind.WORK -> "Work"
    KeyResultKind.HABIT -> "Habit"
}

@Composable
private fun PickerRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = OS11Theme.layout.minTouchTarget)
            .clickable(role = Role.RadioButton, onClick = onClick),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            if (selected) "$title  ✓" else title,
            style = type.body.copy(color = if (selected) colors.accent else colors.textPrimary),
        )
        subtitle?.let { Text(it, style = type.meta.copy(color = colors.textSecondary)) }
    }
}
