package com.os11.app.ui.features.task

import com.os11.app.service.goal.GoalService
import com.os11.app.service.goal.KeyResultChoices
import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskService
import com.os11.domain.result.AppResult
import com.os11.domain.time.TestClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The "Goal" row of the task sheet: choosing a key result for a task, and clearing it. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelGoalTest {
    private val goalService: GoalService = mockk(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { goalService.linkTask(any(), any()) } returns AppResult.ok(Unit)
        coEvery { goalService.unlinkTask(any()) } returns AppResult.ok(Unit)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(withGoals: Boolean = true) = TaskViewModel(
        taskService = mockk<TaskService>(relaxed = true),
        tagService = mockk<TagService>(relaxed = true),
        clock = TestClock(1_000_000L),
        goalService = if (withGoals) goalService else null,
    )

    @Test
    fun `choosing a key result attaches the task to it`() = runTest {
        viewModel().setKeyResult("task-1", "kr-1")

        coVerify(exactly = 1) { goalService.linkTask("kr-1", "task-1") }
        coVerify(exactly = 0) { goalService.unlinkTask(any()) }
    }

    @Test
    fun `choosing none detaches the task`() = runTest {
        viewModel().setKeyResult("task-1", null)

        coVerify(exactly = 1) { goalService.unlinkTask("task-1") }
        coVerify(exactly = 0) { goalService.linkTask(any(), any()) }
    }

    @Test
    fun `without a goal service the row does nothing and does not crash`() = runTest {
        val vm = viewModel(withGoals = false)

        vm.setKeyResult("task-1", "kr-1")

        assertEquals(KeyResultChoices(), vm.keyResultChoices.value)
    }

    @Test
    fun `the choices come from the goal service`() = runTest {
        val choices = KeyResultChoices(keyResultByTask = mapOf("task-1" to "kr-1"))
        every { goalService.observeKeyResultChoices() } returns flowOf(choices)
        val vm = viewModel()
        backgroundScope.launch { vm.keyResultChoices.collect { } }
        advanceUntilIdle()

        assertEquals(choices, vm.keyResultChoices.value)
    }
}
