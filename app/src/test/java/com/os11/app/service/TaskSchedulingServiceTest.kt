package com.os11.app.service

import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.repository.TagRepository
import com.os11.app.data.repository.TaskRepository
import com.os11.app.service.reminder.ReminderService
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DeterministicIds
import com.os11.domain.id.IdGenerator
import com.os11.domain.time.Clock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.UUID

class TaskSchedulingServiceTest {

    private val taskRepository: TaskRepository = mockk(relaxed = true)
    private val tagRepository: TagRepository = mockk(relaxed = true)
    private val reminderService: ReminderService = mockk(relaxed = true)
    private val undoManager = UndoManager()
    private val clock: Clock = mockk()
    private val idGenerator: IdGenerator = mockk()

    private lateinit var schedulingService: TaskSchedulingService

    @Before
    fun setup() {
        coEvery { clock.today() } returns "2026-10-11"
        coEvery { clock.localDate(any()) } returns "2026-10-11"
        coEvery { clock.nowIso() } returns "2026-10-11T10:00:00.000Z"
        coEvery { idGenerator.randomId() } returns "random-id-123"
        coEvery { idGenerator.deterministicId(any(), any()) } answers {
            DeterministicIds.uuidv5(firstArg<UUID>(), secondArg<String>()).toString()
        }

        schedulingService = TaskSchedulingService(
            taskRepository = taskRepository,
            tagRepository = tagRepository,
            reminderService = reminderService,
            undoManager = undoManager,
            clock = clock,
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    private fun sampleTask(
        id: String = "task-1",
        bucket: String? = null,
        dueDate: String? = null,
        recurrenceRule: String? = null,
    ) = TaskEntity(
        id = id,
        title = "Test Task",
        workspaceId = "workspace-1",
        bucket = bucket,
        dueDate = dueDate,
        recurrenceRule = recurrenceRule,
        createdAt = "2026-10-10T10:00:00.000Z",
        updatedAt = "2026-10-10T10:00:00.000Z",
    )

    @Test
    fun `scheduleDate clears bucket and sets due date`() = runTest {
        val task = sampleTask(bucket = "anytime")
        coEvery { taskRepository.getById("task-1") } returns task
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.scheduleDate("task-1", "2026-10-15")
        assertTrue(result.isOk)

        val saved = slot.captured
        assertNull(saved.bucket)
        assertEquals("2026-10-15", saved.dueDate)
        coVerify { reminderService.reconcileAlarms() }
    }

    @Test
    fun `setRecurrence on a task with no date saves the rule and invents no date`() = runTest {
        coEvery { taskRepository.getById("task-1") } returns sampleTask()
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.setRecurrence("task-1", "FREQ=DAILY")
        assertTrue(result.isOk)

        assertEquals("FREQ=DAILY", slot.captured.recurrenceRule)
        assertNull(slot.captured.dueDate)
        assertTrue(slot.captured.allDay)
    }

    @Test
    fun `a repeat with no time on a task in Someday keeps it there, as on the computer`() = runTest {
        coEvery { taskRepository.getById("task-1") } returns sampleTask(bucket = "someday")
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.setRepeatWithTime("task-1", "FREQ=WEEKLY", null)
        assertTrue(result.isOk)

        assertEquals("someday", slot.captured.bucket)
        assertNull(slot.captured.dueDate)
        assertEquals("FREQ=WEEKLY", slot.captured.recurrenceRule)
        assertTrue(slot.captured.allDay)
    }

    @Test
    fun `skipOccurrence on a repeat with no date counts from today and takes it out of Someday`() = runTest {
        val task = sampleTask(bucket = "someday", recurrenceRule = "FREQ=DAILY")
        coEvery { taskRepository.getById("task-1") } returns task
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.skipOccurrence("task-1")
        assertTrue(result.isOk)

        assertEquals("2026-10-12", slot.captured.dueDate)
        assertNull(slot.captured.bucket)
    }

    @Test
    fun `completeRecurringTask on a repeat with no date makes the next one from the day it was completed`() = runTest {
        val task = sampleTask(id = "task-rec", bucket = "anytime", recurrenceRule = "FREQ=DAILY")
        coEvery { taskRepository.getById("task-rec") } returns task
        val savedTasks = mutableListOf<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(savedTasks)) } answers { firstArg() }
        coEvery { tagRepository.getTagsForTasks(listOf("task-rec")) } returns emptyList()

        val result = schedulingService.completeRecurringTask("task-rec")
        assertTrue(result.isOk)

        assertEquals(2, savedTasks.size)
        assertTrue(savedTasks[0].isCompleted)
        val next = savedTasks[1]
        assertEquals("2026-10-12", next.dueDate)
        assertEquals(DeterministicIds.recurringOccurrenceId("task-rec", "2026-10-12"), next.id)
        assertNull(next.bucket)
    }

