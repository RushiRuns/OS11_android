package com.os11.app.ui.features.task

import com.os11.app.service.area.AreaItem
import com.os11.app.service.project.ProjectItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Move to list: Inbox, then each area followed by its projects, with a search filter. */
class MoveTargetsTest {

    private fun area(id: String, name: String, order: Double = 0.0) =
        AreaItem(id = id, workspaceId = "ws", name = name, sortOrder = order)

    private fun project(id: String, name: String, areaId: String?, status: String = "active", order: Double = 0.0) =
        ProjectItem(id = id, workspaceId = "ws", areaId = areaId, name = name, status = status, sortOrder = order)

    @Test
    fun `inbox is always first`() {
        val targets = MoveTargets.build(emptyList(), emptyList())

        assertEquals(listOf(MoveTarget.Inbox), targets)
    }

    @Test
    fun `each area is followed by its own projects`() {
        val targets = MoveTargets.build(
            areas = listOf(area("a1", "Work", 1.0), area("a2", "Home", 2.0)),
            projects = listOf(
                project("p2", "Garden", "a2"),
                project("p1", "Launch", "a1", order = 1.0),
                project("p3", "Hiring", "a1", order = 2.0),
            ),
        )

        assertEquals(
            listOf("Inbox", "Work", "Launch", "Hiring", "Home", "Garden"),
            targets.map { it.label },
        )
    }

    @Test
    fun `completed and archived projects are not offered`() {
        val targets = MoveTargets.build(
            areas = listOf(area("a1", "Work")),
            projects = listOf(
                project("p1", "Live", "a1"),
                project("p2", "On hold", "a1", status = "on_hold"),
                project("p3", "Done", "a1", status = "completed"),
                project("p4", "Old", "a1", status = "archived"),
            ),
        )

        assertEquals(listOf("Inbox", "Work", "Live", "On hold"), targets.map { it.label })
    }

    @Test
    fun `a project with no area is still offered`() {
        val targets = MoveTargets.build(areas = emptyList(), projects = listOf(project("p1", "Loose", null)))

        assertEquals(listOf("Inbox", "Loose"), targets.map { it.label })
    }

    @Test
    fun `a target says where the task will end up`() {
        assertEquals(null to null, MoveTarget.Inbox.areaId to MoveTarget.Inbox.projectId)
        assertEquals("a1" to null, MoveTarget.Area("a1", "Work").let { it.areaId to it.projectId })
        assertEquals("a1" to "p1", MoveTarget.Project("p1", "Launch", "a1", "Work").let { it.areaId to it.projectId })
    }

    @Test
    fun `search matches names in any case and keeps an area with its matching projects`() {
        val targets = MoveTargets.build(
            areas = listOf(area("a1", "Work"), area("a2", "Home")),
            projects = listOf(project("p1", "Launch", "a1"), project("p2", "Garden", "a2")),
        )

        assertEquals(listOf("Garden"), MoveTargets.filter(targets, "gard").map { it.label })
        assertEquals(listOf("Work", "Launch"), MoveTargets.filter(targets, "WORK").map { it.label })
    }

    @Test
    fun `a blank search shows everything`() {
        val targets = MoveTargets.build(listOf(area("a1", "Work")), emptyList())

        assertEquals(targets, MoveTargets.filter(targets, "  "))
    }

    @Test
    fun `search can find inbox`() {
        val targets = MoveTargets.build(listOf(area("a1", "Work")), emptyList())

        assertEquals(listOf("Inbox"), MoveTargets.filter(targets, "inb").map { it.label })
    }
}
