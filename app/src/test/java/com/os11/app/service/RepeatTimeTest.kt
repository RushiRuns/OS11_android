package com.os11.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.repository.CountsRepositoryImpl
import com.os11.app.data.repository.SettingsRepositoryImpl
import com.os11.app.data.repository.TaskRepositoryImpl
import com.os11.app.data.sync.TrackedWriter
import com.os11.app.platform.alarms.AlarmScheduler
import com.os11.app.platform.notifications.NotificationPlatformDispatcher
import com.os11.app.service.reminder.RepeatAlertService
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.task.TaskService
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.time.TestClock
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/**
 * A repeating task with a time stays out of the lists until then and reminds once (SYNC.md, "Repeating tasks with
 * a time"), and a task due today is in My Day unless that switch is off.
 */
@RunWith(RobolectricTestRunner::class)
class RepeatTimeTest {

    private val originalZone: TimeZone = TimeZone.getDefault()
    private val clock = TestClock()
    private val idGenerator = DefaultIdGenerator()
    private val alarmScheduler: AlarmScheduler = mockk(relaxed = true)
    private val notifications: NotificationPlatformDispatcher = mockk(relaxed = true)

    private lateinit var db: OS11Database
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var settingsRepository: SettingsRepositoryImpl
    private lateinit var taskService: TaskService
    private lateinit var schedulingService: TaskSchedulingService
    private lateinit var repeatAlerts: RepeatAlertService

