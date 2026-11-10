package com.os11.app.ui.features.task

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.theme.OS11Theme

/**
 * Bottom sheet for choosing where a task goes: Inbox, an area, or a project, with search.
 * The caller closes the sheet from [onSelect] or [onDismissRequest].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveToSheet(targets: List<MoveTarget>, onSelect: (MoveTarget) -> Unit, onDismissRequest: () -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors

    var query by remember { mutableStateOf("") }
    val shown = remember(targets, query) { MoveTargets.filter(targets, query) }

    OSSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
        ) {
            Text(
                text = "Move to",
                style = type.panelTitle.copy(color = colors.textPrimary),
                modifier = Modifier.padding(bottom = spacing.s2),
            )
            OSTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Search areas and projects...",
            )
            if (shown.isEmpty()) {
                Text(
                    text = "Nothing matches \"${query.trim()}\"",
                    style = type.body.copy(color = colors.textSecondary),
                    modifier = Modifier.padding(vertical = spacing.s4),
                )
            }
            shown.forEach { target ->
                MoveTargetRow(target = target, onClick = { onSelect(target) })
            }
        }
    }
}

@Composable
private fun MoveTargetRow(target: MoveTarget, onClick: () -> Unit) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors
    val isProject = target is MoveTarget.Project

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.s12)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = if (isProject) spacing.s4 else spacing.px),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = target.label,
            style = if (isProject) {
                type.body.copy(color = colors.textPrimary)
            } else {
                type.sectionHeader.copy(color = colors.textPrimary)
            },
        )
    }
}

@Preview(name = "Move to", showBackground = true)
@Composable
private fun MoveToSheetPreview() {
    OS11Theme {
        MoveToSheet(
            targets = listOf(
                MoveTarget.Inbox,
                MoveTarget.Area("a1", "Work"),
                MoveTarget.Project("p1", "Launch", "a1", "Work"),
                MoveTarget.Area("a2", "Home"),
            ),
            onSelect = {},
            onDismissRequest = {},
        )
    }
}
