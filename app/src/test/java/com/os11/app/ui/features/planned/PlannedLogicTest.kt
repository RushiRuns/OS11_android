package com.os11.app.ui.features.planned

import com.os11.app.service.task.TaskItem
import com.os11.app.ui.components.calendar.DayMarker
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class PlannedLogicTest {
    private val today = LocalDate.of(2026, 11, 11)

    private fun task(
        id: String,
        due: String?,
        completed: Boolean = false,
        areaId: String? = null,
        projectId: String? = null,
    ) = TaskItem(
        id = id,
        title = id,
        workspaceId = "ws",
        areaId = areaId,
        projectId = projectId,
        dueDate = due,
        isCompleted = completed,
        createdAt = "",
        updatedAt = "",
    )

    @Test
    fun `a task takes its own area or its project's area`() {
        val order = mapOf("a1" to 0, "a2" to 1)
        val projectAreas = mapOf("p1" to "a2", "p2" to null)
        assertEquals(0, PlannedLogic.areaIndex("a1", null, order, projectAreas))
        assertEquals(1, PlannedLogic.areaIndex(null, "p1", order, projectAreas))
        assertEquals(null, PlannedLogic.areaIndex(null, "p2", order, projectAreas))
        assertEquals(null, PlannedLogic.areaIndex(null, null, order, projectAreas))
    }

    @Test
    fun `a past day with unfinished work gets one red mark`() {
        val tasks = listOf(task("a", "2026-11-09"), task("b", "2026-11-09", areaId = "a1"))
        val markers = PlannedLogic.dayMarkers(tasks, "2026-11-11") { 0 }
        assertEquals(listOf(DayMarker(null, overdue = true)), markers["2026-11-09"])
    }

    @Test
    fun `a day from today on gets one mark per area, at most three`() {
        val tasks = listOf(
            task("a", "2026-11-12"),
            task("b", "2026-11-12"),
            task("c", "2026-11-12"),
            task("d", "2026-11-12"),
            task("e", "2026-11-12"),
        )
        val byId = mapOf("a" to 0, "b" to 0, "c" to 1, "d" to 2, "e" to 3)
        val markers = PlannedLogic.dayMarkers(tasks, "2026-11-11") { byId[it.id] }
        assertEquals(listOf(DayMarker(0), DayMarker(1), DayMarker(2)), markers["2026-11-12"])
    }

    @Test
    fun `finished tasks and tasks without a date leave no mark`() {
        val tasks = listOf(task("a", "2026-11-12", completed = true), task("b", null))
        assertEquals(emptyMap<String, List<DayMarker>>(), PlannedLogic.dayMarkers(tasks, "2026-11-11") { null })
    }

    @Test
    fun `the week count covers Monday to Sunday and skips finished tasks`() {
        val tasks = listOf(
            task("a", "2026-11-09"),
            task("b", "2026-11-15"),
            task("c", "2026-11-16"),
            task("d", "2026-11-08"),
            task("e", "2026-11-10", completed = true),
        )
        assertEquals(2, PlannedLogic.weekCount(tasks, today))
    }

    @Test
    fun `the week label names this week or the week of another`() {
        assertEquals("7 tasks this week", PlannedLogic.weekLabel(7, today, today, Locale.US))
        assertEquals("1 task this week", PlannedLogic.weekLabel(1, today, today, Locale.US))
        assertEquals("3 tasks, week of 16 Nov", PlannedLogic.weekLabel(3, today.plusWeeks(1), today, Locale.US))
    }

    @Test
    fun `a day reads as weekday day month`() {
        assertEquals("Wed 11 Nov", PlannedLogic.dayLabel(today, Locale.US))
    }
}