    @Test
    fun `moveToBucket clears due date and sets bucket`() = runTest {
        val task = sampleTask(dueDate = "2026-10-15", recurrenceRule = "FREQ=DAILY")
        coEvery { taskRepository.getById("task-1") } returns task
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.moveToBucket("task-1", "someday")
        assertTrue(result.isOk)

        val saved = slot.captured
        assertEquals("someday", saved.bucket)
        assertNull(saved.dueDate)
        assertNull(saved.recurrenceRule)
        coVerify { reminderService.reconcileAlarms() }
    }

    @Test
    fun `clearSchedule clears both bucket and due date`() = runTest {
        val task = sampleTask(dueDate = "2026-10-15")
        coEvery { taskRepository.getById("task-1") } returns task
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.clearSchedule("task-1")
        assertTrue(result.isOk)

        val saved = slot.captured
        assertNull(saved.bucket)
        assertNull(saved.dueDate)
    }

    @Test
    fun `setWaiting sets waiting_on and waiting_since`() = runTest {
        val task = sampleTask()
        coEvery { taskRepository.getById("task-1") } returns task
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.setWaiting("task-1", "Alice", "2026-10-20")
        assertTrue(result.isOk)

        val saved = slot.captured
        assertEquals("Alice", saved.waitingOn)
        assertEquals("2026-10-11", saved.waitingSince)
        assertEquals("2026-10-20", saved.followUpDate)
    }

    @Test
    fun `clearWaiting resets waiting fields`() = runTest {
        val task = sampleTask().copy(
            waitingOn = "Alice",
            waitingSince = "2026-10-01",
            followUpDate = "2026-10-15",
            followUpNotifiedOn = "2026-10-15",
        )
        coEvery { taskRepository.getById("task-1") } returns task
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.clearWaiting("task-1")
        assertTrue(result.isOk)

        val saved = slot.captured
        assertNull(saved.waitingOn)
        assertNull(saved.waitingSince)
        assertNull(saved.followUpDate)
        assertNull(saved.followUpNotifiedOn)
    }

    @Test
    fun `skipOccurrence advances due date for recurring task`() = runTest {
        val task = sampleTask(dueDate = "2026-10-11", recurrenceRule = "FREQ=DAILY;INTERVAL=2")
        coEvery { taskRepository.getById("task-1") } returns task
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        val result = schedulingService.skipOccurrence("task-1")
        assertTrue(result.isOk)
        assertEquals("2026-10-13", result.getOrNull())

        val saved = slot.captured
        assertEquals("2026-10-13", saved.dueDate)
    }

