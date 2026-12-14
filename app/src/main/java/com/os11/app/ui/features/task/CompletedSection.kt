package com.os11.app.ui.features.task

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.os11.app.ui.theme.OS11Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long a ticked task stays in its place, so the tick can be seen before the row moves. */
private const val TICKED_HOLD_MILLIS = 900L

/** Remembers the tasks ticked a moment ago on one screen. Call [mark] before writing the change. */
@Stable
class TickedRows(private val scope: CoroutineScope) {
    private var held by mutableStateOf(emptyMap<String, TickedTask>())
    private val timers = HashMap<String, Job>()

    val ids: Set<String> get() = held.keys

    /** [tasks] is the list the row is in, as shown; [section] tells the lists of one screen apart. */
    fun mark(tasks: List<TaskUiModel>, taskId: String, completed: Boolean, section: String = "") {
        timers.remove(taskId)?.cancel()
        val index = tasks.indexOfFirst { it.id == taskId }
        if (!completed || index < 0) {
            held = held - taskId
            return
        }
        held = held + (taskId to TickedTask(tasks[index], index, section))
        timers[taskId] = scope.launch {
            delay(TICKED_HOLD_MILLIS)
            held = held - taskId
            timers.remove(taskId)
        }
    }

    fun apply(tasks: List<TaskUiModel>, section: String = ""): List<TaskUiModel> =
        withJustTicked(tasks, held.values, section)

    fun split(tasks: List<TaskUiModel>, section: String = ""): TaskSplit = splitByCompletion(apply(tasks, section), ids)
}

@Composable
fun rememberTickedRows(): TickedRows {
    val scope = rememberCoroutineScope()
    return remember { TickedRows(scope) }
}

/** The end of a list: "Show n completed", and the finished tasks when it is open. Draws nothing without any. */
fun LazyListScope.completedSection(
    done: List<TaskUiModel>,
    shown: Boolean,
    onToggle: () -> Unit,
    row: @Composable (TaskUiModel) -> Unit,
) {
    if (done.isEmpty()) return
    item(key = "completed_toggle") { CompletedToggleRow(count = done.size, shown = shown, onToggle = onToggle) }
    if (shown) items(items = done, key = { it.id }, contentType = { "task_row" }) { row(it) }
}

@Composable
fun CompletedToggleRow(count: Int, shown: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = completedToggleLabel(count, shown),
            style = OS11Theme.type.rowMeta.copy(color = OS11Theme.colors.textSecondary),
        )
    }
}
