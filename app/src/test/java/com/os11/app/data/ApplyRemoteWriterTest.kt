@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.TagEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.SyncedFields
import com.os11.domain.id.DeterministicIds
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The Room-backed remote writer and peer store (S1): changes made on one device arrive on the other through a real sync
 * session, and every rule of [com.os11.domain.logic.sync.RemoteApply] holds on real tables, including ADR-A18.
 */
@RunWith(RobolectricTestRunner::class)
class ApplyRemoteWriterTest {
    private lateinit var a: RoomDevice
    private lateinit var b: RoomDevice
    private val ws = DeterministicIds.defaultWorkspaceId()
    private val now = "2026-11-12T10:00:00.000Z"

    @Before
    fun setUp() {
        a = RoomDevice("aaaa0001")
        b = RoomDevice("bbbb0002", 1_760_000_000_000L + 5_000)
        a.pairWith(b)
        b.pairWith(a)
    }

    @After
    fun tearDown() {
        a.close()
        b.close()
    }

    private fun task(id: String, title: String, notes: String? = null) =
        TaskEntity(id = id, title = title, notes = notes, workspaceId = ws, createdAt = now, updatedAt = now)

    private fun taskOn(d: RoomDevice, id: String) = runBlocking { d.db.taskDao().getById(id) }

    private fun tombstoneOn(d: RoomDevice, entity: String, id: String) = runBlocking {
        d.db.syncTombstoneDao().getTombstone(entity, id)
    }

    @Test
    fun a_task_made_on_one_device_arrives_on_the_other_with_the_same_fields() = runBlocking {
        a.writer.writeTask(
            task("t1", "Plan", "<p>Notes</p>").copy(priority = 2, isStarred = true, dueDate = "2026-11-20"),
        )

        sync(a, b)

        val onB = taskOn(b, "t1")
        assertNotNull(onB)
        assertEquals(SyncedFields.task(taskOn(a, "t1")!!), SyncedFields.task(onB!!))
        assertEquals(1L, b.db.syncPeerStateDao().getPeerState("aaaa0001")?.lastReceivedSeq)
        assertEquals(1L, a.db.syncPeerStateDao().getPeerState("bbbb0002")?.lastSentSeq)
    }

    @Test
    fun the_newer_edit_wins_on_both_devices() = runBlocking {
        a.writer.writeTask(task("t1", "First"))
        sync(a, b)
        b.clock.advanceBy(10_000)
        b.writer.writeTask(taskOn(b, "t1")!!.copy(title = "From b"))
        a.clock.advanceBy(60_000)
        a.writer.writeTask(taskOn(a, "t1")!!.copy(title = "From a, later"))

        sync(a, b)

        assertEquals("From a, later", taskOn(a, "t1")?.title)
        assertEquals("From a, later", taskOn(b, "t1")?.title)
    }

    @Test
    fun a_delete_hides_the_row_on_the_peer_and_keeps_its_data_in_the_snapshot() = runBlocking {
        a.writer.writeTask(task("t1", "Plan", "<p>Notes</p>"))
        sync(a, b)
        a.clock.advanceBy(1_000)
        a.writer.deleteTask("t1")

        sync(a, b)

        assertNull(taskOn(b, "t1"))
        val snapshot = Json.parseToJsonElement(
            tombstoneOn(b, "tasks", "t1")?.snapshot ?: error("no snapshot"),
        ).jsonObject
        assertEquals(JsonPrimitive("Plan"), snapshot["title"])
        assertEquals(JsonPrimitive("<p>Notes</p>"), snapshot["notes"])
    }

    @Test
    fun an_edit_made_before_hearing_of_a_delete_brings_the_whole_row_back_on_both_devices() = runBlocking {
        // ADR-A18: A edits the title, B deletes the task, neither knows. The notes must survive on both.
        a.writer.writeTask(task("t1", "Plan", "<p>Notes</p>"))
        sync(a, b)
        b.clock.advanceBy(1_000)
        b.writer.deleteTask("t1")
        a.clock.advanceBy(30_000)
        a.writer.writeTask(taskOn(a, "t1")!!.copy(title = "Plan, renamed"))

        sync(a, b)

        for (d in listOf(a, b)) {
            val t = taskOn(d, "t1")
            assertNotNull("task is back on ${d.id}", t)
            assertEquals("Plan, renamed", t?.title)
            assertEquals("<p>Notes</p>", t?.notes)
        }
        assertEquals(SyncedFields.task(taskOn(a, "t1")!!), SyncedFields.task(taskOn(b, "t1")!!))
    }

