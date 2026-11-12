package com.os11.app.ui.features.task

import com.os11.app.service.area.AreaItem
import com.os11.app.service.area.AreaService
import com.os11.app.service.project.ProjectItem
import com.os11.app.service.project.ProjectService
import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskService
import com.os11.domain.time.TestClock
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/** Move to goes through TaskService, and the picker lists Inbox, areas and projects. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelMoveTest {

    private val taskService: TaskService = mockk(relaxed = true)
    private val tagService: TagService = mockk(relaxed = true)
    private val areaService: AreaService = mockk(relaxed = true)
    private val projectService: ProjectService = mockk(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: TaskViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { areaService.observeAreaItems(any()) } returns flowOf(
            listOf(AreaItem(id = "a1", workspaceId = "ws", name = "Work")),
        )
        every { projectService.observeProjectItems(any()) } returns flowOf(
            listOf(ProjectItem(id = "p1", workspaceId = "ws", areaId = "a1", name = "Launch")),
        )
        viewModel = TaskViewModel(
            taskService = taskService,
            tagService = tagService,
            clock = TestClock(1_000_000L),
            areaService = areaService,
            projectService = projectService,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `one task is moved with moveTask`() = runTest(testDispatcher) {
        viewModel.moveTasks(listOf("t1"), MoveTarget.Project("p1", "Launch", "a1", "Work"))
        advanceUntilIdle()

        coVerify(exactly = 1) { taskService.moveTask("t1", "a1", "p1", null) }
        coVerify(exactly = 0) { taskService.bulkMove(any(), any(), any(), any()) }
    }

    @Test
    fun `several tasks are moved with bulkMove`() = runTest(testDispatcher) {
        viewModel.moveTasks(listOf("t1", "t2"), MoveTarget.Area("a1", "Work"))
        advanceUntilIdle()

        coVerify(exactly = 1) { taskService.bulkMove(listOf("t1", "t2"), "a1", null, null) }
    }

    @Test
    fun `moving to inbox clears area and project`() = runTest(testDispatcher) {
        viewModel.moveTasks(listOf("t1"), MoveTarget.Inbox)
        advanceUntilIdle()

        coVerify(exactly = 1) { taskService.moveTask("t1", null, null, null) }
    }

    @Test
    fun `moving the selection leaves selection mode`() = runTest(testDispatcher) {
        viewModel.enterSelectionMode("t1")
        assertEquals(true, viewModel.isSelectionMode.value)

        viewModel.moveTasks(listOf("t1"), MoveTarget.Inbox)
        advanceUntilIdle()

        assertFalse(viewModel.isSelectionMode.value)
    }

    @Test
    fun `the picker lists inbox, the area and its project`() = runTest(testDispatcher) {
        val job = launch { viewModel.moveTargets.collect {} }
        advanceUntilIdle()

        assertEquals(listOf("Inbox", "Work", "Launch"), viewModel.moveTargets.value.map { it.label })
        job.cancel()
    }
}
