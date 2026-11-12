@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.SyncedFields
import com.os11.domain.id.DeterministicIds
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

/**
 * Two real databases, the real writers and real sync sessions: random creates, edits and permanent deletes on both
 * devices with sessions in between; at the end both must hold the same rows, tombstones and kept data (the simulator's
 * test, run over Room).
 */
@RunWith(RobolectricTestRunner::class)
class RoomSyncConvergenceTest {
    private val ws = DeterministicIds.defaultWorkspaceId()
    private val now = "2026-11-12T10:00:00.000Z"

    private fun view(d: RoomDevice, ids: List<String>): Map<String, Any?> = runBlocking {
        ids.associateWith { id ->
            val task = d.db.taskDao().getById(id)?.let(SyncedFields::task)
            val tombstone = d.db.syncTombstoneDao().getTombstone("tasks", id)
            Triple(
                task,
                tombstone?.hlc,
                tombstone?.snapshot?.let { Json.parseToJsonElement(it).jsonObject.toMap() },
            )
        }
    }

    private fun run(seed: Long): Boolean = runBlocking {
        val random = Random(seed)
        val a = RoomDevice("aaaa0001", 1_760_000_000_000L + random.nextLong(0, 600_000))
        val b = RoomDevice("bbbb0002", 1_760_000_000_000L + random.nextLong(0, 600_000))
        a.pairWith(b)
        b.pairWith(a)
        val ids = mutableListOf<String>()
        try {
            repeat(30) {
                val d = if (random.nextBoolean()) a else b
                d.clock.advanceBy(random.nextLong(1, 60_000))
                val here = ids.filter { d.db.taskDao().getById(it) != null }
                val roll = random.nextInt(100)
                when {
                    roll < 30 || here.isEmpty() -> {
                        val id = "t${ids.size}"
                        ids += id
                        d.writer.writeTask(
                            TaskEntity(
                                id = id,
                                title = "T${random.nextInt(9)}",
                                notes = "n${random.nextInt(9)}",
                                workspaceId = ws,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                    }
                    roll < 80 -> {
                        val id = here.random(random)
                        val t = d.db.taskDao().getById(id)!!
                        d.writer.writeTask(
                            when (random.nextInt(4)) {
                                0 -> t.copy(title = "E${random.nextInt(99)}")
                                1 -> t.copy(notes = "m${random.nextInt(99)}")
                                2 -> t.copy(priority = random.nextInt(4))
                                else -> t.copy(isCompleted = !t.isCompleted)
                            },
                        )
                    }
                    else -> d.writer.deleteTask(here.random(random))
                }
                if (random.nextInt(100) < 25) sync(a, b)
            }
            sync(a, b)
            sync(a, b)
            view(a, ids) == view(b, ids)
        } finally {
            a.close()
            b.close()
        }
    }

    @Test
    fun two_room_devices_with_random_edits_and_deletes_end_up_identical() {
        val failures = (1L..25L).filter { !run(it) }
        assertEquals("seeds that did not converge: $failures", 0, failures.size)
    }
}
