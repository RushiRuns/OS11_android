package com.os11.app.ui.features.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.calendar.WeekStrip
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.TaskSelection
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.features.task.completedSection
import com.os11.app.ui.features.task.rememberTickedRows
import com.os11.app.ui.theme.OS11Theme
import java.time.LocalDate

@Composable
@Suppress("LongParameterList")
fun ProjectCalendarView(
    tasks: List<TaskUiModel>,
    referenceDate: LocalDate,
    selectedDate: LocalDate?,
    datesWithTasks: Set<String>,
    onDateSelected: (LocalDate?) -> Unit,
    onWeekOffsetChange: (Int) -> Unit,
    onCompletedChange: (taskId: String, isCompleted: Boolean) -> Unit,
    onTaskClick: (TaskUiModel) -> Unit,
    selection: TaskSelection,
    onToggleStar: (taskId: String) -> Unit,
    onTaskWhen: (taskId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    val filteredTasks = if (selectedDate != null) {
        val dateString = selectedDate.toString()
        tasks.filter { it.dueDate == dateString }
    } else {
        tasks.filter { it.dueDate != null }
    }
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    val ticked = rememberTickedRows()
    val split = ticked.split(filteredTasks)
    val row: @Composable (TaskUiModel) -> Unit = { task ->
        TaskRow(
            task = task,
            onCompletedChange = {
                ticked.mark(filteredTasks, task.id, it)
                onCompletedChange(task.id, it)
            },
            onClick = { onTaskClick(task) },
            onLongClick = { selection.onLongPress(task.id) },
            onStarClick = { onToggleStar(task.id) },
            onWhenClick = { onTaskWhen(task.id) },
            isSelectionMode = selection.isActive,
            isSelected = selection.isSelected(task.id),
            onSelectionChange = { selection.toggle(task.id) },
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // WeekStrip calendar strip component
        WeekStrip(
            referenceDate = referenceDate,
            selectedDate = selectedDate,
            datesWithTasks = datesWithTasks,
            onDateSelected = onDateSelected,
            onWeekOffsetChange = onWeekOffsetChange,
        )

        if (filteredTasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.s4),
                contentAlignment = Alignment.Center,
            ) {
                OSEmptyState(
                    title = if (selectedDate != null) "No tasks for this date" else "No scheduled tasks",
                    description = "Tasks in this project with due dates will appear here.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                if (selectedDate != null) {
                    item(key = "calendar_date_header") {
                        Text(
                            text = "Due on $selectedDate",
                            style = type.sectionHeader.copy(color = colors.textSecondary),
                            modifier = Modifier.padding(horizontal = spacing.s4, vertical = spacing.s2),
                        )
                    }
                }
                items(items = split.open, key = { it.id }, contentType = { "task_row" }) { row(it) }
                completedSection(split.done, showCompleted, { showCompleted = !showCompleted }, row)
            }
        }
    }
}
