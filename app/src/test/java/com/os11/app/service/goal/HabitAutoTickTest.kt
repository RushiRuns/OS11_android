package com.os11.app.service.goal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.repository.CountsRepositoryImpl
import com.os11.app.data.repository.OkrRepositoryImpl
import com.os11.app.data.repository.TaskRepositoryImpl
import com.os11.app.data.sync.TrackedWriter
import com.os11.app.service.settings.SettingsService
import com.os11.app.service.task.TaskService
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.PeriodKind
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.time.TestClock
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Completing a task that is on a habit key result ticks today, through the real completion path and a real database.
 * The rules are the desktop's: only the task's own link, never un-ticks, and (our addition) only while the goal is
 * active.
 */
@RunWith(RobolectricTestRunner::class)
class HabitAutoTickTest {
    private lateinit var db: OS11Database
    private lateinit var tasks: TaskService
    private lateinit var goals: GoalService
    private val clock = TestClock(1_790_000_000_000L)
    private val today = "2026-10-15"
    private val workspace = DeterministicIds.defaultWorkspaceId()

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = OS11Database.buildInMemory(context)
        val ids = DefaultIdGenerator()
        DatabaseInitializer.seedDefaults(db, clock)
        val writer = TrackedWriter(db, DefaultHlcClock(clock, "d"), clock, ids)
        val undo = UndoManager()
        val okr = OkrRepositoryImpl(db)
        val settings = mockk<SettingsService>()
        coEvery { settings.calculateLogicalToday(any()) } returns today
        tasks = TaskService(
            taskRepository = TaskRepositoryImpl(db, writer, clock),
            countsRepository = CountsRepositoryImpl(db),
            undoManager = undo,
            clock = clock,
            idGenerator = ids,
            ioDispatcher = Dispatchers.Unconfined,
            habitAutoTick = HabitAutoTick(okr, settings, clock),
        )
        goals = GoalService(okr, undo, clock, ids, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun habitGoal(): Pair<String, String> {
        val goal = goals.createGoal("Fitness", PeriodKind.QUARTER, "2026-10-01", "2026-12-31").getOrThrow()
        val kr = goals.addKeyResult(goal, KeyResultEdit("Run", KeyResultKind.HABIT, null, 0.0, 3.0)).getOrThrow()
        return goal to kr
    }

    private suspend fun task(title: String, keyResult: String? = null): String {
        val id = tasks.createTask(title = title, workspaceId = workspace).getOrThrow().id
        if (keyResult != null) goals.linkTask(keyResult, id)
        return id
    }

    private suspend fun ticks(kr: String) = db.okrDao().getHabitLogsOf(kr).map { it.logDate }

    @Test
    fun completing_a_task_on_a_habit_ticks_today() = runBlocking {
        val (_, kr) = habitGoal()
        val id = task("Go for a run", kr)

        assertTrue(tasks.setCompleted(id, true).isOk)

        assertEquals(listOf(today), ticks(kr))
    }

    @Test
    fun completing_again_or_uncompleting_never_removes_or_duplicates_the_tick() = runBlocking {
        val (_, kr) = habitGoal()
        val id = task("Go for a run", kr)

        tasks.setCompleted(id, true)
        tasks.setCompleted(id, false)
        assertEquals("un-completing leaves the tick", listOf(today), ticks(kr))

        tasks.setCompleted(id, true)
        assertEquals("completing again does not duplicate it", listOf(today), ticks(kr))
    }

    @Test
    fun a_task_on_a_number_or_work_key_result_ticks_nothing() = runBlocking {
        val goal = goals.createGoal("Mixed", PeriodKind.QUARTER, "2026-10-01", "2026-12-31").getOrThrow()
        val work = goals.addKeyResult(goal, KeyResultEdit("Ship", KeyResultKind.WORK, null, 0.0, 0.0)).getOrThrow()
        val id = task("Ship it", work)

        tasks.setCompleted(id, true)

        assertTrue(db.okrDao().getAllHabitLogs().isEmpty())
    }

    @Test
    fun a_task_that_is_only_in_a_linked_project_does_not_tick() = runBlocking {
        val (_, kr) = habitGoal()
        db.projectDao().upsert(
            ProjectEntity(id = "p", workspaceId = workspace, name = "P", createdAt = "", updatedAt = ""),
        )
        goals.linkProject(kr, "p")
        val id = task("In project")
        db.taskDao().upsert(db.taskDao().getById(id)!!.copy(projectId = "p"))

        tasks.setCompleted(id, true)

        assertTrue(ticks(kr).isEmpty())
    }

    @Test
    fun a_paused_goal_is_not_ticked() = runBlocking {
        val (goal, kr) = habitGoal()
        val id = task("Go for a run", kr)
        goals.setGoalStatus(goal, ObjectiveStatus.PAUSED, "Paused")

        tasks.setCompleted(id, true)

        assertTrue(ticks(kr).isEmpty())
    }

    @Test
    fun completing_several_tasks_at_once_ticks_once_per_habit() = runBlocking {
        val (_, kr) = habitGoal()
        val a = task("Run", kr)
        val b = task("Stretch", kr)
        val other = task("Unrelated")

        assertTrue(tasks.bulkComplete(listOf(a, b, other), true).isOk)

        assertEquals(listOf(today), ticks(kr))
    }

    @Test
    fun a_failure_while_ticking_never_stops_the_task_from_completing() = runBlocking {
        val (_, kr) = habitGoal()
        val id = task("Go for a run", kr)
        val broken = mockk<SettingsService>()
        coEvery { broken.calculateLogicalToday(any()) } throws IllegalStateException("settings unavailable")
        val ids = DefaultIdGenerator()
        val service = TaskService(
            taskRepository = TaskRepositoryImpl(db, TrackedWriter(db, DefaultHlcClock(clock, "d"), clock, ids), clock),
            countsRepository = CountsRepositoryImpl(db),
            undoManager = UndoManager(),
            clock = clock,
            idGenerator = ids,
            ioDispatcher = Dispatchers.Unconfined,
            habitAutoTick = HabitAutoTick(OkrRepositoryImpl(db), broken, clock),
        )

        assertTrue(service.setCompleted(id, true).isOk)

        assertTrue(db.taskDao().getById(id)!!.isCompleted)
        assertTrue(ticks(kr).isEmpty())
    }
}
