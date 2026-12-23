package com.os11.app.ui.features.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.os11.app.service.project.SectionItem
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSInlineAddRow
import com.os11.app.ui.features.task.CompletedToggleRow
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.TaskSelection
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.features.task.rememberTickedRows
import com.os11.app.ui.features.task.splitByCompletion
import com.os11.app.ui.theme.OS11Theme

private val ListBottomSpace = 96.dp
private val EmptyStateHeight = 240.dp

/** What the list's rows and section headers can do; bundled so the list stays small. */
@Suppress("LongParameterList")
class ProjectListActions(
    val onCompletedChange: (taskId: String, isCompleted: Boolean) -> Unit,
    val onTaskClick: (TaskUiModel) -> Unit,
    val selection: TaskSelection,
    val onToggleStar: (taskId: String) -> Unit,
    val onTaskWhen: (taskId: String) -> Unit,
    val onToggleCollapse: (sectionId: String, isCollapsed: Boolean) -> Unit,
    val onRenameSection: (SectionItem) -> Unit,
    val onMoveSectionUp: (SectionItem) -> Unit,
    val onMoveSectionDown: (SectionItem) -> Unit,
    val onDeleteSection: (SectionItem) -> Unit,
    val onAddSectionClick: () -> Unit,
    val onAddTaskToSection: (sectionId: String?) -> Unit,
)

/** The add-a-task row at the end of the list. */
class ProjectNewTask(val text: String, val onTextChange: (String) -> Unit, val onAdd: () -> Unit)

/**
 * The project's list as drawn on the "Project with OS11 character" board (ADR-A16, D5): the header card, then each
 * section under a label with its count, the open tasks, then "Show n completed" (which brings the done tasks back
 * into their sections), "New task" and a quiet "Add section".
 */
@Composable
fun ProjectListView(
    sections: List<SectionItem>,
    tasks: List<TaskUiModel>,
    actions: ProjectListActions,
    newTask: ProjectNewTask,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    val ticked = rememberTickedRows()
    val shown = ticked.apply(tasks)
    val doneCount = shown.count { it.isCompleted && it.id !in ticked.ids }
    val unsectioned = shown.filter { it.sectionId == null }
    val visible = { list: List<TaskUiModel> ->
        val split = splitByCompletion(list, ticked.ids)
        if (showCompleted) split.open + split.done else split.open
    }
    val onCompletedChange = { id: String, completed: Boolean ->
        ticked.mark(shown, id, completed)
        actions.onCompletedChange(id, completed)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = ListBottomSpace),
    ) {
        if (header != null) item(key = "project_header") { header() }

        if (tasks.isEmpty() && sections.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = EmptyStateHeight)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    OSEmptyState(
                        title = "No tasks yet",
                        description = "Add tasks to plan and track deliverables for this project.",
                    )
                }
            }
        }

        if (sections.isEmpty()) {
            taskRows(visible(shown), actions, onCompletedChange)
        } else if (unsectioned.isNotEmpty()) {
            val general = visible(unsectioned)
            item(key = "unsectioned_header", contentType = "section_header") {
                SectionHeaderRow(
                    title = "General",
                    count = unsectioned.count { !it.isCompleted },
                    collapsed = false,
                    onToggle = null,
                    menu = { SectionMenu(null, isFirst = true, isLast = true, actions = actions) },
                )
            }
            taskRows(general, actions, onCompletedChange)
        }

        sections.forEachIndexed { index, section ->
            val inSection = shown.filter { it.sectionId == section.id }
            item(key = "section_${section.id}", contentType = "section_header") {
                SectionHeaderRow(
                    title = section.name,
                    count = inSection.count { !it.isCompleted },
                    collapsed = section.isCollapsed,
                    onToggle = { actions.onToggleCollapse(section.id, !section.isCollapsed) },
                    menu = {
                        SectionMenu(
                            section = section,
                            isFirst = index == 0,
                            isLast = index == sections.lastIndex,
                            actions = actions,
                        )
                    },
                )
            }
            if (!section.isCollapsed) taskRows(visible(inSection), actions, onCompletedChange)
        }

        if (doneCount > 0) {
            item(key = "completed_toggle") {
                CompletedToggleRow(
                    count = doneCount,
                    shown = showCompleted,
                    onToggle = { showCompleted = !showCompleted },
                )
            }
        }
        item(key = "new_task") {
            OSInlineAddRow(
                value = newTask.text,
                onValueChange = newTask.onTextChange,
                placeholder = "New task",
                addDescription = "Add task",
                icon = OSIcons.PlusCircle,
                accentPlaceholder = true,
                onAdd = newTask.onAdd,
            )
        }
        item(key = "add_section") {
            QuietLine(label = "+ Add Section", onClick = actions.onAddSectionClick)
        }
    }
}

