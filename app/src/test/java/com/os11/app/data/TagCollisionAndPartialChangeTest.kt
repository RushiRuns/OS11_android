@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import androidx.room.useWriterConnection
import com.os11.app.data.db.entities.TagEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.SyncItem
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Two things the first real phone test showed (2026-11-17):
 *  - two tags with the same name and different ids (SYNC.md section 7): the phone failed on its unique name index and
 *    lost the whole batch;
 *  - a change that carries only some fields of a row the phone never received made an empty row, as it did on the desktop.
 */
@RunWith(RobolectricTestRunner::class)
class TagCollisionAndPartialChangeTest {
    private val ws = DeterministicIds.defaultWorkspaceId()
    private val now = "2026-11-17T10:00:00.000Z"
    private lateinit var a: RoomDevice
    private lateinit var b: RoomDevice

    @Before
    fun setUp() {
        a = RoomDevice("aaaa0001")
        b = RoomDevice("bbbb0002")
        a.pairWith(b)
        b.pairWith(a)
    }

    @After
    fun tearDown() {
        a.close()
        b.close()
    }

    private fun task(id: String, title: String) =
        TaskEntity(id = id, title = title, workspaceId = ws, sortOrder = 1.0, createdAt = now, updatedAt = now)

    private fun tagsOf(d: RoomDevice) = runBlocking {
        d.db.tagDao().getAll().map { it.id to it.name }.sortedBy { it.first }
    }
    private fun linksOf(d: RoomDevice) =
        runBlocking { d.db.taskTagDao().getAll().map { it.taskId to it.tagId }.sortedBy { it.first } }

    /** Both devices make the tag "Work" on their own, each tags a task with it, then they sync. */
    private fun bothMakeWork(idOnA: String, idOnB: String) = runBlocking {
        a.writer.writeTag(TagEntity(id = idOnA, name = "Work", createdAt = now))
        a.writer.writeTask(task("task-a", "On A"))
        a.writer.writeTaskTag("task-a", idOnA)
        b.writer.writeTag(TagEntity(id = idOnB, name = "Work", createdAt = now))
        b.writer.writeTask(task("task-b", "On B"))
        b.writer.writeTaskTag("task-b", idOnB)
        sync(a, b)
        sync(a, b)
        sync(a, b)
    }

    @Test
    fun `two tags with one name become one on both devices, the lower id wins, and the links follow it - A has the lower id`() {
        bothMakeWork(idOnA = "0000-low", idOnB = "ffff-high")
        assertEquals(listOf("0000-low" to "Work"), tagsOf(a))
        assertEquals(tagsOf(a), tagsOf(b))
        // both tasks carry the surviving tag on both devices
        assertEquals(listOf("task-a" to "0000-low", "task-b" to "0000-low"), linksOf(a))
        assertEquals(linksOf(a), linksOf(b))
        // the loser is deleted for good on both
        assertNotNull(runBlocking { a.db.syncTombstoneDao().getTombstone("tags", "ffff-high") })
        assertNotNull(runBlocking { b.db.syncTombstoneDao().getTombstone("tags", "ffff-high") })
    }

    @Test
    fun `the same when the other device has the lower id`() {
        bothMakeWork(idOnA = "ffff-high", idOnB = "0000-low")
        assertEquals(listOf("0000-low" to "Work"), tagsOf(a))
        assertEquals(tagsOf(a), tagsOf(b))
        assertEquals(listOf("task-a" to "0000-low", "task-b" to "0000-low"), linksOf(a))
        assertEquals(linksOf(a), linksOf(b))
    }

    @Test
    fun `no batch is lost to the clash and what else was in it still arrives`() {
        runBlocking {
            a.writer.writeTag(TagEntity(id = "ffff-high", name = "Work", createdAt = now))
            b.writer.writeTag(TagEntity(id = "0000-low", name = "Work", createdAt = now))
            a.writer.writeTask(task("task-a", "Written after the tag on A"))
            b.writer.writeTask(task("task-b", "Written after the tag on B"))
        }
        sync(a, b)
        sync(a, b)
        assertNotNull(runBlocking { a.db.taskDao().getById("task-b") })
        assertNotNull(runBlocking { b.db.taskDao().getById("task-a") })
    }

    @Test
    fun `a sub-tag of the losing tag moves to the winner`() {
        runBlocking {
            a.writer.writeTag(TagEntity(id = "ffff-high", name = "Work", createdAt = now))
            a.writer.writeTag(TagEntity(id = "kid", name = "Meetings", parentTagId = "ffff-high", createdAt = now))
            b.writer.writeTag(TagEntity(id = "0000-low", name = "Work", createdAt = now))
        }
        sync(a, b)
        sync(a, b)
        sync(a, b)
        assertEquals("0000-low", runBlocking { a.db.tagDao().getById("kid")!!.parentTagId })
        assertEquals("0000-low", runBlocking { b.db.tagDao().getById("kid")!!.parentTagId })
    }

