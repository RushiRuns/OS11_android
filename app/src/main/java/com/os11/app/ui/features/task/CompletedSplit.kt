package com.os11.app.ui.features.task

/**
 * The one rule for finished tasks in a list: open tasks on top, finished ones below under "Show n completed".
 * Pure, so it can be tested without a screen.
 */
data class TaskSplit(val open: List<TaskUiModel>, val done: List<TaskUiModel>)

/**
 * A task that was ticked a moment ago: the row as it was, its place, and which part of the screen it was in
 * ([section] matters only on screens with more than one list, such as Planned).
 */
data class TickedTask(val task: TaskUiModel, val index: Int, val section: String = "")

/** "Show 2 completed" or "Hide completed". */
fun completedToggleLabel(completed: Int, shown: Boolean): String =
    if (shown) "Hide completed" else "Show $completed completed"

/** Splits [tasks] in their own order. A task in [justTicked] counts as open for now, so it does not jump away. */
fun splitByCompletion(tasks: List<TaskUiModel>, justTicked: Set<String> = emptySet()): TaskSplit {
    val (open, done) = tasks.partition { !it.isCompleted || it.id in justTicked }
    return TaskSplit(open = reindent(open), done = reindent(done))
}

/**
 * [tasks] with the just-ticked ones drawn as done where they were. A list that only holds open tasks drops a task the
 * moment it is ticked; such a task is put back at its old place until the moment is over.
 */
fun withJustTicked(tasks: List<TaskUiModel>, ticked: Collection<TickedTask>, section: String = ""): List<TaskUiModel> {
    if (ticked.isEmpty()) return tasks
    val byId = ticked.associateBy { it.task.id }
    val result = tasks.mapTo(mutableListOf()) { if (it.id in byId) it.copy(isCompleted = true) else it }
    val present = tasks.mapTo(HashSet()) { it.id }
    ticked
        .filter { it.section == section && it.task.id !in present }
        .sortedBy { it.index }
        .forEach { result.add(it.index.coerceIn(0, result.size), it.task.copy(isCompleted = true)) }
    return result
}

/** A subtask is indented only while its parent is in the same group; on its own it starts at the edge. */
private fun reindent(tasks: List<TaskUiModel>): List<TaskUiModel> {
    val depths = HashMap<String, Int>()
    return tasks.map { task ->
        val depth = task.parentTaskId?.let { depths[it] }?.plus(1) ?: 0
        depths[task.id] = depth
        if (depth == task.indentDepth) task else task.copy(indentDepth = depth)
    }
}
