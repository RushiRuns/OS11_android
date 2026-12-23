package com.os11.app.ui.features.task

import com.os11.app.service.goal.GoalService
import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.task.TaskService
import com.os11.domain.result.AppResult
import com.os11.domain.time.TestClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The bulk bar's "When" and "Goal" buttons: one change for every picked task, then picking ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelBulkWhenGoalTest {
    private val taskService: TaskService = mockk(relaxed = true)
    private val scheduling: TaskSchedulingService = mockk(relaxed = true)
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

    private fun viewModel(withGoals: Boolean = true, withScheduling: Boolean = true) = TaskViewModel(
        taskService = taskService,
        tagService = mockk<TagService>(relaxed = true),
        clock = TestClock(1_000_000L),
        taskSchedulingService = if (withScheduling) scheduling else null,
        goalService = if (withGoals) goalService else null,
    )

    private fun TaskViewModel.pick(vararg ids: String) = ids.forEach { toggleSelect(it) }

    @Test
    fun `a day is set for every picked task through the scheduling rules, and picking ends`() = runTest {
        val vm = viewModel()
        vm.pick("t1", "t2")

        vm.bulkSetDueDate("2026-10-20", "09:00")

        coVerify(exactly = 1) { scheduling.bulkSchedule(listOf("t1", "t2"), "2026-10-20", "09:00", null) }
        assertFalse(vm.isSelectionMode.value)
        assertTrue(vm.selectedTaskIds.value.isEmpty())
    }

    @Test
    fun `clearing the date takes it from every picked task`() = runTest {
        val vm = viewModel()
        vm.pick("t1", "t2")

        vm.bulkSetDueDate(null)

        coVerify(exactly = 1) { scheduling.bulkSchedule(listOf("t1", "t2"), null, null, null) }
    }

    @Test
    fun `Someday from the date sheet moves the tasks to Someday and sets no date called someday`() = runTest {
        val vm = viewModel()
        vm.pick("t1")

        vm.bulkSetDueDate("someday")

        coVerify(exactly = 1) { scheduling.bulkSchedule(listOf("t1"), null, null, "someday") }
        coVerify(exactly = 0) { taskService.bulkSetDueDate(any(), "someday", any()) }
    }

    @Test
    fun `a date with nothing picked does nothing`() = runTest {
        viewModel().bulkSetDueDate("2026-10-20")

        coVerify(exactly = 0) { scheduling.bulkSchedule(any(), any(), any(), any()) }
    }

    @Test
    fun `a key result is attached to every task given, and picking ends`() = runTest {
        val vm = viewModel()
        vm.pick("t1", "t2", "t3")

        vm.bulkSetKeyResult("kr-1")

        coVerify(exactly = 1) { goalService.linkTask("kr-1", "t1") }
        coVerify(exactly = 1) { goalService.linkTask("kr-1", "t2") }
        coVerify(exactly = 1) { goalService.linkTask("kr-1", "t3") }
        assertFalse(vm.isSelectionMode.value)
    }

    @Test
    fun `No key result detaches every task given`() = runTest {
        val vm = viewModel()
        vm.pick("t1", "t2")

        vm.bulkSetKeyResult(null)

        coVerify(exactly = 1) { goalService.unlinkTask("t1") }
        coVerify(exactly = 1) { goalService.unlinkTask("t2") }
        coVerify(exactly = 0) { goalService.linkTask(any(), any()) }
    }

    @Test
    fun `only the tasks the caller names change, so subtasks can be left out`() = runTest {
        val vm = viewModel()
        vm.pick("task", "subtask")

        vm.bulkSetKeyResult("kr-1", listOf("task"))

        coVerify(exactly = 1) { goalService.linkTask("kr-1", "task") }
        coVerify(exactly = 0) { goalService.linkTask("kr-1", "subtask") }
    }

    @Test
    fun `without a goal service a key result changes nothing and the picks stay`() = runTest {
        val vm = viewModel(withGoals = false)
        vm.pick("t1")

        vm.bulkSetKeyResult("kr-1")

        assertEquals(setOf("t1"), vm.selectedTaskIds.value)
        coVerify(exactly = 0) { goalService.linkTask(any(), any()) }
    }
}