    @Test
    fun a_task_with_a_reminder_is_deleted_with_its_reminder_on_the_peer() = runBlocking {
        a.writer.writeTask(task("t1", "Plan"))
        a.writer.writeReminder(
            com.os11.app.data.db.entities.ReminderEntity(
                id = "r1",
                taskId = "t1",
                remindAt = "2026-11-20T09:00:00.000Z",
                createdAt = now,
            ),
        )
        sync(a, b)
        assertNotNull(runBlocking { b.db.reminderDao().getById("r1") })
        a.clock.advanceBy(1_000)
        a.writer.deleteTask("t1")

        sync(a, b)

        assertNull(taskOn(b, "t1"))
        assertNull(runBlocking { b.db.reminderDao().getById("r1") })
        assertNotNull(tombstoneOn(b, "reminders", "r1")?.snapshot)
    }

    @Test
    fun a_change_that_points_at_a_missing_row_waits_and_is_applied_when_the_row_arrives() = runBlocking {
        a.writer.writeProject(
            ProjectEntity(id = "p1", workspaceId = ws, name = "Launch", createdAt = now, updatedAt = now),
        )
        a.writer.writeTask(task("t1", "In the project").copy(projectId = "p1"))
        val outbox = a.store.outboxAfter(0, 10)
        val project = outbox.first { it.change.entity == "projects" }
        val taskItem = outbox.first { it.change.entity == "tasks" }

        b.store.applyFromPeer("aaaa0001", listOf(taskItem), taskItem.seq)

        assertNull("the task cannot be created without its project", taskOn(b, "t1"))
        assertEquals(1, b.db.syncPendingDao().getPendingFor("projects", "p1").size)

        b.store.applyFromPeer("aaaa0001", listOf(project), project.seq)

        assertEquals("In the project", taskOn(b, "t1")?.title)
        assertEquals("p1", taskOn(b, "t1")?.projectId)
        assertTrue(b.db.syncPendingDao().getPendingFor("projects", "p1").isEmpty())
    }

    @Test
    fun applying_the_same_batch_twice_changes_nothing() = runBlocking {
        a.writer.writeTask(task("t1", "Plan"))
        a.clock.advanceBy(1_000)
        a.writer.writeTask(taskOn(a, "t1")!!.copy(title = "Plan 2"))
        val items = a.store.outboxAfter(0, 10)

        b.store.applyFromPeer("aaaa0001", items, items.last().seq)
        val once = SyncedFields.task(taskOn(b, "t1")!!)
        b.store.applyFromPeer("aaaa0001", items, items.last().seq)

        assertEquals(once, SyncedFields.task(taskOn(b, "t1")!!))
        assertEquals("Plan 2", taskOn(b, "t1")?.title)
    }

    @Test
    fun a_link_between_a_task_and_a_tag_can_be_removed_and_added_again_from_either_side() = runBlocking {
        a.writer.writeTask(task("t1", "Plan"))
        a.writer.writeTag(TagEntity(id = "g1", name = "urgent", createdAt = now))
        a.writer.writeTaskTag("t1", "g1")
        sync(a, b)
        assertEquals(1, runBlocking { b.db.taskTagDao().getTagsForTasks(listOf("t1")).size })

        // A removes the link; before it hears of that, B puts it back (a newer write than the delete).
        a.clock.advanceBy(1_000)
        a.writer.deleteTaskTag("t1", "g1")
        b.clock.advanceBy(60_000)
        b.writer.writeTaskTag("t1", "g1")

        sync(a, b)

        assertEquals("the link is on A", 1, runBlocking { a.db.taskTagDao().getTagsForTasks(listOf("t1")).size })
        assertEquals("the link is on B", 1, runBlocking { b.db.taskTagDao().getTagsForTasks(listOf("t1")).size })
    }

    @Test
    fun a_second_session_with_nothing_new_applies_nothing() = runBlocking {
        a.writer.writeTask(task("t1", "Plan"))
        sync(a, b)
        val cursor = b.store.cursorFrom("aaaa0001")

        sync(a, b)

        assertEquals(cursor, b.store.cursorFrom("aaaa0001"))
        assertEquals("Plan", taskOn(b, "t1")?.title)
    }
}