    @Test
    fun `completeRecurringTask marks current completed and spawns next with deterministic ID`() = runTest {
        val task = sampleTask(id = "task-rec", dueDate = "2026-10-11", recurrenceRule = "FREQ=DAILY")
        coEvery { taskRepository.getById("task-rec") } returns task
        val savedTasks = mutableListOf<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(savedTasks)) } answers { firstArg() }
        coEvery { tagRepository.getTagsForTasks(listOf("task-rec")) } returns emptyList()

        val result = schedulingService.completeRecurringTask("task-rec")
        assertTrue(result.isOk)

        assertEquals(2, savedTasks.size)
        val completedTask = savedTasks[0]
        val spawnedNext = savedTasks[1]

        assertTrue(completedTask.isCompleted)
        assertNotNull(completedTask.completedAt)

        assertEquals("2026-10-12", spawnedNext.dueDate)
        val expectedDeterministicId = DeterministicIds.recurringOccurrenceId("task-rec", "2026-10-12")
        assertEquals(expectedDeterministicId, spawnedNext.id)
        assertTrue(!spawnedNext.isCompleted)
        assertNull(spawnedNext.completedAt)
    }

    @Test
    fun `bulkSchedule gives every task the day, takes them out of their bucket and undoes all together`() = runTest {
        val inBucket = sampleTask(id = "t1", bucket = "anytime")
        val dated = sampleTask(id = "t2", dueDate = "2026-10-12")
        coEvery { taskRepository.getById("t1") } returns inBucket
        coEvery { taskRepository.getById("t2") } returns dated
        val saved = mutableListOf<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(saved)) } answers { firstArg() }

        val result = schedulingService.bulkSchedule(listOf("t1", "t2"), dueDate = "2026-10-20")
        assertTrue(result.isOk)

        assertEquals(listOf("t1", "t2"), saved.map { it.id })
        assertTrue(saved.all { it.dueDate == "2026-10-20" && it.bucket == null && it.allDay })
        coVerify(exactly = 1) { reminderService.reconcileAlarms() }
        assertEquals(1, undoManager.count())

        saved.clear()
        assertTrue(undoManager.undoLatest().isOk)

        val back = saved.associateBy { it.id }
        assertEquals("anytime", back.getValue("t1").bucket)
        assertNull(back.getValue("t1").dueDate)
        assertEquals("2026-10-12", back.getValue("t2").dueDate)
        assertNull(back.getValue("t2").bucket)
    }

    @Test
    fun `bulkSchedule with no date clears the date, bucket and repeat of every task`() = runTest {
        val repeating = sampleTask(id = "t1", dueDate = "2026-10-12", recurrenceRule = "FREQ=DAILY")
        val parked = sampleTask(id = "t2", bucket = "someday")
        coEvery { taskRepository.getById("t1") } returns repeating
        coEvery { taskRepository.getById("t2") } returns parked
        val saved = mutableListOf<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(saved)) } answers { firstArg() }

        assertTrue(schedulingService.bulkSchedule(listOf("t1", "t2"), dueDate = null).isOk)

        assertEquals(2, saved.size)
        assertTrue(saved.all { it.dueDate == null && it.bucket == null && it.recurrenceRule == null && it.allDay })
    }

    @Test
    fun `bulkSchedule to Someday moves every task there and takes their dates away`() = runTest {
        coEvery { taskRepository.getById("t1") } returns sampleTask(id = "t1", dueDate = "2026-10-12")
        coEvery { taskRepository.getById("t2") } returns sampleTask(id = "t2", bucket = "anytime")
        val saved = mutableListOf<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(saved)) } answers { firstArg() }

        assertTrue(schedulingService.bulkSchedule(listOf("t1", "t2"), dueDate = null, bucket = "someday").isOk)

        assertTrue(saved.all { it.bucket == "someday" && it.dueDate == null })
    }

    @Test
    fun `bulkSchedule keeps the time of a repeating task when only the day changes`() = runTest {
        val repeating = sampleTask(id = "t1", dueDate = "2026-10-12", recurrenceRule = "FREQ=DAILY")
            .copy(allDay = false, dueTime = "09:30")
        coEvery { taskRepository.getById("t1") } returns repeating
        val slot = slot<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(slot)) } answers { slot.captured }

        assertTrue(schedulingService.bulkSchedule(listOf("t1"), dueDate = "2026-10-20").isOk)

        assertEquals("2026-10-20", slot.captured.dueDate)
        assertEquals("09:30", slot.captured.dueTime)
        assertEquals(false, slot.captured.allDay)
    }

    @Test
    fun `bulkSchedule skips a task that is gone and still changes the others`() = runTest {
        coEvery { taskRepository.getById("gone") } returns null
        coEvery { taskRepository.getById("t2") } returns sampleTask(id = "t2")
        val saved = mutableListOf<TaskEntity>()
        coEvery { taskRepository.saveTask(capture(saved)) } answers { firstArg() }

        assertTrue(schedulingService.bulkSchedule(listOf("gone", "t2"), dueDate = "2026-10-20").isOk)

        assertEquals(listOf("t2"), saved.map { it.id })
    }

    @Test
    fun `bulkSchedule saves nothing for an unknown bucket or no tasks`() = runTest {
        coEvery { taskRepository.getById("t1") } returns sampleTask(id = "t1")

        assertTrue(schedulingService.bulkSchedule(listOf("t1"), dueDate = null, bucket = "never").isErr)
        assertTrue(schedulingService.bulkSchedule(emptyList(), dueDate = "2026-10-20").isErr)

        coVerify(exactly = 0) { taskRepository.saveTask(any()) }
    }
}