    @Before
    fun setup() = runBlocking {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        setNow(TODAY, "12:00")

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = OS11Database.buildInMemory(context)
        val trackedWriter = TrackedWriter(db, DefaultHlcClock(clock, "repeat-time-device"), clock, idGenerator)
        DatabaseInitializer.seedDefaults(db, clock)

        taskRepository = TaskRepositoryImpl(db, trackedWriter, clock)
        settingsRepository = SettingsRepositoryImpl(db, trackedWriter)
        schedulingService = TaskSchedulingService(
            taskRepository = taskRepository,
            tagRepository = mockk(relaxed = true),
            reminderService = mockk(relaxed = true),
            undoManager = UndoManager(),
            clock = clock,
            ioDispatcher = Dispatchers.Unconfined,
        )
        taskService = TaskService(
            taskRepository = taskRepository,
            countsRepository = CountsRepositoryImpl(db),
            undoManager = UndoManager(),
            clock = clock,
            idGenerator = idGenerator,
            ioDispatcher = Dispatchers.Unconfined,
            taskSchedulingService = schedulingService,
        )
        repeatAlerts = RepeatAlertService(
            taskRepository = taskRepository,
            settingsRepository = settingsRepository,
            alarmScheduler = alarmScheduler,
            notificationPlatformDispatcher = notifications,
            notificationService = mockk(relaxed = true),
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        db.close()
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun `a task due today is in My Day, and not offered as a suggestion`() = runBlocking {
        save(task("due-today", dueDate = TODAY))
        save(task("due-tomorrow", dueDate = TOMORROW))

        assertEquals(listOf("due-today"), myDay())
        assertEquals(emptyList<String>(), taskService.observeMyDaySuggestions(TODAY).first().map { it.id })
        assertEquals(1, taskService.observeBrowseCounts(TODAY).first().myDayCount)
    }

    @Test
    fun `with the switch off a task due today is only a suggestion`() = runBlocking {
        save(task("due-today", dueDate = TODAY))
        settingsRepository.save("show_due_today_in_my_day", "false")

        assertEquals(emptyList<String>(), myDay())
        assertEquals(listOf("due-today"), taskService.observeMyDaySuggestions(TODAY).first().map { it.id })
        assertEquals(0, taskService.observeBrowseCounts(TODAY).first().myDayCount)
    }

    @Test
    fun `a repeating task appears at its time, even with the switch off`() = runBlocking {
        settingsRepository.save("show_due_today_in_my_day", "false")
        save(repeating("plants", "19:00"))

        assertEquals(emptyList<String>(), myDay())
        assertEquals(0, taskService.observeBrowseCounts(TODAY).first().myDayCount)
        assertEquals(listOf("plants"), taskService.observePlannedTasks().first().map { it.id })

        setNow(TODAY, "19:00")

        assertEquals(listOf("plants"), myDay())
        assertEquals(1, taskService.observeBrowseCounts(TODAY).first().myDayCount)
    }

    @Test
    fun `it reminds once, when its time comes`() = runBlocking {
        save(repeating("plants", "19:00"))
        repeatAlerts.reconcile()
        verifyReminders(0)
        verify { alarmScheduler.scheduleRepeatAlarm(millis(TODAY, "19:00")) }

        setNow(TODAY, "19:00")
        repeatAlerts.reconcile()
        repeatAlerts.reconcile()

        verifyReminders(1)
    }

    @Test
    fun `a time that had already passed when it was set does not remind`() = runBlocking {
        save(repeating("other", "23:00"))
        repeatAlerts.reconcile()

        setNow(TODAY, "20:00")
        save(repeating("plants", "19:00"))
        repeatAlerts.reconcile()

        verifyReminders(0)
    }

    @Test
    fun `the Repeat sheet saves the time with the rule, and a new date keeps it`() = runBlocking {
        save(task("plants", dueDate = TODAY))

        schedulingService.setRepeatWithTime("plants", "FREQ=DAILY", "19:00")
        val timed = taskRepository.getById("plants")!!
        assertEquals("19:00", timed.dueTime)
        assertEquals(false, timed.allDay)

        schedulingService.setRepeatWithTime("plants", "FREQ=DAILY", null)
        val untimed = taskRepository.getById("plants")!!
        assertEquals(null, untimed.dueTime)
        assertEquals(true, untimed.allDay)
    }

    @Test
    fun `a time on a repeat with no date picks the first day and takes it out of Someday`() = runBlocking {
        save(task("idea", dueDate = TODAY).copy(dueDate = null, bucket = "someday"))

        // It is 12:00: 19:00 is still ahead today, 09:00 is not
        schedulingService.setRepeatWithTime("idea", "FREQ=DAILY", "19:00")
        val ahead = taskRepository.getById("idea")!!
        assertEquals(TODAY, ahead.dueDate)
        assertEquals(null, ahead.bucket)
        assertEquals("19:00", ahead.dueTime)
        assertEquals(false, ahead.allDay)

        save(ahead.copy(dueDate = null, dueTime = null, allDay = true, bucket = "someday"))
        schedulingService.setRepeatWithTime("idea", "FREQ=DAILY", "09:00")
        assertEquals(TOMORROW, taskRepository.getById("idea")!!.dueDate)
    }

    @Test
    fun `completing a repeat with no date makes tomorrow's copy`() = runBlocking {
        save(task("idea", dueDate = TODAY).copy(dueDate = null, recurrenceRule = "FREQ=DAILY"))

        taskService.setCompleted("idea", true)

        assertEquals(true, taskRepository.getById("idea")!!.isCompleted)
        val next = taskRepository.getById(DeterministicIds.recurringOccurrenceId("idea", TOMORROW))!!
        assertEquals(TOMORROW, next.dueDate)
        assertEquals(false, next.isCompleted)
    }

    private suspend fun myDay(): List<String> = taskService.observeMyDayTasks(TODAY).first().map { it.id }

    private fun verifyReminders(times: Int) = verify(exactly = times) {
        notifications.postNotification(any(), any(), "Task plants", any(), "plants")
    }

    private suspend fun save(task: TaskEntity) {
        taskRepository.saveTask(task)
    }

    private fun repeating(id: String, time: String) =
        task(id, dueDate = TODAY).copy(recurrenceRule = "FREQ=DAILY", dueTime = time, allDay = false)

    private fun task(id: String, dueDate: String) = TaskEntity(
        id = id,
        title = "Task $id",
        workspaceId = DeterministicIds.defaultWorkspaceId(),
        dueDate = dueDate,
        createdAt = clock.nowIso(),
        updatedAt = clock.nowIso(),
    )

    private fun millis(date: String, time: String): Long =
        LocalDateTime.parse("${date}T$time").atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun setNow(date: String, time: String) = clock.set(millis(date, time))

    private companion object {
        const val TODAY = "2026-12-11"
        const val TOMORROW = "2026-12-12"
    }
}
