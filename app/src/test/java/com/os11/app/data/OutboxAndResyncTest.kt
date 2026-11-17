@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import androidx.room.useWriterConnection
import com.os11.app.data.db.entities.DeviceEntity
import com.os11.app.data.db.entities.SyncPeerStateEntity
import com.os11.app.data.db.entities.TaskEntity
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
 * The outbox is cleaned up once every computer has confirmed it, and a full resync reaches a computer that the cleaned-up
 * outbox alone could not bring up to date (SYNC.md section 8).
 */
@RunWith(RobolectricTestRunner::class)
class OutboxAndResyncTest {
    private val ws = DeterministicIds.defaultWorkspaceId()
    private val now = "2025-10-09T10:00:00.000Z"
    private val day = 24L * 60 * 60 * 1000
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

    private fun task(id: String, title: String) =
        TaskEntity(id = id, title = title, workspaceId = ws, sortOrder = 1.0, createdAt = now, updatedAt = now)

    private fun write(d: RoomDevice, count: Int, prefix: String = "T") = runBlocking {
        repeat(count) { d.writer.writeTask(task("$prefix$it", "$prefix $it")) }
    }

    private fun seqs(d: RoomDevice) = runBlocking { d.db.syncQueueDao().getAfter(0, 100_000).map { it.seq } }

    private fun confirm(d: RoomDevice, peer: RoomDevice, seq: Long) = runBlocking {
        d.db.syncPeerStateDao().upsert(
            SyncPeerStateEntity(peer.id, lastSentSeq = seq, lastSyncedAt = d.clock.nowIso()),
        )
    }

    private fun prune(d: RoomDevice) = runBlocking { d.maintenance.prune() }

    private fun titles(d: RoomDevice) = runBlocking {
        d.db.taskDao().getAll().map { it.id to it.title }.sortedBy { it.first }
    }

    @Test
    fun `nothing is deleted while no computer is paired`() {
        val lonely = RoomDevice("cccc0003")
        write(lonely, 4)
        lonely.clock.advanceBy(60 * day)
        assertEquals(0, prune(lonely))
        assertEquals(4, seqs(lonely).size)
        lonely.close()
    }

    @Test
    fun `what the computer confirmed goes once it is older than 14 days and the newest row stays`() {
        write(phone, 6)
        val all = seqs(phone)
        confirm(phone, computer, all[3])
        phone.clock.advanceBy(15 * day)

        assertEquals(4, prune(phone))
        assertEquals(all.drop(4), seqs(phone))

        confirm(phone, computer, all.last() + 1_000)
        assertEquals(1, prune(phone))
        assertEquals(listOf(all.last()), seqs(phone))
    }

    @Test
    fun `what is not confirmed or is younger than 14 days stays`() {
        write(phone, 5)
        val all = seqs(phone)
        phone.clock.advanceBy(60 * day)
        assertEquals(0, prune(phone)) // nothing confirmed yet: the paired computer holds everything back

        confirm(phone, computer, all.last())
        phone.clock.set(1_760_000_000_000L + 13 * day) // 13 days after the rows were written
        assertEquals(0, prune(phone))
    }

    @Test
    fun `a young row in the middle stops the cleaning at it, so the numbers left have no gap`() {
        write(phone, 3, "old")
        phone.clock.advanceBy(20 * day)
        write(phone, 1, "young")
        phone.clock.set(1_760_000_000_000L) // a clock that was set back: these rows look old again
        write(phone, 3, "back")
        phone.clock.set(1_760_000_000_000L + 20 * day)
        val all = seqs(phone)
        confirm(phone, computer, all.last())

        assertEquals(3, prune(phone))
        assertEquals(all.drop(3), seqs(phone))
    }

    @Test
    fun `the slowest computer decides, and one that has been away for 90 days does not count`() {
        val tablet = RoomDevice("dddd0004")
        phone.pairWith(tablet)
        write(phone, 6)
        val all = seqs(phone)
        confirm(phone, computer, all[4])
        confirm(phone, tablet, all[1])
        phone.clock.advanceBy(20 * day)
        assertEquals(2, prune(phone)) // up to what the tablet confirmed

        // three months later the tablet is long gone: only the computer, seen a moment ago, counts
        phone.clock.advanceBy(100 * day)
        confirm(phone, computer, all[4])
        assertEquals(3, prune(phone))
        assertEquals(all.drop(5), seqs(phone)) // the newest row always stays
        tablet.close()
    }

