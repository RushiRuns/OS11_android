@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.AreaEntity
import com.os11.app.data.db.entities.AttachmentEntity
import com.os11.app.data.db.entities.MilestoneEntity
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.ReminderEntity
import com.os11.app.data.db.entities.SectionEntity
import com.os11.app.data.db.entities.TagEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.TrackedWriter
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.time.TestClock
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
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
 * ADR-A18: a permanent delete keeps the row's data next to the tombstone. For every entity that has a delete path, the
 * snapshot must be exactly the fields the matching write sent (so a newer edit from another device can bring the whole
 * row back), and the field clocks must stay.
 */
@RunWith(RobolectricTestRunner::class)
class DeleteKeepsDataTest {
    private lateinit var db: OS11Database
    private lateinit var writer: TrackedWriter
    private val ws = DeterministicIds.defaultWorkspaceId()
    private val now = "2026-11-12T10:00:00.000Z"

    @Before
    fun setup() = runBlocking {
        db = OS11Database.buildInMemory(ApplicationProvider.getApplicationContext<Context>())
        val clock = TestClock(1_700_000_000_000L)
        writer = TrackedWriter(db, DefaultHlcClock(clock, "device01"), clock, DefaultIdGenerator())
        DatabaseInitializer.seedDefaults(db, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** The values the last upsert of this row sent, field by field. */
    private suspend fun sent(entity: String, id: String): Map<String, JsonElement> {
        val row = db.syncQueueDao().getNextBatch(10_000).last {
            it.entity == entity &&
                it.entityId == id &&
                it.operation == "upsert"
        }
        return Json.parseToJsonElement(row.payload).jsonObject.mapValues { it.value.jsonObject.getValue("value") }
    }

    private suspend fun kept(entity: String, id: String): Map<String, JsonElement> {
        val tombstone = db.syncTombstoneDao().getTombstone(entity, id)
        assertNotNull("$entity/$id has a tombstone", tombstone)
        return Json.parseToJsonElement(requireNotNull(tombstone?.snapshot) { "$entity/$id has no snapshot" }).jsonObject
    }

    private suspend fun assertKeepsWhatItSent(entity: String, id: String) {
        assertEquals("$entity snapshot", sent(entity, id), kept(entity, id))
        assertTrue("$entity field clocks stay", db.syncFieldClockDao().getClocksForEntity(entity, id).isNotEmpty())
    }

    @Test
    fun an_area_keeps_its_fields() = runBlocking {
        writer.writeArea(
            AreaEntity(id = "a1", workspaceId = ws, name = "Home", sortOrder = 2.0, createdAt = now, updatedAt = now),
        )
        writer.deleteArea("a1")
        assertKeepsWhatItSent("areas", "a1")
        assertNull(db.areaDao().getById("a1"))
    }

    @Test
    fun a_project_keeps_its_fields() = runBlocking {
        writer.writeProject(
            ProjectEntity(
                id = "p1",
                workspaceId = ws,
                name = "Launch",
                status = "active",
                createdAt = now,
                updatedAt = now,
            ),
        )
        writer.deleteProject("p1")
        assertKeepsWhatItSent("projects", "p1")
    }

    @Test
    fun a_section_a_tag_and_a_milestone_keep_their_fields() = runBlocking {
        writer.writeProject(
            ProjectEntity(id = "p1", workspaceId = ws, name = "Launch", createdAt = now, updatedAt = now),
        )
        writer.writeSection(
            SectionEntity(
                id = "s1",
                projectId = "p1",
                name = "Phase 1",
                sortOrder = 3.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        writer.writeTag(TagEntity(id = "g1", name = "urgent", sortOrder = 1.0, createdAt = now))
        writer.writeMilestone(
            MilestoneEntity(id = "m1", projectId = "p1", title = "Beta", dueDate = "2026-12-01", createdAt = now),
        )

        writer.deleteSection("s1")
        writer.deleteTag("g1")
        writer.deleteMilestone("m1")

        assertKeepsWhatItSent("sections", "s1")
        assertKeepsWhatItSent("tags", "g1")
        assertKeepsWhatItSent("milestones", "m1")
    }

    @Test
    fun a_reminder_and_an_attachment_keep_their_fields() = runBlocking {
        writer.writeTask(TaskEntity(id = "t1", title = "Task", workspaceId = ws, createdAt = now, updatedAt = now))
        writer.writeReminder(
            ReminderEntity(id = "r1", taskId = "t1", remindAt = "2026-11-20T09:00:00.000Z", createdAt = now),
        )
        writer.writeAttachment(
            AttachmentEntity(
                id = "f1",
                taskId = "t1",
                filename = "a.pdf",
                originalName = "Plan.pdf",
                mimeType = "application/pdf",
                sizeBytes = 1234,
                createdAt = now,
            ),
        )
        writer.writeAttachment(
            AttachmentEntity(
                id = "f2", taskId = "t1", filename = "", originalName = "Site", mimeType = "text/uri-list", sizeBytes = 0,
                isLink = true, linkUrl = "https://example.com", createdAt = now,
            ),
        )

        writer.deleteReminder("r1")
        writer.deleteAttachment("f1")
        writer.deleteAttachment("f2")

        assertKeepsWhatItSent("reminders", "r1")
        assertKeepsWhatItSent("attachments", "f1")
        assertKeepsWhatItSent("attachments", "f2")
        assertEquals(JsonPrimitive("https://example.com"), kept("attachments", "f2")["link_url"])
    }

    @Test
    fun a_task_keeps_every_synced_field_and_so_do_the_reminders_and_attachments_deleted_with_it() = runBlocking {
        writer.writeTask(
            TaskEntity(
                id = "t1", title = "Plan the launch", notes = "<p>Call Dana</p>", workspaceId = ws, priority = 2, isStarred = true,
                dueDate = "2026-11-20", sortOrder = 5.0, createdAt = now, updatedAt = now,
            ),
        )
        writer.writeReminder(
            ReminderEntity(id = "r1", taskId = "t1", remindAt = "2026-11-20T09:00:00.000Z", createdAt = now),
        )
        writer.writeAttachment(
            AttachmentEntity(
                id = "f1",
                taskId = "t1",
                filename = "a.pdf",
                originalName = "Plan.pdf",
                mimeType = "application/pdf",
                sizeBytes = 99,
                createdAt = now,
            ),
        )

        writer.deleteTask("t1")

        val snapshot = kept("tasks", "t1")
        assertEquals(JsonPrimitive("Plan the launch"), snapshot["title"])
        assertEquals(JsonPrimitive("<p>Call Dana</p>"), snapshot["notes"])
        assertEquals(JsonPrimitive(2), snapshot["priority"])
        assertEquals(JsonPrimitive("2026-11-20"), snapshot["due_date"])
        // Every synced field is there (an empty one as null), not only the ones that were set.
        assertEquals(28, snapshot.size)
        assertTrue(db.syncFieldClockDao().getClocksForEntity("tasks", "t1").isNotEmpty())
        assertKeepsWhatItSent("reminders", "r1")
        assertKeepsWhatItSent("attachments", "f1")
        assertNull(db.taskDao().getById("t1"))
    }

    @Test
    fun a_link_between_two_rows_keeps_an_empty_snapshot() = runBlocking {
        writer.writeTask(TaskEntity(id = "t1", title = "A", workspaceId = ws, createdAt = now, updatedAt = now))
        writer.writeTag(TagEntity(id = "g1", name = "x", createdAt = now))
        writer.writeTaskTag("t1", "g1")
        writer.deleteTaskTag("t1", "g1")

        assertEquals("{}", db.syncTombstoneDao().getTombstone("task_tags", "t1|g1")?.snapshot)
    }

    @Test
    fun deleting_a_row_that_is_not_there_writes_a_tombstone_without_a_snapshot() = runBlocking {
        writer.deleteArea("never-existed")
        assertNull(db.syncTombstoneDao().getTombstone("areas", "never-existed")?.snapshot)
        assertNotNull(db.syncTombstoneDao().getTombstone("areas", "never-existed"))
    }
}
