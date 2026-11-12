package com.os11.app.ui.features.task

import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskService
import com.os11.domain.time.TestClock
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
import org.junit.Before
import org.junit.Test

/** Indent nests a task under the row shown directly above it, using the list the screen is showing. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelIndentTest {

    private val taskService: TaskService = mockk(relaxed = true)
    private val tagService: TagService = mockk(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: TaskViewModel

    private val rows = listOf(
        TaskUiModel(id = "a", title = "First"),
        TaskUiModel(id = "b", title = "Second"),
        TaskUiModel(id = "c", title = "Third"),
    )

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        viewModel = TaskViewModel(taskService = taskService, tagService = tagService, clock = TestClock(1_000_000L))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `indent nests the task under the row above it`() = runTest(testDispatcher) {
        viewModel.indentUnderPreviousTask("c", rows)
        advanceUntilIdle()

        coVerify(exactly = 1) { taskService.indentSubtask("c", "b") }
    }

    @Test
    fun `indent does nothing for the first row`() = runTest(testDispatcher) {
        viewModel.indentUnderPreviousTask("a", rows)
        advanceUntilIdle()

        coVerify(exactly = 0) { taskService.indentSubtask(any(), any()) }
    }

    @Test
    fun `indent does nothing for a task that is not in the list`() = runTest(testDispatcher) {
        viewModel.indentUnderPreviousTask("missing", rows)
        advanceUntilIdle()

        coVerify(exactly = 0) { taskService.indentSubtask(any(), any()) }
    }
}