private fun LazyListScope.taskRows(
    tasks: List<TaskUiModel>,
    actions: ProjectListActions,
    onCompletedChange: (String, Boolean) -> Unit,
) {
    items(
        items = tasks,
        key = { it.id },
        contentType = { "task_row" },
    ) { task ->
        TaskRow(
            task = task,
            onCompletedChange = { onCompletedChange(task.id, it) },
            onClick = { actions.onTaskClick(task) },
            onLongClick = { actions.selection.onLongPress(task.id) },
            onStarClick = { actions.onToggleStar(task.id) },
            onWhenClick = { actions.onTaskWhen(task.id) },
            isSelectionMode = actions.selection.isActive,
            isSelected = actions.selection.isSelected(task.id),
            onSelectionChange = { actions.selection.toggle(task.id) },
        )
    }
}

/** A quiet line in the list: "+ Add Section" in the accent. */
@Composable
private fun QuietLine(label: String, onClick: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = type.rowMeta.copy(color = colors.accentText, fontWeight = FontWeight.Medium),
        )
    }
}

/** The label pill and count of a section; tapping the label folds the section, the dots open its menu. */
@Composable
private fun SectionHeaderRow(
    title: String,
    count: Int,
    collapsed: Boolean,
    onToggle: (() -> Unit)?,
    menu: @Composable () -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .then(
                    if (onToggle != null) {
                        Modifier
                            .clickable(role = Role.Button, onClick = onToggle)
                            .semantics { contentDescription = if (collapsed) "Expand $title" else "Collapse $title" }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(colors.surfaceChip)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    style = type.label.copy(color = colors.textPrimary, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (collapsed) "$count hidden" else count.toString(),
                style = type.label.copy(color = colors.textSecondary),
                maxLines = 1,
            )
            menu()
        }
    }
}

/** The section's menu: add a task to it, rename, move, delete. [section] is null for the "General" group. */
@Composable
private fun SectionMenu(section: SectionItem?, isFirst: Boolean, isLast: Boolean, actions: ProjectListActions) {
    val colors = OS11Theme.colors
    var expanded by remember { mutableStateOf(false) }

    Box {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(role = Role.Button) { expanded = true }
                .semantics { contentDescription = "Section options" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = OSIcons.More,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Add task") },
                onClick = {
                    expanded = false
                    actions.onAddTaskToSection(section?.id)
                },
            )
            if (section != null) {
                DropdownMenuItem(
                    text = { Text("Rename") },
                    onClick = {
                        expanded = false
                        actions.onRenameSection(section)
                    },
                )
                if (!isFirst) {
                    DropdownMenuItem(
                        text = { Text("Move Up") },
                        onClick = {
                            expanded = false
                            actions.onMoveSectionUp(section)
                        },
                    )
                }
                if (!isLast) {
                    DropdownMenuItem(
                        text = { Text("Move Down") },
                        onClick = {
                            expanded = false
                            actions.onMoveSectionDown(section)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete Section") },
                    onClick = {
                        expanded = false
                        actions.onDeleteSection(section)
                    },
                )
            }
        }
    }
}
