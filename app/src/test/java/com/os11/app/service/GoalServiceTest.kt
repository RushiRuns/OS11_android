package com.os11.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.repository.OkrRepositoryImpl
import com.os11.app.service.goal.CheckInEntry
import com.os11.app.service.goal.GoalEdit
import com.os11.app.service.goal.GoalService
import com.os11.app.service.goal.KeyResultEdit
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.KeyResultStatus
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveListState
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.OkrDates
import com.os11.domain.logic.okr.PeriodKind
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import com.os11.domain.time.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The goals service against a real in-memory database, so foreign keys, cascades, `@Transaction` methods and Undo are
 * the real thing and not mocks. The numbers themselves are covered by the shared vectors in `:domain`.
 */
private const val DATE_LENGTH = 10

@RunWith(RobolectricTestRunner::class)
@Suppress("LargeClass")
class GoalServiceTest {
    private lateinit var db: OS11Database
    private lateinit var service: GoalService
    private lateinit var undo: UndoManager
    private val clock = TestClock(1_790_000_000_000L)
    private val workspaceId = DeterministicIds.defaultWorkspaceId()
    private val today = "2026-10-15"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = OS11Database.buildInMemory(context)
        undo = UndoManager()
        service = GoalService(OkrRepositoryImpl(db), undo, clock, DefaultIdGenerator(), Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun newGoal(title: String = "Launch v1"): String =
        service.createGoal(title, PeriodKind.QUARTER, "2026-10-01", "2026-12-31").getOrThrow()

    private suspend fun addKr(goalId: String, edit: KeyResultEdit): String =
        service.addKeyResult(goalId, edit).getOrThrow()

    private suspend fun metric(goalId: String, start: Double = 0.0, target: Double = 100.0) =
        addKr(goalId, KeyResultEdit("Revenue", KeyResultKind.METRIC, "$", start, target))

    private suspend fun goal(id: String, day: String = today): ObjectiveItem =
        service.observeGoals(flowOf(day)).first().first { it.id == id }

    private suspend fun task(id: String, done: Boolean = false, project: String? = null) {
        db.taskDao().upsert(
            TaskEntity(
                id = id,
                title = "Task $id",
                workspaceId = workspaceId,
                projectId = project,
                isCompleted = done,
                createdAt = clock.nowIso(),
                updatedAt = clock.nowIso(),
            ),
        )
    }

    private suspend fun project(id: String, status: String = "active") {
        db.projectDao().upsert(
            ProjectEntity(
                id = id,
                workspaceId = workspaceId,
                name = "Project $id",
                status = status,
                createdAt = clock.nowIso(),
                updatedAt = clock.nowIso(),
            ),
        )
    }

    // --- creating and validating ---

    @Test
    fun a_new_goal_checks_in_weekly_and_is_active() = runBlocking {
        val item = goal(newGoal())

        assertEquals(ObjectiveCadence.WEEKLY, item.cadence)
        assertEquals(ObjectiveStatus.ACTIVE, item.status)
        assertEquals("Q4 2026", item.quarterLabel)
        assertEquals(0, item.progress)
        assertTrue(item.keyResults.isEmpty())
    }

    @Test
    fun a_goal_needs_a_title_and_an_end_date_on_or_after_the_start() = runBlocking {
        val blank = service.createGoal("   ", PeriodKind.CUSTOM, "2026-10-01", "2026-10-31")
        assertEquals("Goal title is required.", ((blank as AppResult.Err).error as AppError.Validation).reason)

        val backwards = service.createGoal("Ship", PeriodKind.CUSTOM, "2026-10-31", "2026-10-01")
        assertEquals(
            "End date must be on or after the start date.",
            ((backwards as AppResult.Err).error as AppError.Validation).reason,
        )
        assertTrue(db.okrDao().getObjectives().isEmpty())
    }

    @Test
    fun key_result_rules_match_the_desktop() = runBlocking {
        val id = newGoal()
        val same = service.addKeyResult(id, KeyResultEdit("X", KeyResultKind.METRIC, null, 5.0, 5.0))
        assertTrue(same.isErr)
        val habit = service.addKeyResult(id, KeyResultEdit("H", KeyResultKind.HABIT, null, 0.0, 8.0))
        assertTrue(habit.isErr)
        val untitled = service.addKeyResult(id, KeyResultEdit(" ", KeyResultKind.WORK, null, 0.0, 0.0))
        assertTrue(untitled.isErr)
        assertTrue(service.addKeyResult(id, KeyResultEdit("Done", KeyResultKind.WORK, null, 0.0, 0.0)).isOk)
    }

    @Test
    fun editing_a_goal_changes_its_fields_and_keeps_its_key_results() = runBlocking {
        val id = newGoal()
        metric(id)

        val result = service.updateGoal(
            id,
            GoalEdit(
                "Launch v2",
                "Why it matters",
                null,
                PeriodKind.CUSTOM,
                "2026-11-01",
                "2026-11-30",
                ObjectiveCadence.DAILY,
            ),
        )

        assertTrue(result.isOk)
        val item = goal(id)
        assertEquals("Launch v2", item.title)
        assertEquals("Why it matters", item.notes)
        assertEquals(ObjectiveCadence.DAILY, item.cadence)
        assertNull(item.quarterLabel)
        assertEquals(1, item.keyResults.size)
    }

    // --- progress, check-ins, undo ---

    @Test
    fun a_check_in_moves_the_metric_and_the_goal_and_records_history() = runBlocking {
        val id = newGoal()
        val kr = metric(id)

        service.recordCheckIns(listOf(CheckInEntry(kr, 60.0, KeyResultStatus.AT_RISK, "slow month")), today)

        val item = goal(id)
        val krItem = item.keyResults.single()
        assertEquals(60, krItem.progress)
        assertEquals(60, item.progress)
        assertEquals(KeyResultStatus.AT_RISK, item.health)
        assertEquals(60.0, krItem.currentValue, 0.0)
        assertEquals("slow month", krItem.lastCheckIn?.note)
        assertEquals(today, krItem.lastCheckIn?.checkedInOn)
    }

    @Test
    fun a_check_in_of_a_work_or_habit_key_result_stores_no_number() = runBlocking {
        val id = newGoal()
        val work = addKr(id, KeyResultEdit("Redesign", KeyResultKind.WORK, null, 0.0, 0.0))
        val habit = addKr(id, KeyResultEdit("Run", KeyResultKind.HABIT, null, 0.0, 3.0))

        service.recordCheckIns(
            listOf(
                CheckInEntry(work, 0.0, KeyResultStatus.ON_TRACK, null),
                CheckInEntry(habit, 0.0, KeyResultStatus.ON_TRACK, null),
            ),
            today,
        )

        val checkIns = db.okrDao().getAllCheckIns()
        assertEquals(2, checkIns.size)
        assertTrue("work and habit check-ins must have no value", checkIns.all { it.value == null })
    }

    @Test
    fun undoing_a_check_in_puts_the_figure_status_and_history_back() = runBlocking {
        val id = newGoal()
        val kr = metric(id)
        service.recordCheckIns(listOf(CheckInEntry(kr, 20.0, KeyResultStatus.ON_TRACK, null)), "2026-10-08")
        service.recordCheckIns(listOf(CheckInEntry(kr, 90.0, KeyResultStatus.OFF_TRACK, "oops")), today)

        assertTrue(undo.undoLatest().isOk)

        val krItem = goal(id).keyResults.single()
        assertEquals(20.0, krItem.currentValue, 0.0)
        assertEquals(KeyResultStatus.ON_TRACK, krItem.status)
        assertEquals(1, db.okrDao().getAllCheckIns().size)
    }

    @Test
    fun a_goal_is_due_when_the_cadence_has_passed_since_the_last_check_in() = runBlocking {
        val id = newGoal()
        val kr = metric(id)
        service.recordCheckIns(listOf(CheckInEntry(kr, 10.0, KeyResultStatus.ON_TRACK, null)), "2026-10-01")

        assertNull(goal(id, "2026-10-07").state)
        assertEquals(ObjectiveListState.DUE, goal(id, "2026-10-08").state)
        val overdue = goal(id, "2026-10-10")
        assertEquals(ObjectiveListState.OVERDUE, overdue.state)
        assertEquals(2, overdue.due.daysOverdue)
    }

    @Test
    fun a_goal_made_today_in_a_period_that_began_earlier_is_not_overdue_until_a_cadence_has_passed() = runBlocking {
        // The goal is created "now" (the test clock) but its period began weeks before: the first check-in is a week
        // from the day it was made, not from the period start (which would make it overdue the moment it exists).
        val madeOn = clock.nowIso().take(DATE_LENGTH)
        val id = service.createGoal("Late start", PeriodKind.CUSTOM, "2026-08-01", "2026-12-31").getOrThrow()
        metric(id)
        val dueOn = OkrDates.addDays(madeOn, 7)

        // (It may still be "behind pace": that is a different warning from a missed check-in.)
        val atCreation = goal(id, madeOn)
        assertFalse(atCreation.due.isDue)
        assertFalse(atCreation.due.isOverdue)
        assertEquals(dueOn, atCreation.due.dueDate)
        assertEquals(ObjectiveListState.DUE, goal(id, dueOn).state)
        val late = goal(id, OkrDates.addDays(dueOn, 2))
        assertEquals(ObjectiveListState.OVERDUE, late.state)
        assertEquals(2, late.due.daysOverdue)
    }

    // --- habits ---

    @Test
    fun ticking_a_habit_day_toggles_and_counts_the_week() = runBlocking {
        val id = newGoal()
        val habit = addKr(id, KeyResultEdit("Run", KeyResultKind.HABIT, null, 0.0, 3.0))

        assertEquals(true, service.toggleHabit(habit, today).getOrThrow())
        assertEquals(true, service.toggleHabit(habit, "2026-10-14").getOrThrow())
        var stats = goal(id).keyResults.single().habit!!
        assertEquals(2, stats.weekCount)
        assertTrue(stats.recentDays.last())

        assertEquals(false, service.toggleHabit(habit, today).getOrThrow())
        stats = goal(id).keyResults.single().habit!!
        assertEquals(1, stats.weekCount)
        assertFalse(stats.recentDays.last())
    }

    @Test
    fun only_a_habit_can_be_ticked() = runBlocking {
        val id = newGoal()
        val kr = metric(id)
        assertTrue(service.toggleHabit(kr, today).isErr)
    }

    // --- work attached to a key result ---

    @Test
    fun a_work_key_result_follows_its_tasks_and_projects() = runBlocking {
        val id = newGoal()
        val kr = addKr(id, KeyResultEdit("Redesign", KeyResultKind.WORK, null, 0.0, 0.0))
        project("p1")
        task("direct", done = true)
        task("in-project-done", done = true, project = "p1")
        task("in-project-open", project = "p1")
        service.linkTask(kr, "direct")
        service.linkProject(kr, "p1")

        val krItem = goal(id).keyResults.single()
        assertEquals(3, krItem.workTotal)
        assertEquals(2, krItem.workDone)
        assertEquals(67, krItem.progress)
        assertEquals(listOf("direct"), krItem.linkedTasks.map { it.id })
        assertEquals(listOf("p1"), krItem.linkedProjects.map { it.id })
    }

    @Test
    fun completing_a_linked_task_moves_the_progress() = runBlocking {
        val id = newGoal()
        val kr = addKr(id, KeyResultEdit("Redesign", KeyResultKind.WORK, null, 0.0, 0.0))
        task("a")
        task("b")
        service.linkTask(kr, "a")
        service.linkTask(kr, "b")
        assertEquals(0, goal(id).progress)

        db.taskDao().upsert(db.taskDao().getById("a")!!.copy(isCompleted = true))

        assertEquals(50, goal(id).progress)
    }

    @Test
    fun linking_a_task_to_another_key_result_moves_it() = runBlocking {
        val id = newGoal()
        val first = addKr(id, KeyResultEdit("One", KeyResultKind.WORK, null, 0.0, 0.0))
        val second = addKr(id, KeyResultEdit("Two", KeyResultKind.WORK, null, 0.0, 0.0))
        task("t")

        service.linkTask(first, "t")
        service.linkTask(second, "t")

        assertEquals(second, db.taskDao().getById("t")!!.keyResultId)
        assertEquals(0, goal(id).keyResults.first { it.id == first }.linkedTasks.size)
    }

    @Test
    fun a_trashed_or_archived_item_does_not_count() = runBlocking {
        val id = newGoal()
        val kr = addKr(id, KeyResultEdit("Redesign", KeyResultKind.WORK, null, 0.0, 0.0))
        task("live", done = true)
        task("trashed", done = true)
        db.taskDao().upsert(db.taskDao().getById("trashed")!!.copy(isTrashed = true))
        project("old", status = "archived")
        service.linkTask(kr, "live")
        service.linkTask(kr, "trashed")
        service.linkProject(kr, "old")

        val krItem = goal(id).keyResults.single()
        assertEquals(1, krItem.workTotal)
        assertEquals(100, krItem.progress)
    }

    // --- deleting, status, reset, and Undo ---

    @Test
    fun deleting_a_goal_removes_everything_and_unlinks_work_and_undo_restores_it_all() = runBlocking {
        val id = newGoal()
        val metricKr = metric(id)
        val workKr = addKr(id, KeyResultEdit("Redesign", KeyResultKind.WORK, null, 0.0, 0.0))
        val habitKr = addKr(id, KeyResultEdit("Run", KeyResultKind.HABIT, null, 0.0, 3.0))
        task("t")
        project("p")
        service.linkTask(workKr, "t")
        service.linkProject(workKr, "p")
        service.recordCheckIns(listOf(CheckInEntry(metricKr, 40.0, KeyResultStatus.ON_TRACK, null)), today)
        service.toggleHabit(habitKr, today)

        assertTrue(service.deleteGoal(id).isOk)

        assertNull(db.okrDao().getObjective(id))
        assertTrue(db.okrDao().getKeyResults().isEmpty())
        assertTrue(db.okrDao().getAllCheckIns().isEmpty())
        assertTrue(db.okrDao().getAllHabitLogs().isEmpty())
        assertNull("the task must be detached, not deleted", db.taskDao().getById("t")!!.keyResultId)
        assertNotNull(db.projectDao().getById("p"))

        assertTrue(undo.undoLatest().isOk)

        assertNotNull(db.okrDao().getObjective(id))
        assertEquals(3, db.okrDao().getKeyResults().size)
        assertEquals(1, db.okrDao().getAllCheckIns().size)
        assertEquals(1, db.okrDao().getAllHabitLogs().size)
        assertEquals(workKr, db.taskDao().getById("t")!!.keyResultId)
        assertEquals(workKr, db.projectDao().getById("p")!!.keyResultId)
        assertEquals(40.0, goal(id).keyResults.first { it.id == metricKr }.currentValue, 0.0)
    }

    @Test
    fun deleting_a_key_result_detaches_its_work_and_undo_restores_it() = runBlocking {
        val id = newGoal()
        val kr = addKr(id, KeyResultEdit("Redesign", KeyResultKind.WORK, null, 0.0, 0.0))
        task("t")
        service.linkTask(kr, "t")

        assertTrue(service.deleteKeyResult(kr).isOk)
        assertNull(db.taskDao().getById("t")!!.keyResultId)
        assertTrue(goal(id).keyResults.isEmpty())

        assertTrue(undo.undoLatest().isOk)
        assertEquals(kr, db.taskDao().getById("t")!!.keyResultId)
        assertEquals(1, goal(id).keyResults.size)
    }

    @Test
    fun completing_pausing_and_archiving_can_be_undone() = runBlocking {
        val id = newGoal()

        service.setGoalStatus(id, ObjectiveStatus.COMPLETED, "Completed")
        assertEquals(ObjectiveStatus.COMPLETED, goal(id).status)
        assertNotNull(db.okrDao().getObjective(id)!!.completedAt)

        undo.undoLatest()
        assertEquals(ObjectiveStatus.ACTIVE, goal(id).status)
        assertNull(db.okrDao().getObjective(id)!!.completedAt)

        service.setGoalStatus(id, ObjectiveStatus.PAUSED, "Paused")
        assertEquals(ObjectiveListState.PAUSED, goal(id).state)
        service.setGoalStatus(id, ObjectiveStatus.ARCHIVED, "Archived")
        assertEquals(ObjectiveStatus.ARCHIVED, goal(id).status)
    }

    @Test
    fun resetting_history_deletes_check_ins_and_ticks_and_returns_to_the_start_value() = runBlocking {
        val id = newGoal()
        val kr = metric(id, start = 10.0, target = 50.0)
        service.recordCheckIns(listOf(CheckInEntry(kr, 30.0, KeyResultStatus.AT_RISK, null)), today)

        val result = service.updateKeyResult(
            kr,
            KeyResultEdit("Revenue", KeyResultKind.METRIC, "$", 10.0, 50.0),
            resetHistory = true,
        )

        assertTrue(result.isOk)
        val krItem = goal(id).keyResults.single()
        assertEquals(10.0, krItem.currentValue, 0.0)
        assertNull(krItem.status)
        assertTrue(db.okrDao().getAllCheckIns().isEmpty())
    }

    @Test
    fun editing_a_key_result_without_resetting_keeps_its_history() = runBlocking {
        val id = newGoal()
        val kr = metric(id)
        service.recordCheckIns(listOf(CheckInEntry(kr, 30.0, KeyResultStatus.ON_TRACK, null)), today)

        service.updateKeyResult(
            kr,
            KeyResultEdit("Monthly revenue", KeyResultKind.METRIC, "$", 0.0, 200.0),
            resetHistory = false,
        )

        val krItem = goal(id).keyResults.single()
        assertEquals("Monthly revenue", krItem.title)
        assertEquals(30.0, krItem.currentValue, 0.0)
        assertEquals(15, krItem.progress)
        assertEquals(1, db.okrDao().getAllCheckIns().size)
    }

    @Test
    fun key_results_keep_their_order() = runBlocking {
        val id = newGoal()
        val a = metric(id)
        val b = addKr(id, KeyResultEdit("B", KeyResultKind.WORK, null, 0.0, 0.0))
        val c = addKr(id, KeyResultEdit("C", KeyResultKind.HABIT, null, 0.0, 2.0))

        assertEquals(listOf(a, b, c), goal(id).keyResults.map { it.id })
    }

    // --- the task sheet's goal picker ---

    @Test
    fun the_task_sheet_picker_offers_active_goals_only_but_labels_every_key_result() = runBlocking {
        val active = newGoal("Active goal")
        val activeKr = metric(active)
        val paused = newGoal("Paused goal")
        val pausedKr = addKr(paused, KeyResultEdit("Redesign", KeyResultKind.WORK, null, 0.0, 0.0))
        service.setGoalStatus(paused, ObjectiveStatus.PAUSED, "Paused")
        task("t")
        service.linkTask(pausedKr, "t")

        val choices = service.observeKeyResultChoices().first()

        assertEquals(listOf(activeKr), choices.options.map { it.keyResultId })
        assertEquals("Active goal", choices.options.single().goalTitle)
        assertEquals("Active goal › Revenue", choices.labelByKeyResult[activeKr])
        assertEquals(
            "a task already on a paused goal still shows where it is",
            "Paused goal › Redesign",
            choices.labelByKeyResult[pausedKr],
        )
        assertEquals(mapOf("t" to pausedKr), choices.keyResultByTask)
    }

    @Test
    fun choosing_none_detaches_the_task_and_choosing_another_moves_it() = runBlocking {
        val goal = newGoal()
        val one = addKr(goal, KeyResultEdit("One", KeyResultKind.WORK, null, 0.0, 0.0))
        val two = addKr(goal, KeyResultEdit("Two", KeyResultKind.WORK, null, 0.0, 0.0))
        task("t")

        service.linkTask(one, "t")
        assertEquals(mapOf("t" to one), service.observeKeyResultChoices().first().keyResultByTask)
        service.linkTask(two, "t")
        assertEquals(mapOf("t" to two), service.observeKeyResultChoices().first().keyResultByTask)
        service.unlinkTask("t")
        assertTrue(service.observeKeyResultChoices().first().keyResultByTask.isEmpty())
    }
}
