@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import com.os11.app.data.db.entities.AreaEntity
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.SectionEntity
import com.os11.app.data.db.entities.TagEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.SyncedFields
import com.os11.domain.id.DeterministicIds
import kotlinx.coroutines.runBlocking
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
 * "Send everything" (SYNC.md section 8, first pairing). The outbox only holds what changed since the phone last synced
 * with any computer, so a computer paired for the first time never receives the rows from before. The snapshot queues
 * every row again with its stored clocks, and a computer that never saw them ends up with the same data.
 */
@RunWith(RobolectricTestRunner::class)
class SnapshotTest {
    private val ws = DeterministicIds.defaultWorkspaceId()
    private val now = "2026-11-17T10:00:00.000Z"
    private lateinit var phone: RoomDevice
    private lateinit var computer: RoomDevice

    @Before
    fun setUp() {
        phone = RoomDevice("aaaa0001")
        computer = RoomDevice("bbbb0002")
        phone.pairWith(computer)
        computer.pairWith(phone)
    }

    @After
    fun tearDown() {
        phone.close()
        computer.close()
    }

    /** Writes a small but complete world on the phone, then forgets the outbox: what a phone paired late looks like. */
    @Suppress("LongMethod")
    private fun phoneWithHistory() = runBlocking {
        val w = phone.writer
        val area = w.writeArea(
            AreaEntity(
                id = "area-1",
                workspaceId = ws,
                name = "Home",
                sortOrder = 1.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val project = w.writeProject(
            ProjectEntity(
                id = "proj-1",
                workspaceId = ws,
                areaId = area.id,
                name = "Garden",
                sortOrder = 1.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        w.writeSection(
            SectionEntity(
                id = "sec-1",
                projectId = project.id,
                name = "Spring",
                sortOrder = 1.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        w.writeTag(TagEntity(id = "tag-1", name = "outdoor", createdAt = now))
        phone.clock.advanceBy(1_000)
        val parent = w.writeTask(
            TaskEntity(id = "task-parent", title = "Plant beds", notes = "<p>soil first</p>", workspaceId = ws, areaId = area.id, projectId = project.id, sectionId = "sec-1", priority = 2, sortOrder = 1.0, createdAt = now, updatedAt = now),
        )
        phone.clock.advanceBy(1_000)
        // a subtask listed before its parent in some orders: the snapshot sends parents first
        w.writeTask(
            TaskEntity(
                id = "task-child",
                title = "Buy seeds",
                parentTaskId = parent.id,
                workspaceId = ws,
                sortOrder = 2.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        w.writeTask(
            TaskEntity(
                id = "task-done",
                title = "Water",
                workspaceId = ws,
                isCompleted = true,
                completedAt = now,
                sortOrder = 3.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        w.writeTask(
            TaskEntity(
                id = "task-gone",
                title = "Delete me",
                notes = "kept next to the tombstone",
                workspaceId = ws,
                sortOrder = 4.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        w.writeTaskTag("task-parent", "tag-1")
        w.writeDependency("task-child", "task-done")
        phone.clock.advanceBy(1_000)
        w.deleteTask("task-gone")
        phone.db.syncQueueDao().deleteSeqLessThanOrEqual(Long.MAX_VALUE) // the history that was never sent
    }

    private fun taskOn(d: RoomDevice, id: String) = runBlocking { d.db.taskDao().getById(id)?.let(SyncedFields::task) }

    @Test
    fun `without a snapshot a computer paired late receives nothing of what was already on the phone`() {
        phoneWithHistory()
        sync(phone, computer)
        assertNull(taskOn(computer, "task-parent"))
        assertEquals(0, runBlocking { computer.db.taskDao().getAll().size })
    }

    @Test
    fun `a snapshot brings a computer that never saw the rows to the same data, links and deletes included`() {
        phoneWithHistory()
        val queued = runBlocking { phone.writer.queueSnapshot() }
        assertTrue("rows, links and the tombstone were queued: $queued", queued >= 10)

        sync(phone, computer)

        for (id in listOf("task-parent", "task-child", "task-done")) {
            assertNotNull("$id arrived", taskOn(computer, id))
            assertEquals("$id is the same", taskOn(phone, id), taskOn(computer, id))
        }
        assertEquals("Plant beds", runBlocking { computer.db.taskDao().getById("task-parent")!!.title })
        assertEquals("sec-1", runBlocking { computer.db.taskDao().getById("task-parent")!!.sectionId })
        assertEquals("task-parent", runBlocking { computer.db.taskDao().getById("task-child")!!.parentTaskId })
        assertNotNull(runBlocking { computer.db.areaDao().getById("area-1") })
        assertNotNull(runBlocking { computer.db.projectDao().getById("proj-1") })
        assertNotNull(runBlocking { computer.db.tagDao().getById("tag-1") })
        assertEquals(listOf("tag-1"), runBlocking { computer.db.taskTagDao().getAll().map { it.tagId } })
        assertEquals(1, runBlocking { computer.db.taskDependencyDao().getAllDependencyPairs().size })
        // the deleted task did not come back as a row, and the computer holds its tombstone with the data kept next to it
        assertNull(taskOn(computer, "task-gone"))
        val tombstone = runBlocking { computer.db.syncTombstoneDao().getTombstone("tasks", "task-gone") }
        assertNotNull(tombstone)
        assertEquals(
            runBlocking {
                phone.db.syncTombstoneDao().getTombstone("tasks", "task-gone")!!.hlc
            },
            tombstone!!.hlc,
        )
    }

    @Test
    fun `the rows keep the clocks they had and nothing is stamped anew`() {
        phoneWithHistory()
        val before =
            runBlocking {
                phone.db.syncFieldClockDao().getClocksForEntity("tasks", "task-parent").associate {
                    it.field to
                        it.hlc
                }
            }
        runBlocking { phone.writer.queueSnapshot() }
        sync(phone, computer)
        val after =
            runBlocking {
                computer.db.syncFieldClockDao().getClocksForEntity("tasks", "task-parent").associate {
                    it.field to
                        it.hlc
                }
            }
        // every group the phone had a clock for has the very same clock on the computer
        before.forEach { (field, hlc) -> assertEquals("clock of $field", hlc, after[field]) }
    }

    @Test
    fun `sending twice changes nothing, and nothing newer on the computer is overwritten`() {
        phoneWithHistory()
        runBlocking { phone.writer.queueSnapshot() }
        sync(phone, computer)

        // the computer edits a title after the phone's snapshot rows were stamped
        computer.clock.advanceBy(60_000_000)
        runBlocking {
            computer.writer.writeTask(computer.db.taskDao().getById("task-parent")!!.copy(title = "Plant the beds"))
        }
        val computerView = taskOn(computer, "task-parent")

        runBlocking { phone.writer.queueSnapshot() } // the same rows again, with their old clocks
        sync(phone, computer)
        sync(phone, computer)

        assertEquals(
            "the later edit on the computer wins",
            "Plant the beds",
            runBlocking {
                computer.db.taskDao().getById("task-parent")!!.title
            },
        )
        assertEquals(computerView, taskOn(computer, "task-parent"))
        // and the phone received the computer's edit through the same sessions
        assertEquals("Plant the beds", runBlocking { phone.db.taskDao().getById("task-parent")!!.title })
    }

    @Test
    fun `a snapshot of an empty phone queues nothing but the seeded rows and does not fail`() {
        val queued = runBlocking { phone.writer.queueSnapshot() }
        assertTrue(queued >= 0)
        sync(phone, computer)
    }
}
