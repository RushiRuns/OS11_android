package com.os11.app.ui.features.task

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.os11.app.TestActivity
import com.os11.app.service.task.TaskItem
import com.os11.app.ui.theme.OS11Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shared host draws whichever sheet its state asks for and reports actions with the right task id. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], packageName = "com.os11.app")
class TaskInteractionContentTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<TestActivity>()

    private class RecordingCallbacks : TaskInteractionCallbacks {
        val trashed = mutableListOf<String>()
        val completed = mutableListOf<String>()
        var actionsClosed = 0

        override fun onTrash(taskId: String) {
            trashed += taskId
        }

        override fun onToggleCompleted(task: TaskUiModel) {
            completed += task.id
        }

        override fun onCloseActions() {
            actionsClosed++
        }
    }

    private val task = TaskUiModel(id = "task-1", title = "Write the weekly report")

    private fun show(state: TaskInteractionState, callbacks: TaskInteractionCallbacks = RecordingCallbacks()) {
        composeTestRule.setContent {
            OS11Theme { TaskInteractionContent(state = state, callbacks = callbacks) }
        }
    }

    @Test
    fun `draws nothing when no sheet is requested`() {
        show(TaskInteractionState())

        composeTestRule.onNodeWithText("Mark complete").assertDoesNotExist()
        composeTestRule.onNodeWithText("Today").assertDoesNotExist()
    }

    @Test
    fun `actions sheet shows the task and reports a tapped action with its id`() {
        val callbacks = RecordingCallbacks()
        show(TaskInteractionState(actionsTask = task), callbacks)

        composeTestRule.onNodeWithText("Write the weekly report").assertExists()
        // Touch input does not reach the sheet's window under Robolectric, so trigger the action by semantics.
        composeTestRule.onNodeWithText("Mark complete").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("task-1"), callbacks.completed)
        assertEquals("the sheet closes before the action runs", 1, callbacks.actionsClosed)
    }

    @Test
    fun `trash reports the right id`() {
        val callbacks = RecordingCallbacks()
        show(TaskInteractionState(actionsTask = task), callbacks)

        composeTestRule.onNodeWithText("Move to trash").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("task-1"), callbacks.trashed)
        assertEquals(1, callbacks.actionsClosed)
    }

    @Test
    fun `multi-select action appears only on screens that support it`() {
        show(TaskInteractionState(actionsTask = task, supportsSelection = false))

        composeTestRule.onNodeWithText("Mark complete").assertExists()
        composeTestRule.onNodeWithText("Select task (multi-select)").assertDoesNotExist()
    }

    @Test
    fun `multi-select action is offered when the screen supports it`() {
        show(TaskInteractionState(actionsTask = task, supportsSelection = true))

        composeTestRule.onNodeWithText("Select task (multi-select)").assertExists()
    }

    @Test
    fun `skip occurrence is offered for a recurring task when the screen supports it`() {
        val skipped = mutableListOf<String>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onSkipOccurrence(taskId: String) {
                skipped += taskId
            }
        }
        show(
            TaskInteractionState(
                actionsTask = task.copy(recurrenceRule = "FREQ=DAILY"),
                supportsSkipOccurrence = true,
            ),
            callbacks,
        )

        composeTestRule.onNodeWithText("Skip this occurrence").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("task-1"), skipped)
    }

    @Test
    fun `skip occurrence is hidden for a task that does not repeat`() {
        show(TaskInteractionState(actionsTask = task, supportsSkipOccurrence = true))

        composeTestRule.onNodeWithText("Skip this occurrence").assertDoesNotExist()
    }

    @Test
    fun `skip occurrence is hidden on screens that do not support it`() {
        show(TaskInteractionState(actionsTask = task.copy(recurrenceRule = "FREQ=DAILY")))

        composeTestRule.onNodeWithText("Skip this occurrence").assertDoesNotExist()
    }

    @Test
    fun `detail sheet shows the recurrence of a repeating task`() {
        val detail = TaskItem(
            id = "task-3",
            title = "Water the plants",
            workspaceId = "workspace-1",
            createdAt = "2026-11-10T00:00:00.000Z",
            updatedAt = "2026-11-10T00:00:00.000Z",
            recurrenceRule = "FREQ=DAILY",
        )
        show(TaskInteractionState(detail = detail))

        composeTestRule.onNodeWithText("Repeat: Every day").assertExists()
    }

    @Test
    fun `detail sheet says a plain task does not repeat`() {
        val detail = TaskItem(
            id = "task-4",
            title = "Pay the invoice",
            workspaceId = "workspace-1",
            createdAt = "2026-11-10T00:00:00.000Z",
            updatedAt = "2026-11-10T00:00:00.000Z",
        )
        show(TaskInteractionState(detail = detail))

        composeTestRule.onNodeWithText("Repeat: Does not repeat").assertExists()
    }

    @Test
    fun `detail sheet shows the task being edited`() {
        val detail = TaskItem(
            id = "task-2",
            title = "Plan the offsite",
            workspaceId = "workspace-1",
            createdAt = "2026-11-10T00:00:00.000Z",
            updatedAt = "2026-11-10T00:00:00.000Z",
        )
        show(TaskInteractionState(detail = detail))

        composeTestRule.onNodeWithText("Plan the offsite").assertExists()
    }

    @Test
    fun `date picker appears when a task is waiting for a date`() {
        show(TaskInteractionState(datePickerTaskId = "task-1"))

        composeTestRule.onNodeWithText("Today").assertExists()
        composeTestRule.onNodeWithText("Tomorrow").assertExists()
    }
}
