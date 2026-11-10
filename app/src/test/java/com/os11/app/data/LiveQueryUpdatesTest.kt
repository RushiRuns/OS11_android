package com.os11.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.TrackedWriter
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.time.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

/**
 * A list on screen is a live Room query. Writes made through [TrackedWriter] must make that query emit again,
 * otherwise the screen keeps showing the old list until it is recreated.
 *
 * These tests use the real database, the real writer and the real Inbox query.
 */
@RunWith(RobolectricTestRunner::class)
class LiveQueryUpdatesTest {

    private lateinit var db: OS11Database
    private lateinit var clock: TestClock
    private lateinit var writer: TrackedWriter
    private val workspaceId = DeterministicIds.defaultWorkspaceId()

    @Before
    fun setup() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = OS11Database.buildInMemory(context)
        clock = TestClock(1_000_000L)
        writer = TrackedWriter(db, DefaultHlcClock(clock, "device01"), clock, DefaultIdGenerator())
        DatabaseInitializer.seedDefaults(db, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun task(title: String, parentTaskId: String? = null) = TaskEntity(
        id = UUID.randomUUID().toString(),
        title = title,
        workspaceId = workspaceId,
        parentTaskId = parentTaskId,
        sortOrder = 1.0,
        createdAt = clock.nowIso(),
        updatedAt = clock.nowIso(),
    )

    /** Collects the Inbox query's ids into a channel, the way a screen's ViewModel would. */
    private fun kotlinx.coroutines.CoroutineScope.collectInboxIds(sink: Channel<Set<String>>) =
        launch(Dispatchers.Default) {
            db.taskDao().observeInboxSlim().collect { rows -> sink.trySend(rows.map { it.id }.toSet()) }
        }

    /** Waits, in real time, for an emission that satisfies [predicate]. Fails the test on timeout. */
    private suspend fun Channel<Set<String>>.awaitEmission(predicate: (Set<String>) -> Boolean): Set<String> =
        withTimeout(WAIT_MS) {
            var latest = receive()
            while (!predicate(latest)) latest = receive()
            latest
        }

    @Test
    fun `inbox query emits again after a task is inserted through the writer`() = runBlocking {
        val sink = Channel<Set<String>>(Channel.UNLIMITED)
        val job = collectInboxIds(sink)
        sink.awaitEmission { true }

        val added = writer.writeTask(task("added after the first emission"))

        val ids = sink.awaitEmission { added.id in it }
        assertTrue("the new task shows up in the live Inbox list", added.id in ids)
        job.cancel()
    }

    @Test
    fun `inbox query emits again after a task is moved under a parent`() = runBlocking {
        val parent = writer.writeTask(task("parent"))
        val child = writer.writeTask(task("child"))
        val sink = Channel<Set<String>>(Channel.UNLIMITED)
        val job = collectInboxIds(sink)
        sink.awaitEmission { child.id in it }

        writer.writeTask(child.copy(parentTaskId = parent.id, updatedAt = clock.nowIso()))

        val ids = sink.awaitEmission { child.id !in it }
        assertTrue("the indented task leaves the live Inbox list", child.id !in ids)
        assertTrue("the parent stays", parent.id in ids)
        job.cancel()
    }

    @Test
    fun `control - inbox query emits again after a plain DAO insert`() = runBlocking {
        val sink = Channel<Set<String>>(Channel.UNLIMITED)
        val job = collectInboxIds(sink)
        sink.awaitEmission { true }

        val added = task("added straight through the DAO")
        db.taskDao().upsert(added)

        val ids = sink.awaitEmission { added.id in it }
        assertTrue("a write made through Room itself reaches the live query", added.id in ids)
        job.cancel()
    }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
