package com.os11.app.ui.features.task

import com.os11.app.service.reminder.ReminderItem
import com.os11.app.service.reminder.ReminderService
import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskService
import com.os11.domain.time.TestClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** The task sheet's reminders section is wired to ReminderService through the shared ViewModel. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelReminderTest {

    private val taskService: TaskService = mockk(relaxed = true)
    private val tagService: TagService = mockk(relaxed = true)
    private val reminderService: ReminderService = mockk(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()
    private val kolkata = ZoneId.of("Asia/Kolkata")

    // 2026-11-10 12:00 in Kolkata.
    private val clock = TestClock(Instant.parse("2026-11-10T06:30:00Z").toEpochMilli())
    private lateinit var viewModel: TaskViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        viewModel = TaskViewModel(
            taskService = taskService,
            tagService = tagService,
            clock = clock,
            reminderService = reminderService,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `opening a task shows its reminders`() = runTest(testDispatcher) {
        every { reminderService.observeItemsByTask("t1") } returns flowOf(
            listOf(ReminderItem(id = "r1", taskId = "t1", remindAt = "2026-11-12T09:45:00Z")),
        )

        viewModel.openDetail("t1")
        advanceUntilIdle()

        assertEquals(listOf("r1"), viewModel.detailReminders.value.map { it.id })
    }

    @Test
    fun `closing the sheet clears the reminders`() = runTest(testDispatcher) {
        every { reminderService.observeItemsByTask("t1") } returns flowOf(
            listOf(ReminderItem(id = "r1", taskId = "t1", remindAt = "2026-11-12T09:45:00Z")),
        )
        viewModel.openDetail("t1")
        advanceUntilIdle()

        viewModel.closeDetail()

        assertEquals(emptyList<String>(), viewModel.detailReminders.value.map { it.id })
    }

    @Test
    fun `adding in one hour stores the instant an hour from the clock`() = runTest(testDispatcher) {
        viewModel.addReminder("t1", ReminderChoice.InOneHour, kolkata)
        advanceUntilIdle()

        coVerify(exactly = 1) { reminderService.createReminder("t1", "2026-11-10T07:30:00Z") }
    }

    @Test
    fun `adding a picked date and time stores it in UTC`() = runTest(testDispatcher) {
        viewModel.addReminder("t1", ReminderChoice.At("2026-11-12", "15:15"), kolkata)
        advanceUntilIdle()

        coVerify(exactly = 1) { reminderService.createReminder("t1", "2026-11-12T09:45:00Z") }
    }

    @Test
    fun `a time in the past is not stored`() = runTest(testDispatcher) {
        viewModel.addReminder("t1", ReminderChoice.At("2026-11-10", "09:00"), kolkata)
        advanceUntilIdle()

        coVerify(exactly = 0) { reminderService.createReminder(any(), any()) }
    }

    @Test
    fun `deleting a reminder calls the service`() = runTest(testDispatcher) {
        coEvery { reminderService.deleteReminder("r1") } returns com.os11.domain.result.AppResult.ok(Unit)

        viewModel.deleteReminder("r1")
        advanceUntilIdle()

        coVerify(exactly = 1) { reminderService.deleteReminder("r1") }
    }
}
