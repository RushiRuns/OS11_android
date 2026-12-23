package com.os11.app.ui.features.task

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.OSPriorityPickerSheet
import com.os11.app.ui.components.TagPickerSheet

private enum class SelectionSheet { None, Date, Priority, Tag, KeyResult }

/**
 * The bar for acting on the picked tasks, and the sheets its buttons open: date (with a way to clear it), priority,
 * tag, and the goal key result (grouped by goal, with "No key result"). Draws nothing while no one is picking. Place it
 * at the bottom of the screen; [visibleTasks] is the list the screen shows, in order.
 */
@Composable
fun TaskSelectionBar(
    selection: TaskSelection,
    interactions: TaskInteractions,
    visibleTasks: List<TaskUiModel>,
    modifier: Modifier = Modifier,
) {
    if (!selection.isActive) return

    val viewModel = interactions.viewModel
    val allTags by viewModel.allTags.collectAsStateWithLifecycle()
    val keyResultChoices by viewModel.keyResultChoices.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf(SelectionSheet.None) }

    val pickedIds = selection.selectedIds
    val onlyPicked = pickedIds.singleOrNull()?.let { id -> visibleTasks.firstOrNull { it.id == id } }

    TaskBulkActionBar(
        selectedCount = pickedIds.size,
        totalCount = visibleTasks.size,
        onSelectAllToggle = { viewModel.toggleSelectAll(visibleTasks.map { it.id }) },
        onComplete = { viewModel.bulkComplete(true) },
        onSetDate = { sheet = SelectionSheet.Date },
        onMove = { interactions.openMovePicker(pickedIds.toList()) },
        onTag = { sheet = SelectionSheet.Tag },
        onPriority = { sheet = SelectionSheet.Priority },
        onTrash = { viewModel.bulkTrash() },
        onClose = selection::clear,
        modifier = modifier,
        onKeyResult = { sheet = SelectionSheet.KeyResult },
        onMore = onlyPicked?.let { task -> { interactions.openActions(task) } },
    )

    val close = { sheet = SelectionSheet.None }
    when (sheet) {
        SelectionSheet.None -> Unit
        SelectionSheet.Date -> OSDatePickerSheet(
            onDismissRequest = close,
            onDateSelected = { date, time ->
                viewModel.bulkSetDueDate(date, time)
                close()
            },
            alwaysOfferClear = true,
        )
        SelectionSheet.Priority -> OSPriorityPickerSheet(
            selectedPriority = OSPriority.None,
            onPrioritySelected = { priority ->
                viewModel.bulkSetPriority(priority.value)
                close()
            },
            onDismissRequest = close,
        )
        SelectionSheet.Tag -> TagPickerSheet(
            tags = allTags,
            selectedTagIds = emptySet(),
            onTagToggled = { tagId ->
                viewModel.bulkAddTag(tagId)
                close()
            },
            onCreateTag = { _, _ -> },
            onDismissRequest = close,
        )
        SelectionSheet.KeyResult -> KeyResultPickerSheet(
            options = keyResultChoices.options,
            currentKeyResultId = null,
            onSelect = { keyResultId ->
                // A subtask counts under its task, so it takes no key result of its own (as in its own sheet)
                val topLevel = visibleTasks.filter { it.id in pickedIds && it.parentTaskId == null }.map { it.id }
                viewModel.bulkSetKeyResult(keyResultId, topLevel)
                close()
            },
            onDismissRequest = close,
            noneLabel = "No key result",
            markCurrent = false,
        )
    }
}
