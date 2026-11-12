package com.os11.app.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.AreaEntity
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.SectionEntity
import com.os11.app.data.repository.CountsRepositoryImpl
import com.os11.app.data.repository.TaskRepositoryImpl
import com.os11.app.data.sync.TrackedWriter
import com.os11.app.service.task.TaskService
import com.os11.app.service.undo.UndoManager
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.time.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

/**
 * Moving a task follows the desktop's rules: a parent takes all its subtasks with it, a subtask moved on its own to
 * another project or area leaves its parent, and Undo puts everything back (including the parent link).
 */
@RunWith(RobolectricTestRunner::class)
class TaskMoveIntegrationTest {

    private lateinit var db: OS11Database
    private lateinit var writer: TrackedWriter
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var taskService: TaskService
    private lateinit var undoManager: UndoManager
    private val workspaceId = DeterministicIds.defaultWorkspaceId()

    private lateinit var workArea: AreaEntity
    private lateinit var homeArea: AreaEntity
    private lateinit var workProject: ProjectEntity
    private lateinit var homeProject: ProjectEntity

    @Before
    fun setup() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = OS11Database.buildInMemory(context)
        val clock = TestClock(1_000_000L)
        val idGenerator = DefaultIdGenerator()
        writer = TrackedWriter(db, DefaultHlcClock(clock, "move-test"), clock, idGenerator)
        DatabaseInitializer.seedDefaults(db, clock)
        taskRepository = TaskRepositoryImpl(db, writer, clock)
        undoManager = UndoManager()
        taskService = TaskService(
            taskRepository = taskRepository,
            countsRepository = CountsRepositoryImpl(db),
            undoManager = undoManager,
            clock = clock,
            idGenerator = idGenerator,
            ioDispatcher = Dispatchers.Unconfined,
        )
        workArea = area("Work")
        homeArea = area("Home")
        workProject = project("Launch", workArea.id)
        homeProject = project("Garden", homeArea.id)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun newId() = UUID.randomUUID().toString()

    private suspend fun area(name: String) = writer.writeArea(
        AreaEntity(
            id = newId(),
            workspaceId = workspaceId,
            name = name,
            createdAt = "2026-11-10T00:00:00.000Z",
            updatedAt = "2026-11-10T00:00:00.000Z",
        ),
    )

    private suspend fun project(name: String, areaId: String) = writer.writeProject(
        ProjectEntity(
            id = newId(),
            workspaceId = workspaceId,
            areaId = areaId,
            name = name,
            createdAt = "2026-11-10T00:00:00.000Z",
            updatedAt = "2026-11-10T00:00:00.000Z",
        ),
    )

    private suspend fun section(projectId: String) = writer.writeSection(
        SectionEntity(
            id = newId(),
            projectId = projectId,
            name = "Backlog",
            createdAt = "2026-11-10T00:00:00.000Z",
            updatedAt = "2026-11-10T00:00:00.000Z",
        ),
    )

    private suspend fun task(title: String, parentId: String? = null) =
        taskService.createTask(title = title, workspaceId = workspaceId, parentId = parentId).getOrThrow()

    private suspend fun load(id: String) = taskRepository.getById(id)!!

