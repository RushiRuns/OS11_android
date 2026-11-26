package com.os11.app.service

import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.repository.TagRepository
import com.os11.app.data.repository.TaskRepository
import com.os11.app.service.reminder.ReminderService
import com.os11.app.service.task.TaskItem
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DeterministicIds
import com.os11.domain.time.TestClock
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/**
 * The computer builds the id of the next occurrence from its date too (SYNC.md, "Recurring tasks"), so both apps
 * must count from the same day. The desktop test `tests/domain/recurrence-local-date.test.ts` holds the same moments
 * and dates.
 */
class RecurringCompletionDateTest {

    private val taskRepository: TaskRepository = mockk(relaxed = true)
    private val tagRepository: TagRepository = mockk(relaxed = true)
    private val reminderService: ReminderService = mockk(relaxed = true)
    private val clock = TestClock()
    private val originalZone: TimeZone = TimeZone.getDefault()

    private val schedulingService = TaskSchedulingService(
        taskRepository = taskRepository,
        tagRepository = tagRepository,
        reminderService = reminderService,
        undoManager = UndoManager(),
        clock = clock,
        ioDispatcher = Dispatchers.Unconfined,
    )

    private val momentsOn25NovemberInIndia = listOf(
        "2026-11-24T20:30:00Z", // 02:00, still 24 November in UTC
        "2026-11-25T01:30:00Z", // 07:00
        "2026-11-25T18:00:00Z", // 23:30
    )

    private val rules = listOf(
        "RRULE:FREQ=DAILY" to "2026-11-26",
        "RRULE:FREQ=WEEKLY" to "2026-12-02",
        "RRULE:FREQ=WEEKLY;BYDAY=WE" to "2026-12-02",
    )

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
    }

    @After
    fun restore() {
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun `an after completion task repeats from the local date of completion`() = runTest {
        for (moment in momentsOn25NovemberInIndia) {
            for ((rule, expected) in rules) {
                val next = completeAt(moment, rule, basis = "after_completion", dueDate = "2026-11-20")

                assertEquals("$rule completed at $moment", expected, next.dueDate)
                assertEquals(DeterministicIds.recurringOccurrenceId(TASK_ID, expected), next.id)
            }
        }
    }

    @Test
    fun `a fixed task repeats from its due date at any time of day`() = runTest {
        for (moment in momentsOn25NovemberInIndia) {
            for ((rule, expected) in rules) {
                val next = completeAt(moment, rule, basis = "fixed", dueDate = "2026-11-25")

                assertEquals("$rule completed at $moment", expected, next.dueDate)
            }
        }
    }

    @Test
    fun `west of UTC the local date counts too`() = runTest {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

        // 23:30 on 25 November in New York, already 26 November in UTC.
        val next = completeAt("2026-11-26T04:30:00Z", "RRULE:FREQ=DAILY", "after_completion", "2026-11-20")

        assertEquals("2026-11-26", next.dueDate)
    }

    private suspend fun completeAt(moment: String, rule: String, basis: String, dueDate: String): TaskItem {
        clock.set(Instant.parse(moment).toEpochMilli())
        coEvery { taskRepository.getById(TASK_ID) } returns TaskEntity(
            id = TASK_ID,
            title = "Water the plants",
            workspaceId = "workspace-1",
            dueDate = dueDate,
            recurrenceRule = rule,
            recurrenceBasis = basis,
            createdAt = "2026-11-01T10:00:00.000Z",
            updatedAt = "2026-11-01T10:00:00.000Z",
        )
        coEvery { taskRepository.saveTask(any()) } answers { firstArg() }
        coEvery { tagRepository.getTagsForTasks(listOf(TASK_ID)) } returns emptyList()

        val next = schedulingService.completeRecurringTask(TASK_ID).getOrNull()
        assertNotNull("completion failed for $rule at $moment", next)
        return next!!
    }

    private companion object {
        const val TASK_ID = "task-rec"
    }
}
