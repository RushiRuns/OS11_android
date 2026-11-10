package com.os11.app.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.repository.AreaRepositoryImpl
import com.os11.app.data.repository.CountsRepositoryImpl
import com.os11.app.data.repository.DependencyRepositoryImpl
import com.os11.app.data.repository.MilestoneRepositoryImpl
import com.os11.app.data.repository.ProjectRepositoryImpl
import com.os11.app.data.repository.SectionRepositoryImpl
import com.os11.app.data.repository.TaskRepositoryImpl
import com.os11.app.data.sync.TrackedWriter
import com.os11.app.service.area.AreaService
import com.os11.app.service.project.ProjectService
import com.os11.app.service.task.TaskService
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import com.os11.domain.time.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
 * Area and project management on a real database: edit, move a project, and delete, with Undo that brings back
 * everything a delete removed. No task is ever lost.
 */
@RunWith(RobolectricTestRunner::class)
class ProjectAreaManagementIntegrationTest {

    private lateinit var db: OS11Database
    private lateinit var areaService: AreaService
    private lateinit var projectService: ProjectService
    private lateinit var taskService: TaskService
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var undoManager: UndoManager
    private val workspaceId = DeterministicIds.defaultWorkspaceId()

    @Before
    fun setup() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = OS11Database.buildInMemory(context)
        val clock = TestClock(1_000_000L)
        val idGenerator = DefaultIdGenerator()
        val writer = TrackedWriter(db, DefaultHlcClock(clock, "manage-test"), clock, idGenerator)
        DatabaseInitializer.seedDefaults(db, clock)
        undoManager = UndoManager()
        taskRepository = TaskRepositoryImpl(db, writer, clock)
        val areaRepository = AreaRepositoryImpl(db, writer)
        val projectRepository = ProjectRepositoryImpl(db, writer)
        areaService = AreaService(
            areaRepository = areaRepository,
            projectRepository = projectRepository,
            taskRepository = taskRepository,
            undoManager = undoManager,
            clock = clock,
            idGenerator = idGenerator,
            ioDispatcher = Dispatchers.Unconfined,
        )
        projectService = ProjectService(
            projectRepository = projectRepository,
            sectionRepository = SectionRepositoryImpl(db, writer),
            milestoneRepository = MilestoneRepositoryImpl(db, writer),
            dependencyRepository = DependencyRepositoryImpl(db, writer),
            taskRepository = taskRepository,
            undoManager = undoManager,
            clock = clock,
            idGenerator = idGenerator,
            ioDispatcher = Dispatchers.Unconfined,
        )
        taskService = TaskService(
            taskRepository = taskRepository,
            countsRepository = CountsRepositoryImpl(db),
            undoManager = undoManager,
            clock = clock,
            idGenerator = idGenerator,
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun area(name: String) = areaService.createArea(name, workspaceId).getOrThrow()

    private suspend fun project(name: String, areaId: String?) =
        projectService.createProject(name, workspaceId, areaId).getOrThrow()

    private suspend fun task(
        title: String,
        areaId: String? = null,
        projectId: String? = null,
        sectionId: String? = null,
    ) = taskService.createTask(
        title = title,
        workspaceId = workspaceId,
        areaId = areaId,
        projectId = projectId,
        sectionId = sectionId,
    ).getOrThrow()

    private suspend fun load(id: String) = taskRepository.getById(id)!!

    // --- edit ---

    @Test
    fun updating_an_area_changes_name_icon_and_color_and_undo_restores_them() = runBlocking {
        val work = area("Work")

        val token = areaService.updateArea(work.id, "  Career ", "💼", "#FF8800").getOrThrow()
        val updated = areaService.getById(work.id)!!
        assertEquals("Career", updated.name)
        assertEquals("💼", updated.icon)
        assertEquals("#FF8800", updated.color)

        assertTrue(undoManager.undo(token.id).isOk)
        assertEquals("Work", areaService.getById(work.id)!!.name)
    }

    @Test
    fun a_blank_area_or_project_name_is_rejected() = runBlocking {
        val work = area("Work")
        val launch = project("Launch", work.id)

        assertTrue(areaService.updateArea(work.id, "   ", null, null).isErr)
        assertTrue(projectService.updateProject(launch.id, "", null, null).isErr)
        assertEquals("Work", areaService.getById(work.id)!!.name)
    }

    @Test
    fun updating_a_project_changes_name_icon_and_color_and_undo_restores_them() = runBlocking {
        val launch = project("Launch", null)

        val token = projectService.updateProject(launch.id, "Launch v2", "🚀", "#1B88FF").getOrThrow()
        val updated = projectService.getById(launch.id)!!
        assertEquals("Launch v2", updated.name)
        assertEquals("🚀", updated.icon)
        assertEquals("#1B88FF", updated.color)

        assertTrue(undoManager.undo(token.id).isOk)
        assertEquals("Launch", projectService.getById(launch.id)!!.name)
    }

    // --- move ---

    @Test
    fun moving_a_project_takes_its_tasks_into_the_new_area_and_undo_puts_them_back() = runBlocking {
        val work = area("Work")
        val home = area("Home")
        val launch = project("Launch", work.id)
        val inside = task("Inside", work.id, launch.id)
        val outside = task("Outside", work.id)

        val token = projectService.moveProjectToArea(launch.id, home.id).getOrThrow()

        assertEquals(home.id, projectService.getById(launch.id)!!.areaId)
        assertEquals(home.id, load(inside.id).areaId)
        assertEquals("tasks outside the project stay put", work.id, load(outside.id).areaId)

        assertTrue(undoManager.undo(token.id).isOk)
        assertEquals(work.id, projectService.getById(launch.id)!!.areaId)
        assertEquals(work.id, load(inside.id).areaId)
    }

    // --- delete project ---

    @Test
    fun deleting_a_project_sends_its_tasks_to_trash_instead_of_losing_them() = runBlocking {
        val work = area("Work")
        val launch = project("Launch", work.id)
        val inside = task("Inside", work.id, launch.id)

        projectService.deleteProject(launch.id).getOrThrow()

        assertNull(projectService.getById(launch.id))
        assertTrue("the task is in Trash, not gone", load(inside.id).isTrashed)
    }

    @Test
    fun undoing_a_project_delete_brings_back_the_project_sections_milestones_and_tasks() = runBlocking {
        val work = area("Work")
        val launch = project("Launch", work.id)
        val backlog = projectService.createSection(launch.id, "Backlog").getOrThrow()
        projectService.createMilestone(launch.id, "Beta", "2026-12-01").getOrThrow()
        val inSection = task("In section", work.id, launch.id, backlog.id)
        val plain = task("Plain", work.id, launch.id)
        val alreadyTrashed = task("Old", work.id, launch.id)
        taskService.trashTask(alreadyTrashed.id)

        val token = projectService.deleteProject(launch.id).getOrThrow()
        assertTrue(load(inSection.id).isTrashed)
        assertNull("the section went with the project", load(inSection.id).sectionId)

        assertTrue(undoManager.undo(token.id).isOk)

        assertNotNull(projectService.getById(launch.id))
        assertEquals(listOf("Backlog"), projectService.observeSections(launch.id).first().map { it.name })
        assertEquals(listOf("Beta"), projectService.observeMilestones(launch.id).first().map { it.title })
        val restoredInSection = load(inSection.id)
        assertEquals(launch.id, restoredInSection.projectId)
        assertEquals(backlog.id, restoredInSection.sectionId)
        assertFalse(restoredInSection.isTrashed)
        assertFalse(load(plain.id).isTrashed)
        assertTrue("a task that was already in Trash stays in Trash", load(alreadyTrashed.id).isTrashed)
    }

    // --- delete area ---

    @Test
    fun the_last_area_cannot_be_deleted() = runBlocking {
        val onlyArea = areaService.observeAll(workspaceId).first().single()

        val result = areaService.deleteArea(onlyArea.id)

        assertTrue(result.isErr)
        assertEquals(
            "At least one area must always exist.",
            ((result as AppResult.Err).error as AppError.RuleViolation).rule,
        )
        assertNotNull(areaService.getById(onlyArea.id))
    }

    @Test
    fun an_area_with_a_project_cannot_be_deleted() = runBlocking {
        val work = area("Work")
        project("Launch", work.id)

        assertTrue(areaService.deleteArea(work.id).isErr)
        assertNotNull(areaService.getById(work.id))
    }

    @Test
    fun an_area_with_a_loose_task_cannot_be_deleted() = runBlocking {
        val work = area("Work")
        task("Loose", work.id)

        assertTrue(areaService.deleteArea(work.id).isErr)
        assertNotNull(areaService.getById(work.id))
    }

    @Test
    fun an_empty_area_can_be_deleted_and_undo_brings_it_back() = runBlocking {
        val spare = area("Spare")

        val token = areaService.deleteArea(spare.id).getOrThrow()
        assertNull(areaService.getById(spare.id))

        assertTrue(undoManager.undo(token.id).isOk)
        assertEquals("Spare", areaService.getById(spare.id)?.name)
    }
}
