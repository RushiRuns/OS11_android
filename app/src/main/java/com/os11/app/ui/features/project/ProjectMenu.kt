package com.os11.app.ui.features.project

import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.os11.app.ui.components.OSIcons

/** Everything the project's "more" menu can do. */
@Suppress("LongParameterList")
class ProjectMenuActions(
    val onSelectView: (String) -> Unit,
    val onAddSection: () -> Unit,
    val onMilestones: () -> Unit,
    val onEdit: () -> Unit,
    val onMove: () -> Unit,
    val onDelete: () -> Unit,
    val onExport: () -> Unit,
    val onArchive: () -> Unit,
    val onUnarchive: () -> Unit,
)

internal val ProjectViews = listOf("list", "board", "timeline", "calendar", "table")

/**
 * The menu behind the "more" button (the board has no view tabs): the five views with the current one ticked, then
 * the project's actions. Choosing a view here is the one-step replacement for the old row of view chips.
 */
@Composable
fun ProjectActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    selectedView: String,
    isArchived: Boolean,
    actions: ProjectMenuActions,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        ProjectViews.forEach { view ->
            DropdownMenuItem(
                text = { Text(view.replaceFirstChar { it.uppercase() } + " view") },
                leadingIcon = if (view == selectedView) {
                    { Icon(OSIcons.CheckCircle, contentDescription = "Current view", modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
                onClick = {
                    onDismiss()
                    actions.onSelectView(view)
                },
            )
        }
        HorizontalDivider()
        MenuItem("Add Section", onDismiss, actions.onAddSection)
        MenuItem("Milestones", onDismiss, actions.onMilestones)
        MenuItem("Edit name, icon, color", onDismiss, actions.onEdit)
        MenuItem("Move to area...", onDismiss, actions.onMove)
        MenuItem("Delete project...", onDismiss, actions.onDelete)
        MenuItem("Export CSV", onDismiss, actions.onExport)
        if (isArchived) {
            MenuItem("Unarchive Project", onDismiss, actions.onUnarchive)
        } else {
            MenuItem("Archive Project", onDismiss, actions.onArchive)
        }
    }
}

@Composable
private fun MenuItem(label: String, onDismiss: () -> Unit, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = {
            onDismiss()
            onClick()
        },
    )
}
