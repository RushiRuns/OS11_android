package com.os11.domain.okr

import com.os11.domain.logic.okr.DueResult
import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.KeyResultStatus
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.OkrCalculator
import com.os11.domain.logic.okr.OkrCheckIn
import com.os11.domain.logic.okr.OkrHabitLog
import com.os11.domain.logic.okr.OkrKeyResult
import com.os11.domain.logic.okr.OkrObjective
import com.os11.domain.logic.okr.OkrProgress
import com.os11.domain.logic.okr.OkrStatus
import com.os11.domain.logic.okr.WorkProject
import com.os11.domain.logic.okr.WorkTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scenarios from the desktop's `okr-domain.test.ts` that need real objects rather than one-line vectors. */
class OkrScenarioTest {

    private fun task(
        id: String,
        project: String? = null,
        kr: String? = null,
        done: Boolean = false,
        trashed: Boolean = false,
        parent: String? = null,
    ) = WorkTask(id, project, kr, done, trashed, parent)

    @Test
    fun `work rollup counts a task once and ignores subtasks and trashed tasks`() {
        val tasks = listOf(
            task("t-1", kr = "kr-work", done = true),
            // In project p-1 and also linked directly: must be counted once.
            task("t-2", project = "p-1", kr = "kr-work", done = true),
            // Only in the linked project.
            task("t-3", project = "p-1", done = false),
            task("t-sub", project = "p-1", kr = "kr-work", done = true, parent = "t-1"),
            task("t-trash", project = "p-1", kr = "kr-work", done = true, trashed = true),
        )
        val projects = listOf(WorkProject("p-1", "kr-work", isArchived = false, isCompleted = false))

        val rollup = OkrProgress.workRollup("kr-work", OkrProgress.WorkIndex(tasks, projects))

        assertEquals(3, rollup.total)
        assertEquals(2, rollup.done)
        assertEquals(67, rollup.progress)
        assertEquals(listOf("t-1", "t-2", "t-3"), rollup.taskIds.sorted())
    }

    @Test
    fun `an empty linked project counts as one item and is done when completed`() {
        val projects = listOf(
            WorkProject("p-empty", "kr", isArchived = false, isCompleted = true),
            WorkProject("p-open", "kr", isArchived = false, isCompleted = false),
            WorkProject("p-archived", "kr", isArchived = true, isCompleted = true),
        )

        val rollup = OkrProgress.workRollup("kr", OkrProgress.WorkIndex(emptyList(), projects))

        assertEquals(2, rollup.total)
        assertEquals(1, rollup.done)
        assertEquals(50, rollup.progress)
    }

    @Test
    fun `a work key result with nothing linked is 0 percent`() {
        val rollup = OkrProgress.workRollup("kr", OkrProgress.WorkIndex(emptyList(), emptyList()))
        assertEquals(0, rollup.total)
        assertEquals(0, rollup.progress)
    }

    private val habit = OkrKeyResult("kr-habit", "obj-1", KeyResultKind.HABIT, targetValue = 3.0)

    private fun logs(vararg dates: String) = dates.map { OkrHabitLog("kr-habit", it) }

    @Test
    fun `habit streak counts the current week and the week before when both met`() {
        // Weeks run Monday to Sunday. Oct 5-11 has 3 ticks, Oct 12-18 has 3 ticks, today is Thursday 15 Oct.
        val stats = OkrProgress.habitStats(
            habit,
            logs("2026-10-05", "2026-10-07", "2026-10-09", "2026-10-12", "2026-10-14", "2026-10-15"),
            "2026-10-01",
            "2026-10-31",
            "2026-10-15",
        )

        assertEquals(2, stats.weekStreak)
        assertEquals(3, stats.weekCount)
        assertEquals(6, stats.periodCount)
    }

