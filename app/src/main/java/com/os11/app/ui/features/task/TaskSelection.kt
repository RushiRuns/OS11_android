package com.os11.app.ui.features.task

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.ui.navigation.LocalAddButtonHidden

/**
 * What a task screen needs to pick several tasks: press and hold a row to start picking, tap rows to add or remove
 * them, and the bar from [TaskSelectionBar] to act on all of them. The picks live in the screen's [TaskViewModel].
 */
@Stable
class TaskSelection internal constructor(
    val isActive: Boolean,
    val selectedIds: Set<String>,
    private val viewModel: TaskViewModel,
) {
    fun isSelected(taskId: String): Boolean = taskId in selectedIds

    /** Press and hold on a row: starts picking with this task, or adds or removes it while already picking. */
    fun onLongPress(taskId: String) {
        if (isActive) toggle(taskId) else viewModel.enterSelectionMode(taskId)
    }

    /** Adds or removes a task. Removing the last one ends picking, as there is nothing left to act on. */
    fun toggle(taskId: String) {
        if (isActive && selectedIds == setOf(taskId)) viewModel.clearSelection() else viewModel.toggleSelect(taskId)
    }

    fun clear() = viewModel.clearSelection()
}

/**
 * Remembers the picks of [interactions]'s screen. While picking, the add button steps aside (the bar uses its
 * corner), Back ends picking, and leaving the screen drops the picks.
 */
@Composable
fun rememberTaskSelection(interactions: TaskInteractions): TaskSelection {
    val viewModel = interactions.viewModel
    val isActive by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedTaskIds.collectAsStateWithLifecycle()

    val addButtonHidden = LocalAddButtonHidden.current
    DisposableEffect(isActive) {
        addButtonHidden.value = isActive
        onDispose { addButtonHidden.value = false }
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.clearSelection() }
    }
    BackHandler(enabled = isActive) { viewModel.clearSelection() }

    return remember(isActive, selectedIds, viewModel) { TaskSelection(isActive, selectedIds, viewModel) }
}
