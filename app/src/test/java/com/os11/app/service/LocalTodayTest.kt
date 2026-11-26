package com.os11.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.PomodoroSessionEntity
import com.os11.app.data.repository.CountsRepositoryImpl
import com.os11.app.data.repository.DashboardRepositoryImpl
import com.os11.app.data.repository.PomodoroRepositoryImpl
import com.os11.app.data.repository.TaskRepositoryImpl
import com.os11.app.data.sync.TrackedWriter
import com.os11.app.service.dashboard.DashboardService
import com.os11.app.service.dashboard.DateRangeOption
import com.os11.app.service.pomodoro.PomodoroService
import com.os11.app.service.task.TaskSchedulingService
import com.os11.app.service.task.TaskService
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.time.TestClock
import io.mockk.mockk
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
 * "Today" is the date on the phone's own clock, as on the computer. In India (UTC+5:30) a date taken from UTC is
 * still yesterday for the first hours of the morning.
 */
@RunWith(RobolectricTestRunner::class)
class LocalTodayTest {

    private val originalZone: TimeZone = TimeZone.getDefault()
    private val clock = TestClock()
    private val idGenerator = DefaultIdGenerator()

    private lateinit var db: OS11Database
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var pomodoroRepository: PomodoroRepositoryImpl
    private lateinit var taskService: TaskService
    private lateinit var schedulingService: TaskSchedulingService
    private lateinit var pomodoroService: PomodoroService
    private lateinit var dashboardService: DashboardService

    @Before
    fun setup() = runBlocking {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        setNow(TODAY, "02:00")

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = OS11Database.buildInMemory(context)
        val trackedWriter = TrackedWriter(db, DefaultHlcClock(clock, "local-today-device"), clock, idGenerator)
        DatabaseInitializer.seedDefaults(db, clock)

        taskRepository = TaskRepositoryImpl(db, trackedWriter, clock)
        pomodoroRepository = PomodoroRepositoryImpl(db, trackedWriter)
        taskService = TaskService(
            taskRepository = taskRepository,
            countsRepository = CountsRepositoryImpl(db),
            undoManager = UndoManager(),
            clock = clock,
            idGenerator = idGenerator,
            ioDispatcher = Dispatchers.Unconfined,
        )
        schedulingService = TaskSchedulingService(
            taskRepository = taskRepository,
            tagRepository = mockk(relaxed = true),
            reminderService = mockk(relaxed = true),
            undoManager = UndoManager(),
            clock = clock,
            ioDispatcher = Dispatchers.Unconfined,
        )
        pomodoroService = PomodoroService(
            context = context,
            pomodoroRepository = pomodoroRepository,
            taskRepository = taskRepository,
            settingsRepository = mockk(relaxed = true),
            notificationRepository = mockk(relaxed = true),
            alarmScheduler = mockk(relaxed = true),
            notificationDispatcher = mockk(relaxed = true),
            clock = clock,
            idGenerator = idGenerator,
            ioDispatcher = Dispatchers.Unconfined,
        )
        dashboardService = DashboardService(DashboardRepositoryImpl(db), clock, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun `a task added to My Day in the early morning is in today's My Day`() = runBlocking {
        for (time in listOf("02:00", "07:00", "23:30")) {
            setNow(TODAY, time)
            val id = createTask("Added at $time")

            taskService.addToMyDay(id)

            assertEquals("added at $time", TODAY, taskRepository.getById(id)?.myDayDate)
            assertEquals(true, taskService.observeMyDaySlim().first().any { it.id == id })
        }
    }

    @Test
    fun `a task marked waiting just after midnight waits since today`() = runBlocking {
        val id = createTask("Quote from Alice")

        schedulingService.setWaiting(id, "Alice")

        assertEquals(TODAY, taskRepository.getById(id)?.waitingSince)
    }

    @Test
    fun `today's focus sessions start at local midnight`() = runBlocking {
        saveFocusSession("yesterday", india(YESTERDAY, "23:00"))
        saveFocusSession("today", india(TODAY, "01:00"))

        for (time in listOf("02:00", "10:00")) {
            setNow(TODAY, time)

            assertEquals("at $time", 1, pomodoroService.observeTodayCompletedSessions().first())
            assertEquals("at $time", 25, pomodoroService.observeTodayFocusMinutes().first())
        }
    }

    @Test
    fun `the dashboard counts a completion on the local day it happened`() = runBlocking {
        complete(createTask("Late last night"), india(YESTERDAY, "23:00"))
        complete(createTask("After midnight"), india(TODAY, "01:00"))
        complete(createTask("First day of the week shown"), india("2026-11-19", "00:30"))

        for (time in listOf("02:00", "10:00")) {
            setNow(TODAY, time)

            val trend = dashboardService.observeDashboardData(DateRangeOption.SevenDays).first().dailyTrend
            val counts = trend.associate { it.date to it.count }

            assertEquals("at $time", TODAY, trend.last().date)
            assertEquals("at $time", 1, counts[TODAY])
            assertEquals("at $time", 1, counts[YESTERDAY])
            assertEquals("at $time", 1, counts["2026-11-19"])
        }
    }

    private fun india(day: String, time: String): String =
        LocalDateTime.parse("${day}T$time").atZone(ZoneId.of("Asia/Kolkata")).toInstant().toString()

    private fun setNow(day: String, time: String) {
        clock.set(LocalDateTime.parse("${day}T$time").atZone(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli())
    }

    private suspend fun createTask(title: String): String = taskService
        .createTask(title = title, workspaceId = DeterministicIds.defaultWorkspaceId())
        .getOrThrow()
        .id

    private suspend fun complete(taskId: String, at: String) {
        val task = taskRepository.getById(taskId)!!
        taskRepository.saveTask(task.copy(isCompleted = true, completedAt = at))
    }

    private suspend fun saveFocusSession(id: String, startedAt: String) {
        pomodoroRepository.save(
            PomodoroSessionEntity(
                id = id,
                type = "work",
                durationSeconds = 25 * 60,
                startedAt = startedAt,
                wasCompleted = true,
                createdAt = startedAt,
            ),
        )
    }

    private companion object {
        const val YESTERDAY = "2026-11-24"
        const val TODAY = "2026-11-25"
    }
}