    @Test
    fun `an unfinished current week does not break the streak`() {
        // Last week met (3 ticks), this week has 1 tick so far: streak counts last week only.
        val stats = OkrProgress.habitStats(
            habit,
            logs("2026-10-05", "2026-10-07", "2026-10-09", "2026-10-13"),
            "2026-10-01",
            "2026-10-31",
            "2026-10-15",
        )

        assertEquals(1, stats.weekStreak)
        assertEquals(1, stats.weekCount)
    }

    @Test
    fun `a missed week ends the streak`() {
        // Oct 5-11 has 1 tick (missed), Oct 12-18 has 3 (met): streak is just the current week.
        val stats = OkrProgress.habitStats(
            habit,
            logs("2026-10-06", "2026-10-12", "2026-10-13", "2026-10-14"),
            "2026-10-01",
            "2026-10-31",
            "2026-10-15",
        )

        assertEquals(1, stats.weekStreak)
    }

    @Test
    fun `habit ticks outside the period are ignored and the last seven days are listed oldest first`() {
        val stats = OkrProgress.habitStats(
            habit,
            logs("2026-09-30", "2026-10-14", "2026-10-15", "2026-11-01"),
            "2026-10-01",
            "2026-10-31",
            "2026-10-15",
        )

        assertEquals(2, stats.periodCount)
        // 9 Oct .. 15 Oct: only the 14th and 15th are ticked.
        assertEquals(listOf(false, false, false, false, false, true, true), stats.recentDays)
        // 2 ticks of 15 expected (3 a week for 5 weeks).
        assertEquals(2.0 / 15.0, stats.progress, 1e-9)
    }

    @Test
    fun `habit progress is capped at 100 percent`() {
        val many = (1..31).map { "2026-10-${it.toString().padStart(2, '0')}" }
        val stats = OkrProgress.habitStats(habit, logs(*many.toTypedArray()), "2026-10-01", "2026-10-31", "2026-10-31")
        assertEquals(1.0, stats.progress, 0.0)
        assertEquals(100, OkrProgress.keyResultProgress(habit, habit = stats))
    }

    @Test
    fun `health is the worst status and null before any check-in`() {
        fun kr(s: KeyResultStatus?) = OkrKeyResult("k", "o", KeyResultKind.METRIC, status = s)
        assertEquals(
            KeyResultStatus.AT_RISK,
            OkrStatus.objectiveHealth(listOf(kr(KeyResultStatus.ON_TRACK), kr(KeyResultStatus.AT_RISK))),
        )
        assertEquals(
            KeyResultStatus.OFF_TRACK,
            OkrStatus.objectiveHealth(
                listOf(kr(KeyResultStatus.ON_TRACK), kr(KeyResultStatus.AT_RISK), kr(KeyResultStatus.OFF_TRACK)),
            ),
        )
        assertNull(OkrStatus.objectiveHealth(listOf(kr(null))))
        assertNull(OkrStatus.objectiveHealth(emptyList()))
    }

    @Test
    fun `the full metrics bundle matches the desktop example`() {
        val objective =
            OkrObjective("obj-bundle", ObjectiveStatus.ACTIVE, "2026-10-01", "2026-12-31", ObjectiveCadence.WEEKLY)
        val metric = OkrKeyResult(
            id = "kr-m",
            objectiveId = "obj-bundle",
            kind = KeyResultKind.METRIC,
            startValue = 0.0,
            targetValue = 100.0,
            currentValue = 50.0,
            status = KeyResultStatus.ON_TRACK,
        )

        val metrics = OkrCalculator.compute(
            objectives = listOf(objective),
            keyResults = listOf(metric),
            checkIns = emptyList(),
            habitLogs = emptyList(),
            tasks = emptyList(),
            projects = emptyList(),
            today = "2026-10-15",
        )

        assertEquals(50, metrics.keyResultProgress["kr-m"])
        assertEquals(50, metrics.objectiveProgress["obj-bundle"])
        assertEquals(KeyResultStatus.ON_TRACK, metrics.objectiveHealth["obj-bundle"])
    }