    @Test
    fun moving_a_parent_moves_its_subtasks_and_grandchildren() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)
        val grandchild = task("Grandchild", child.id)

        taskService.moveTask(parent.id, areaId = workArea.id, projectId = workProject.id).getOrThrow()

        for (id in listOf(parent.id, child.id, grandchild.id)) {
            assertEquals("area of $id", workArea.id, load(id).areaId)
            assertEquals("project of $id", workProject.id, load(id).projectId)
        }
        assertEquals("the family stays together", parent.id, load(child.id).parentTaskId)
        assertEquals("the family stays together", child.id, load(grandchild.id).parentTaskId)
    }

    @Test
    fun moving_a_parent_to_a_section_puts_its_subtasks_in_that_section() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)
        val backlog = section(homeProject.id)

        taskService.moveTask(parent.id, homeArea.id, homeProject.id, backlog.id).getOrThrow()

        assertEquals(backlog.id, load(child.id).sectionId)
    }

    @Test
    fun moving_a_parent_to_inbox_clears_the_location_of_the_whole_family() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)
        taskService.moveTask(parent.id, workArea.id, workProject.id).getOrThrow()

        taskService.moveTask(parent.id, areaId = null, projectId = null).getOrThrow()

        assertNull(load(parent.id).areaId)
        assertNull(load(child.id).projectId)
        assertNull(load(child.id).areaId)
    }

    @Test
    fun a_subtask_moved_on_its_own_to_another_project_leaves_its_parent() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)
        taskService.moveTask(parent.id, workArea.id, workProject.id).getOrThrow()

        taskService.moveTask(child.id, homeArea.id, homeProject.id).getOrThrow()

        assertNull("detached", load(child.id).parentTaskId)
        assertEquals(homeProject.id, load(child.id).projectId)
        assertEquals("the parent stays where it was", workProject.id, load(parent.id).projectId)
    }

    @Test
    fun a_subtask_moved_to_a_section_in_the_same_project_stays_under_its_parent() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)
        taskService.moveTask(parent.id, workArea.id, workProject.id).getOrThrow()
        val backlog = section(workProject.id)

        taskService.moveTask(child.id, workArea.id, workProject.id, backlog.id).getOrThrow()

        assertEquals(parent.id, load(child.id).parentTaskId)
        assertEquals(backlog.id, load(child.id).sectionId)
    }

    @Test
    fun undo_puts_back_locations_and_the_parent_link() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)
        val loose = task("Loose")
        taskService.moveTask(parent.id, workArea.id, workProject.id).getOrThrow()
        taskService.moveTask(loose.id, workArea.id, workProject.id).getOrThrow()

        // Move the child alone (detaches it), then undo that.
        val token = taskService.moveTask(child.id, homeArea.id, homeProject.id).getOrThrow()
        assertNull(load(child.id).parentTaskId)
        assertTrue(undoManager.undo(token.id).isOk)

        assertEquals(parent.id, load(child.id).parentTaskId)
        assertEquals(workProject.id, load(child.id).projectId)
    }

    @Test
    fun undo_of_a_parent_move_puts_the_whole_family_back() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)

        val token = taskService.moveTask(parent.id, workArea.id, workProject.id).getOrThrow()
        assertEquals(workProject.id, load(child.id).projectId)
        assertTrue(undoManager.undo(token.id).isOk)

        assertNull(load(parent.id).projectId)
        assertNull(load(child.id).projectId)
        assertEquals(parent.id, load(child.id).parentTaskId)
    }

    @Test
    fun bulk_move_of_a_parent_and_its_child_keeps_them_together() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)

        // The child is listed first on purpose: order in the selection must not matter.
        taskService.bulkMove(listOf(child.id, parent.id), workArea.id, workProject.id).getOrThrow()

        assertEquals(parent.id, load(child.id).parentTaskId)
        assertEquals(workProject.id, load(child.id).projectId)
        assertEquals(workProject.id, load(parent.id).projectId)
    }

    @Test
    fun bulk_move_takes_the_subtasks_of_each_selected_parent() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)
        val other = task("Other")

        taskService.bulkMove(listOf(parent.id, other.id), homeArea.id, homeProject.id).getOrThrow()

        assertEquals(homeProject.id, load(child.id).projectId)
        assertEquals(homeProject.id, load(other.id).projectId)
    }

    @Test
    fun undo_of_a_bulk_move_puts_everything_back() = runBlocking {
        val parent = task("Parent")
        val child = task("Child", parent.id)

        val token = taskService.bulkMove(listOf(parent.id), workArea.id, workProject.id).getOrThrow()
        assertTrue(undoManager.undo(token.id).isOk)

        assertNull(load(parent.id).projectId)
        assertNull(load(child.id).projectId)
    }
}
