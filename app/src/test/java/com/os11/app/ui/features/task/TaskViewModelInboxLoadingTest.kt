package com.os11.app.ui.features.task

import com.os11.app.service.tag.TagService
import com.os11.app.service.task.TaskItem
import com.os11.app.service.task.TaskService
import com.os11.domain.time.TestClock
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The Inbox must show nothing, not the "Inbox Zero" empty state, until its first list has arrived.
 * `isInboxLoading` is the flag the screen reads for that.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelInboxLoadingTest {

    private val taskService: TaskService = mockk(relaxed = true)
    private val tagService: TagService = mockk(relaxed = true)
    private val clock = TestClock(1_000_000L)
    private val testDispatcher = StandardTestDispatcher()
    private val inboxFlow = MutableSharedFlow<List<TaskItem>>(replay = 1)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { taskService.observeInboxTasks() } returns inboxFlow
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `inbox is loading until the first list arrives and not after`() = runTest(testDispatcher) {
        val viewModel = TaskViewModel(taskService = taskService, tagService = tagService, clock = clock)
        backgroundScope.launch { viewModel.inboxTasks.collect {} }
        runCurrent()

        assertTrue("no list has arrived yet, so the inbox is still loading", viewModel.isInboxLoading.value)

        inboxFlow.emit(emptyList())
        // The ViewModel flattens the list on Dispatchers.Default (a real thread the test scheduler does not
        // control), so wait for the flag in real time, with a timeout.
        withContext(Dispatchers.Default) {
            withTimeout(WAIT_MS) { viewModel.isInboxLoading.first { loading -> !loading } }
        }

        assertFalse("the first list arrived, so loading is over", viewModel.isInboxLoading.value)
        assertEquals(0, viewModel.inboxTasks.value.size)
    }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
