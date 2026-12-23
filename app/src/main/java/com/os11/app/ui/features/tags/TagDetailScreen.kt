package com.os11.app.ui.features.tags

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSInlineAddRow
import com.os11.app.ui.components.OSListHeader
import com.os11.app.ui.components.OSTagDot
import com.os11.app.ui.components.OSTagDotVariant
import com.os11.app.ui.components.OSTagShape
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.TaskSelectionBar
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.features.task.completedSection
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.features.task.rememberTaskSelection
import com.os11.app.ui.features.task.rememberTickedRows
import com.os11.app.ui.theme.OS11Theme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagDetailScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TagDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    var quickAddText by remember { mutableStateOf("") }
    val interactions = rememberTaskInteractions()
    val selection = rememberTaskSelection(interactions)

    val currentTag = state.tag
    val tagColor = colors.tags.fromNameOrHex(currentTag?.color)
    val tagShape = if (currentTag != null) {
        OSTagShape.fromTag(currentTag.name, currentTag.color)
    } else {
        OSTagShape.Circle
    }

    var showCompleted by rememberSaveable { mutableStateOf(false) }
    val ticked = rememberTickedRows()
    val split = ticked.split(state.tasks)
    val row: @Composable (TaskUiModel) -> Unit = { task ->
        TaskRow(
            task = task,
            onCompletedChange = { isChecked ->
                ticked.mark(state.tasks, task.id, isChecked)
                viewModel.setTaskCompleted(task.id, isChecked)
            },
            onClick = { interactions.openDetail(task.id) },
            onLongClick = { selection.onLongPress(task.id) },
            isSelectionMode = selection.isActive,
            isSelected = selection.isSelected(task.id),
            onSelectionChange = { selection.toggle(task.id) },
            onStarClick = { interactions.toggleStarred(task) },
            onWhenClick = { interactions.openDatePicker(task.id) },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        OSListHeader(
            title = "#${currentTag?.name ?: ""}",
            subtitle = "${state.completedCount} of ${state.totalCount} done",
            onBack = onNavigateBack,
            trailing = { OSTagDot(color = tagColor, shape = tagShape, variant = OSTagDotVariant.TaskRow) },
        )

        // 2. Inline Quick Add
        OSInlineAddRow(
            value = quickAddText,
            onValueChange = { quickAddText = it },
            placeholder = "Add a task with this tag",
            addDescription = "Add task",
            onAdd = {
                if (quickAddText.isNotBlank()) {
                    viewModel.addTask(quickAddText)
                    quickAddText = ""
                }
            },
        )
        Spacer(modifier = Modifier.height(spacing.s3))

        // 3. Task List or Empty State
        if (state.tasks.isEmpty() && !state.isLoading) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                OSEmptyState(
                    title = "No tasks for #${currentTag?.displayName ?: "tag"}",
                    description = "Tasks with this tag will appear here.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s4),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                items(items = split.open, key = { it.id }) { row(it) }
                completedSection(split.done, showCompleted, { showCompleted = !showCompleted }, row)
            }
        }
        TaskSelectionBar(selection = selection, interactions = interactions, visibleTasks = state.tasks)
    }

    TaskInteractionHost(interactions = interactions, visibleTasks = state.tasks)
}
