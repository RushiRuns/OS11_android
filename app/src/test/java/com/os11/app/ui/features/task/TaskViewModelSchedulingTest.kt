package com.os11.app.ui.features.task

import com.os11.app.service.pomodoro.PomodoroService
import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskSchedulingService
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
import java.time.Instant

/** The scheduling actions in the long-press sheet go through the services that own the rules. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelSchedulingTest {

    private val taskService: TaskService = mockk(relaxed = true)
    private val tagService: TagService = mockk(relaxed = true)
    private val schedulingService: TaskSchedulingService = mockk(relaxed = true)
    private val pomodoroService: PomodoroService = mockk(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: TaskViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        // 2026-11-10 12:00 UTC: the logical "today" is 2026-11-10.
        viewModel = TaskViewModel(
            taskService = taskService,
            tagService = tagService,
            clock = TestClock(Instant.parse("2026-11-10T12:00:00Z").toEpochMilli()),
            taskSchedulingService = schedulingService,
            pomodoroService = pomodoroService,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `adding to My Day and removing from it go through TaskService`() = runTest(testDispatcher) {
        viewModel.setInMyDay("t1", true)
        viewModel.setInMyDay("t2", false)
        advanceUntilIdle()

        coVerify(exactly = 1) { taskService.addToMyDay("t1", "2026-11-10") }
        coVerify(exactly = 1) { taskService.removeFromMyDay("t2") }
    }

    @Test
    fun `waiting for a person with no follow-up has no date`() = runTest(testDispatcher) {
        viewModel.setWaiting("t1", "  Priya ", null)
        advanceUntilIdle()

        coVerify(exactly = 1) { schedulingService.setWaiting("t1", "Priya", null) }
    }

    @Test
    fun `a follow-up in days is counted from the logical today`() = runTest(testDispatcher) {
        viewModel.setWaiting("t1", "Priya", 3)
        advanceUntilIdle()

        coVerify(exactly = 1) { schedulingService.setWaiting("t1", "Priya", "2026-11-13") }
    }

    @Test
    fun `waiting for nobody is ignored`() = runTest(testDispatcher) {
        viewModel.setWaiting("t1", "   ", 1)
        advanceUntilIdle()

        coVerify(exactly = 0) { schedulingService.setWaiting(any(), any(), any()) }
    }

    @Test
    fun `clearing waiting and moving to a bucket go through the scheduling service`() = runTest(testDispatcher) {
        viewModel.clearWaiting("t1")
        viewModel.moveToBucket("t2", "someday")
        advanceUntilIdle()

        coVerify(exactly = 1) { schedulingService.clearWaiting("t1") }
        coVerify(exactly = 1) { schedulingService.moveToBucket("t2", "someday") }
    }

    @Test
    fun `starting a pomodoro links the session to the task`() = runTest(testDispatcher) {
        viewModel.startPomodoro(TaskUiModel(id = "t1", title = "Write the report"))
        advanceUntilIdle()

        coVerify(exactly = 1) { pomodoroService.startSession(any(), "t1", "Write the report", any()) }
    }
}
