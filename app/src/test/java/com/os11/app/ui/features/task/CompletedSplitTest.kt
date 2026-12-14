package com.os11.app.ui.features.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletedSplitTest {

    private fun task(id: String, done: Boolean = false, parent: String? = null, depth: Int = 0) =
        TaskUiModel(id = id, title = id, isCompleted = done, parentTaskId = parent, indentDepth = depth)

    private fun List<TaskUiModel>.ids() = map { it.id }

    @Test
    fun openTasksAndFinishedTasksAreSeparatedInOrder() {
        val split = splitByCompletion(listOf(task("a", done = true), task("b"), task("c", done = true), task("d")))

        assertEquals(listOf("b", "d"), split.open.ids())
        assertEquals(listOf("a", "c"), split.done.ids())
    }

    @Test
    fun aJustTickedTaskStaysInPlace() {
        val split = splitByCompletion(listOf(task("a"), task("b", done = true), task("c")), setOf("b"))

        assertEquals(listOf("a", "b", "c"), split.open.ids())
        assertTrue(split.done.isEmpty())
    }

    @Test
    fun aSubtaskIsIndentedOnlyUnderItsParent() {
        val split = splitByCompletion(
            listOf(
                task("parent", done = true),
                task("child", parent = "parent", depth = 1),
                task("grandchild", parent = "child", depth = 2),
            ),
        )

        assertEquals(listOf(0, 1), split.open.map { it.indentDepth })
        assertEquals(listOf(0), split.done.map { it.indentDepth })
    }

    @Test
    fun aListOfOpenTasksGetsTheTickedOneBackAtItsPlace() {
        val ticked = listOf(TickedTask(task("b"), index = 1))

        val shown = withJustTicked(listOf(task("a"), task("c")), ticked)

        assertEquals(listOf("a", "b", "c"), shown.ids())
        assertTrue(shown[1].isCompleted)
    }

    @Test
    fun aTickedTaskStillInTheListIsDrawnAsDone() {
        val ticked = listOf(TickedTask(task("a"), index = 0))

        val shown = withJustTicked(listOf(task("a")), ticked)

        assertEquals(listOf("a"), shown.ids())
        assertTrue(shown.single().isCompleted)
    }

    @Test
    fun aTickedTaskIsNotPutIntoAnotherSection() {
        val ticked = listOf(TickedTask(task("b"), index = 0, section = "overdue"))

        assertEquals(listOf("a"), withJustTicked(listOf(task("a")), ticked, section = "today").ids())
        assertEquals(listOf("b", "a"), withJustTicked(listOf(task("a")), ticked, section = "overdue").ids())
    }

    @Test
    fun theToggleSaysHowManyOrOffersToHide() {
        assertEquals("Show 2 completed", completedToggleLabel(2, shown = false))
        assertEquals("Hide completed", completedToggleLabel(2, shown = true))
    }
}
