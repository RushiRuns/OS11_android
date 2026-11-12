package com.os11.app.ui.features.task

import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskItem
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.task.TaskService
import com.os11.domain.time.TestClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The repeat row in the task sheet writes through TaskSchedulingService, then shows what was stored. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelRecurrenceTest {

    private val taskService: TaskService = mockk(relaxed = true)
    private val tagService: TagService = mockk(relaxed = true)
    private val schedulingService: TaskSchedulingService = mockk(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: TaskViewModel

    private fun task(rule: String?) = TaskItem(
        id = "t1",
        title = "Water the plants",
        workspaceId = "workspace-1",
        createdAt = "2026-11-10T00:00:00.000Z",
        updatedAt = "2026-11-10T00:00:00.000Z",
        dueDate = "2026-11-10",
        recurrenceRule = rule,
    )

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        viewModel = TaskViewModel(
            taskService = taskService,
            tagService = tagService,
            clock = TestClock(1_000_000L),
            taskSchedulingService = schedulingService,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `choosing a rule saves it through the scheduling service`() = runTest(testDispatcher) {
        viewModel.setRecurrence("t1", "FREQ=WEEKLY;INTERVAL=2")
        advanceUntilIdle()

        coVerify(exactly = 1) { schedulingService.setRecurrence("t1", "FREQ=WEEKLY;INTERVAL=2", any()) }
        coVerify(exactly = 0) { schedulingService.clearRecurrence(any()) }
    }

    @Test
    fun `choosing does not repeat clears the rule`() = runTest(testDispatcher) {
        viewModel.setRecurrence("t1", null)
        advanceUntilIdle()

        coVerify(exactly = 1) { schedulingService.clearRecurrence("t1") }
        coVerify(exactly = 0) { schedulingService.setRecurrence(any(), any(), any()) }
    }

    @Test
    fun `the open sheet shows the stored rule after it is saved`() = runTest(testDispatcher) {
        coEvery { taskService.getTaskItemById("t1") } returnsMany listOf(task(null), task("FREQ=DAILY"))
        viewModel.openDetail("t1")
        advanceUntilIdle()
        assertNull(viewModel.selectedDetailTask.value?.recurrenceRule)

        viewModel.setRecurrence("t1", "FREQ=DAILY")
        advanceUntilIdle()

        assertEquals("FREQ=DAILY", viewModel.selectedDetailTask.value?.recurrenceRule)
    }
}