    private fun due(
        startedOn: String?,
        today: String,
        lastCheckIn: String? = null,
        periodStart: String = "2026-10-01",
    ): DueResult {
        val objective = OkrObjective(
            "o",
            ObjectiveStatus.ACTIVE,
            periodStart,
            "2026-12-31",
            ObjectiveCadence.WEEKLY,
            startedOn,
        )
        val kr = OkrKeyResult("kr", "o", KeyResultKind.METRIC)
        val checkIns = lastCheckIn?.let { listOf(OkrCheckIn("kr", it)) }.orEmpty()
        return OkrStatus.dueInfo(objective, listOf(kr), checkIns, today)
    }

    @Test
    fun `a goal made today for a quarter that began weeks ago is not overdue`() {
        // The quarter started on 1 Oct, the goal was made on 11 Nov: the first check-in is a week from the 11th.
        val result = due(startedOn = "2026-11-11", today = "2026-11-11")

        assertFalse(result.isDue)
        assertFalse(result.isOverdue)
        assertEquals("2026-11-18", result.dueDate)
    }

    @Test
    fun `the first check-in becomes due and then overdue a cadence after the goal was made`() {
        assertTrue(due(startedOn = "2026-11-11", today = "2026-11-18").isDue)
        assertFalse(due(startedOn = "2026-11-11", today = "2026-11-18").isOverdue)
        val late = due(startedOn = "2026-11-11", today = "2026-11-20")
        assertTrue(late.isOverdue)
        assertEquals(2, late.daysOverdue)
    }

    @Test
    fun `a goal made before its period starts counts from the period start`() {
        val result = due(startedOn = "2026-09-20", today = "2026-10-05")

        assertEquals("2026-10-08", result.dueDate)
        assertFalse(result.isDue)
    }

    @Test
    fun `a check-in always beats the creation day and an unknown creation day keeps the desktop rule`() {
        val checkedIn = due(startedOn = "2026-11-01", today = "2026-11-10", lastCheckIn = "2026-11-08")
        assertEquals("2026-11-15", checkedIn.dueDate)
        // No creation day: counted from the period start, so a quarter that began long ago is overdue at once.
        val old = due(startedOn = null, today = "2026-11-11")
        assertTrue(old.isOverdue)
        assertEquals("2026-10-08", old.dueDate)
    }

    @Test
    fun `the bundle combines all three kinds and a goal with no key results is 0`() {
        val objective = OkrObjective("o", ObjectiveStatus.ACTIVE, "2026-10-01", "2026-10-31", ObjectiveCadence.WEEKLY)
        val empty = OkrObjective("o-empty", ObjectiveStatus.ACTIVE, "2026-10-01", "2026-10-31", ObjectiveCadence.WEEKLY)
        val metric = OkrKeyResult("m", "o", KeyResultKind.METRIC, 0.0, 10.0, 10.0)
        val work = OkrKeyResult("w", "o", KeyResultKind.WORK)
        val habitKr = OkrKeyResult("h", "o", KeyResultKind.HABIT, targetValue = 1.0)

        val metrics = OkrCalculator.compute(
            objectives = listOf(objective, empty),
            keyResults = listOf(metric, work, habitKr),
            checkIns = emptyList(),
            habitLogs = listOf(OkrHabitLog("h", "2026-10-15")),
            tasks = listOf(task("t1", kr = "w", done = true), task("t2", kr = "w")),
            projects = emptyList(),
            today = "2026-10-15",
        )

        assertEquals(100, metrics.keyResultProgress["m"])
        assertEquals(50, metrics.keyResultProgress["w"])
        // 1 tick of 5 expected (1 a week, 5 weeks) = 20%.
        assertEquals(20, metrics.keyResultProgress["h"])
        assertEquals(57, metrics.objectiveProgress["o"])
        assertEquals(0, metrics.objectiveProgress["o-empty"])
        assertTrue(metrics.workRollups.containsKey("w"))
        assertFalse(metrics.workRollups.containsKey("m"))
        assertTrue(metrics.habitStats.containsKey("h"))
    }
}