    // --- a change with only some of a row's fields ---

    private fun partial(device: RoomDevice, id: String, seq: Long, fields: Map<String, String?>, hlc: String): Unit =
        runBlocking {
            device.store.applyFromPeer(
                "bbbb0002",
                listOf(
                    SyncItem(
                        seq,
                        Change(
                            id = "c-$seq",
                            operation = Operation.UPSERT,
                            entity = "tasks",
                            entityId = id,
                            fields = fields.mapValues { (_, v) ->
                                FieldWrite(
                                    if (v ==
                                        null
                                    ) {
                                        kotlinx.serialization.json.JsonNull
                                    } else {
                                        JsonPrimitive(v)
                                    },
                                    hlc,
                                )
                            },
                        ),
                    ),
                ),
                seq,
            )
        }

    @Test
    fun `a change that sets only My Day on a task never received does not make an empty task`() {
        partial(a, "ghost", 1, mapOf("my_day_date" to "2026-11-17"), "1760000100000-0000-bbbb0002")
        assertNull(runBlocking { a.db.taskDao().getById("ghost") })
        assertEquals(0, runBlocking { a.db.taskDao().getAll().count { it.title.isEmpty() } })
    }

    @Test
    fun `it is applied after the creation arrives, whichever came first`() {
        partial(a, "ghost", 1, mapOf("my_day_date" to "2026-11-17"), "1760000100000-0000-bbbb0002")
        partial(
            a,
            "ghost",
            2,
            mapOf("title" to "The real task", "notes" to "kept", "workspace_id" to ws),
            "1760000050000-0000-bbbb0002",
        )
        val task = runBlocking { a.db.taskDao().getById("ghost") }
        assertNotNull(task)
        assertEquals("The real task", task!!.title)
        assertEquals("kept", task.notes)
        assertEquals("2026-11-17", task.myDayDate)
    }

    @Test
    fun `a change to a task that is here applies whatever fields it carries`() {
        runBlocking { a.writer.writeTask(task("t1", "Mine")) }
        partial(a, "t1", 1, mapOf("my_day_date" to "2026-11-17"), "1760000100000-0000-bbbb0002")
        val t = runBlocking { a.db.taskDao().getById("t1")!! }
        assertEquals("Mine", t.title)
        assertEquals("2026-11-17", t.myDayDate)
    }

    @Test
    fun `a change with only a title for a task never received waits and does not fail the batch`() {
        // what the real desktop sent on 2026-11-17: a title edit of a task that another phone had created
        partial(a, "sync-mobile", 1, mapOf("title" to "Sync mobile 1"), "1760000100000-0000-bbbb0002")
        assertNull(runBlocking { a.db.taskDao().getById("sync-mobile") })
        assertEquals(0, runBlocking { a.db.syncConflictLogDao().getConflictsForEntity("tasks", "sync-mobile").size })
    }

    @Test
    fun `a change the tables refuse is set aside and the rest of the batch still applies`() {
        // a database that refuses one task, as a table that refuses a value does
        runBlocking {
            a.db.useWriterConnection { connection ->
                connection.usePrepared(
                    "CREATE TRIGGER refuse_bad BEFORE INSERT ON tasks WHEN NEW.title = 'Bad' " +
                        "BEGIN SELECT RAISE(ABORT, 'refused'); END",
                ) { it.step() }
            }
        }
        val hlc = "1760000100000-0000-bbbb0002"
        val bad = SyncItem(
            1,
            Change(
                id = "c-bad",
                operation = Operation.UPSERT,
                entity = "tasks",
                entityId = "bad",
                fields = mapOf(
                    "title" to FieldWrite(JsonPrimitive("Bad"), hlc),
                    "workspace_id" to FieldWrite(JsonPrimitive(ws), hlc),
                ),
            ),
        )
        val good = SyncItem(
            2,
            Change(
                id = "c-good",
                operation = Operation.UPSERT,
                entity = "tasks",
                entityId = "good",
                fields = mapOf(
                    "title" to FieldWrite(JsonPrimitive("Good"), hlc),
                    "workspace_id" to FieldWrite(JsonPrimitive(ws), hlc),
                ),
            ),
        )
        runBlocking { a.store.applyFromPeer("bbbb0002", listOf(bad, good), 2) }

        assertNotNull(runBlocking { a.db.taskDao().getById("good") })
        assertEquals(2L, runBlocking { a.store.cursorFrom("bbbb0002") }) // the batch went through: no endless retry
        val logged = runBlocking { a.db.syncConflictLogDao().getConflictsForEntity("tasks", "bad") }
        assertEquals(listOf("__rejected__"), logged.map { it.field })
    }
}