    @Test
    fun `a computer paired after the outbox was cleaned up still gets everything`() {
        runBlocking {
            phone.writer.writeTask(task("keep", "Plan the launch"))
            phone.writer.writeTask(task("gone", "Will be deleted"))
        }
        sync(phone, computer)
        runBlocking {
            phone.writer.writeTask(task("keep", "Plan the launch (v2)"))
            phone.writer.deleteTask("gone")
        }
        sync(phone, computer)
        phone.clock.advanceBy(40 * day)
        val removed = prune(phone)
        assertTrue("the confirmed history was cleaned up: $removed", removed > 2)

        // another computer pairs now: from number 0 the outbox no longer has the first changes
        val another = RoomDevice("eeee0005")
        phone.pairWith(another)
        another.pairWith(phone)
        sync(another, phone)

        assertEquals(titles(phone), titles(another))
        assertEquals("Plan the launch (v2)", titles(another).single { it.first == "keep" }.second)
        assertNull(runBlocking { another.db.taskDao().getById("gone") })
        another.close()
    }

    @Test
    fun `a computer that is ahead of our numbering gets the new changes instead of ignoring them`() {
        write(phone, 3)
        sync(phone, computer)
        val highest = seqs(phone).last()
        // this phone's data came back from an older copy: the computer has applied far more than the outbox holds
        runBlocking {
            computer.db.syncPeerStateDao().upsert(
                computer.db.syncPeerStateDao().getPeerState(phone.id)!!.copy(lastReceivedSeq = highest + 500),
            )
        }
        runBlocking { phone.writer.writeTask(task("after", "Written after the restore")) }

        sync(phone, computer)

        assertNotNull(runBlocking { computer.db.taskDao().getById("after") })
        // the snapshot rows were numbered above what the computer believed it had, so none of them was ignored
        assertTrue(seqs(phone).any { it > highest + 500 })
        // and the ordinary changes that follow keep flowing
        runBlocking { phone.writer.writeTask(task("later", "Even later")) }
        sync(phone, computer)
        assertNotNull(runBlocking { computer.db.taskDao().getById("later") })
    }

    @Test
    fun `asking for everything brings back what this phone lost, and asking twice changes nothing`() {
        runBlocking { computer.writer.writeTask(task("important", "Important")) }
        sync(phone, computer)
        assertNotNull(runBlocking { phone.db.taskDao().getById("important") })

        // the phone's data is lost without the phone knowing: its cursor still says it has everything, and so did its clocks
        runBlocking {
            phone.db.taskDao().deleteById("important")
            phone.db.useWriterConnection { connection ->
                connection.usePrepared(
                    "DELETE FROM sync_field_clock WHERE entity = 'tasks' AND entity_id = 'important'",
                ) {
                    it.step()
                }
            }
        }
        sync(phone, computer)
        assertNull(runBlocking { phone.db.taskDao().getById("important") }) // an ordinary session does not know

        sync(phone, computer, aAsksForEverything = true)

        assertEquals("Important", runBlocking { phone.db.taskDao().getById("important") }?.title)
        val before = titles(phone)
        sync(phone, computer, aAsksForEverything = true)
        assertEquals(before, titles(phone))
        assertEquals(titles(computer), titles(phone))
    }

    @Test
    fun `a second snapshot is not queued while the first has not been confirmed`() {
        write(phone, 3)
        val first = runBlocking { phone.store.resyncFor(computer.id, "user_asked") }
        val highest = seqs(phone).last()
        val second = runBlocking { phone.store.resyncFor(computer.id, "user_asked") }

        assertTrue(first!!.contains("snapshot queued"))
        assertTrue(second!!.contains("already on its way"))
        assertEquals(highest, seqs(phone).last())
    }

    @Test
    fun `a device made only to apply changes cannot make a snapshot`() {
        // the real store without snapshot support answers null, so the session says resync_unsupported
        val db = phone.db
        val bare = com.os11.app.data.sync.RoomSyncPeerStore(
            db,
            com.os11.app.data.sync.ApplyRemoteWriter(
                db,
                com.os11.domain.logic.sync.DefaultHlcClock(phone.clock, phone.id),
                phone.clock,
            ),
            phone.clock,
            phone.id,
        )
        assertNull(runBlocking { bare.resyncFor(computer.id, "x") })
        assertNull(runBlocking { bare.ensureOutboxCovers(computer.id, 5) })
    }

    @Test
    fun `devices rows are what the cleaning reads`() {
        // a paired computer that has never synced holds the outbox back: its row exists, its confirmations are 0
        runBlocking {
            phone.db.deviceDao().upsert(
                DeviceEntity(
                    id = "ffff0006",
                    deviceName = "new",
                    deviceType = "test",
                    createdAt = phone.clock.nowIso(),
                ),
            )
        }
        write(phone, 4)
        confirm(phone, computer, seqs(phone).last())
        phone.clock.advanceBy(30 * day)
        assertEquals(0, prune(phone))
    }
}
