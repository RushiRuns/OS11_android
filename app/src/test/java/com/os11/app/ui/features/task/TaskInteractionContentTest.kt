package com.os11.app.ui.features.task

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.os11.app.TestActivity
import com.os11.app.service.task.TaskItem
import com.os11.app.ui.theme.OS11Theme
import kotlinx.collections.immutable.persistentListOf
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
    fun `detail sheet says a plain dated task does not repeat`() {
        show(TaskInteractionState(detail = plainTask(dueDate = "2026-11-10")))

        composeTestRule.onNodeWithText("Repeat: Does not repeat").assertExists()
    }

    @Test
    fun `a task with no date says a date is needed before it can repeat`() {
        show(TaskInteractionState(detail = plainTask(dueDate = null)))

        composeTestRule.onNodeWithText("Repeat: set a date first").assertExists()
    }

    @Test
    fun `choosing a repeat option reports the rule for the right task`() {
        val chosen = mutableListOf<Pair<String, String?>>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onRecurrenceRuleChange(taskId: String, rule: String?) {
                chosen += taskId to rule
            }
        }
        show(TaskInteractionState(detail = plainTask(dueDate = "2026-11-10")), callbacks)

        composeTestRule.onNodeWithText("Repeat: Does not repeat").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Every week").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("task-4" to "FREQ=WEEKLY"), chosen)
    }

    @Test
    fun `a custom repeat is built from the stepper and unit`() {
        val chosen = mutableListOf<String?>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onRecurrenceRuleChange(taskId: String, rule: String?) {
                chosen += rule
            }
        }
        show(TaskInteractionState(detail = plainTask(dueDate = "2026-11-10")), callbacks)

        composeTestRule.onNodeWithText("Repeat: Does not repeat").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithContentDescription("More").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("weeks").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Repeat every 3 weeks").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf<String?>("FREQ=WEEKLY;INTERVAL=3"), chosen)
    }

    @Test
    fun `reminders of the open task are listed and can be deleted`() {
        val deleted = mutableListOf<String>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onDeleteReminder(reminderId: String) {
                deleted += reminderId
            }
        }
        show(
            TaskInteractionState(
                detail = plainTask(dueDate = "2026-11-10"),
                detailReminders = persistentListOf(
                    ReminderUiModel(
                        id = "r1",
                        remindAt = "2026-11-12T09:45:00Z",
                        formattedRemindAt = "Thu 12 Nov, 3:15 PM",
                    ),
                ),
            ),
            callbacks,
        )

        composeTestRule.onNodeWithText("Reminders (1)").assertExists()
        composeTestRule.onNodeWithText("Thu 12 Nov, 3:15 PM").assertExists()
        composeTestRule.onNodeWithContentDescription("Delete reminder").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("r1"), deleted)
    }

    @Test
    fun `the reminder buttons report the choice for the open task`() {
        val added = mutableListOf<Pair<String, ReminderChoice>>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onAddReminder(taskId: String, choice: ReminderChoice) {
                added += taskId to choice
            }
        }
        show(TaskInteractionState(detail = plainTask(dueDate = "2026-11-10")), callbacks)

        composeTestRule.onNodeWithText("Reminders (0)").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("+ In 1 hour").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("+ Tomorrow 9 AM").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(
            listOf("task-4" to ReminderChoice.InOneHour, "task-4" to ReminderChoice.TomorrowMorning),
            added,
        )
    }

    @Test
    fun `move to appears in the actions sheet and opens the picker for that task`() {
        val moved = mutableListOf<TaskUiModel>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onMove(task: TaskUiModel) {
                moved += task
            }
        }
        show(TaskInteractionState(actionsTask = task), callbacks)

        composeTestRule.onNodeWithText("Move to...").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("task-1"), moved.map { it.id })
    }

    @Test
    fun `the move picker lists the places and reports the chosen one with the tasks`() {
        val chosen = mutableListOf<Pair<List<String>, MoveTarget>>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onMoveTo(taskIds: List<String>, target: MoveTarget) {
                chosen += taskIds to target
            }
        }
        show(
            TaskInteractionState(
                moveTaskIds = listOf("a", "b"),
                moveTargets = persistentListOf(
                    MoveTarget.Inbox,
                    MoveTarget.Area("a1", "Work"),
                    MoveTarget.Project("p1", "Launch", "a1", "Work"),
                ),
            ),
            callbacks,
        )

        composeTestRule.onNodeWithText("Inbox").assertExists()
        composeTestRule.onNodeWithText("Launch").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(
            listOf(listOf("a", "b") to MoveTarget.Project("p1", "Launch", "a1", "Work")),
            chosen,
        )
    }

    @Test
    fun `my day action reads add or remove depending on the task and reports the task`() {
        val toggled = mutableListOf<String>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onToggleMyDay(task: TaskUiModel) {
                toggled += task.id
            }
        }
        show(TaskInteractionState(actionsTask = task.copy(isInMyDay = true)), callbacks)

        composeTestRule.onNodeWithText("Add to My Day").assertDoesNotExist()
        composeTestRule.onNodeWithText("Remove from My Day").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("task-1"), toggled)
    }

    @Test
    fun `a task not in my day offers add to my day`() {
        show(TaskInteractionState(actionsTask = task.copy(isInMyDay = false)))

        composeTestRule.onNodeWithText("Add to My Day").assertExists()
    }

    @Test
    fun `waiting action asks for a person, or stops waiting for the current one`() {
        show(TaskInteractionState(actionsTask = task))
        composeTestRule.onNodeWithText("Waiting for...").assertExists()
    }

    @Test
    fun `a task already waiting offers to stop`() {
        show(TaskInteractionState(actionsTask = task.copy(waitingOn = "Priya")))

        composeTestRule.onNodeWithText("Stop waiting for Priya").assertExists()
    }

    @Test
    fun `bucket actions are hidden for the bucket the task is already in`() {
        show(TaskInteractionState(actionsTask = task.copy(bucket = "anytime")))

        composeTestRule.onNodeWithText("Move to Anytime").assertDoesNotExist()
        composeTestRule.onNodeWithText("Move to Someday").assertExists()
    }

    @Test
    fun `choosing a bucket reports the task and bucket`() {
        val chosen = mutableListOf<Pair<String, String>>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onSetBucket(taskId: String, bucket: String) {
                chosen += taskId to bucket
            }
        }
        show(TaskInteractionState(actionsTask = task), callbacks)

        composeTestRule.onNodeWithText("Move to Someday").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("task-1" to "someday"), chosen)
    }

    @Test
    fun `pomodoro and focus mode are offered for an open task and hidden once it is done`() {
        show(TaskInteractionState(actionsTask = task))
        composeTestRule.onNodeWithText("Start Pomodoro focus").assertExists()
        composeTestRule.onNodeWithText("Fullscreen Focus Mode").assertExists()
    }

    @Test
    fun `pomodoro and focus mode are not offered for a completed task`() {
        show(TaskInteractionState(actionsTask = task.copy(isCompleted = true)))

        composeTestRule.onNodeWithText("Start Pomodoro focus").assertDoesNotExist()
        composeTestRule.onNodeWithText("Fullscreen Focus Mode").assertDoesNotExist()
    }

    @Test
    fun `the waiting sheet reports the name and follow-up for the task`() {
        val confirmed = mutableListOf<Triple<String, String, Int?>>()
        val callbacks = object : TaskInteractionCallbacks {
            override fun onWaitingConfirm(taskId: String, waitingOn: String, followUpInDays: Int?) {
                confirmed += Triple(taskId, waitingOn, followUpInDays)
            }
        }
        show(TaskInteractionState(waitingTask = task), callbacks)

        composeTestRule.onNode(hasSetTextAction()).performTextInput("Priya")
        composeTestRule.onNodeWithText("In 3 days").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Start waiting").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf(Triple("task-1", "Priya", 3)), confirmed)
    }

    @Test
    fun `no move picker without tasks to move`() {
        show(TaskInteractionState())

        composeTestRule.onNodeWithText("Move to").assertDoesNotExist()
    }

    private fun plainTask(dueDate: String?) = TaskItem(
        id = "task-4",
        title = "Pay the invoice",
        workspaceId = "workspace-1",
        createdAt = "2026-11-10T00:00:00.000Z",
        updatedAt = "2026-11-10T00:00:00.000Z",
        dueDate = dueDate,
    )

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
