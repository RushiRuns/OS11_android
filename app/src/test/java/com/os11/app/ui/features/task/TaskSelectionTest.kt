package com.os11.app.ui.features.task

import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskService
import com.os11.domain.time.TestClock
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Press and hold starts picking on any task screen; tapping adds and removes; the last one out ends it. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskSelectionTest {
    private lateinit var viewModel: TaskViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = TaskViewModel(
            taskService = mockk<TaskService>(relaxed = true),
            tagService = mockk<TagService>(relaxed = true),
            clock = TestClock(1_000_000L),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** What a screen sees right now, as it would after the view model's state flows were collected. */
    private fun now() = TaskSelection(viewModel.isSelectionMode.value, viewModel.selectedTaskIds.value, viewModel)

    @Test
    fun `press and hold on a row starts picking with that task`() {
        assertFalse(now().isActive)

        now().onLongPress("t1")

        assertTrue(now().isActive)
        assertEquals(setOf("t1"), now().selectedIds)
        assertTrue(now().isSelected("t1"))
    }

    @Test
    fun `press and hold while picking adds the row, and removes it when it was picked`() {
        now().onLongPress("t1")

        now().onLongPress("t2")
        assertEquals(setOf("t1", "t2"), now().selectedIds)

        now().onLongPress("t2")
        assertEquals(setOf("t1"), now().selectedIds)
    }

    @Test
    fun `taking the last picked task out ends picking`() {
        now().onLongPress("t1")
        now().onLongPress("t2")

        now().toggle("t1")
        assertTrue(now().isActive)

        now().toggle("t2")
        assertFalse(now().isActive)
        assertTrue(now().selectedIds.isEmpty())
    }

    @Test
    fun `clear ends picking`() {
        now().onLongPress("t1")

        now().clear()

        assertFalse(now().isActive)
        assertTrue(now().selectedIds.isEmpty())
    }
}
