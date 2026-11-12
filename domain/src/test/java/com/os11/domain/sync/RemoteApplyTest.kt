@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.ApplyPlan
import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.RemoteApply
import com.os11.domain.logic.sync.RowState
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteApplyTest {
    private fun hlc(wall: Long, device: String = "dev1") = Hlc.format(wall, 0, device)

    private fun upsert(vararg fields: Pair<String, Long>) = Change(
        id = "c",
        operation = Operation.UPSERT,
        entity = "tasks",
        entityId = "t",
        fields = fields.associate { (name, wall) -> name to FieldWrite(JsonPrimitive(name + wall), hlc(wall).raw) },
    )

    private fun delete(wall: Long) =
        Change("d", Operation.DELETE, "tasks", "t", deleteHlc = hlc(wall).raw)

    @Test
    fun `a change for a row the device has never seen is written whole`() {
        val plan = RemoteApply.plan("tasks", RowState(), upsert("title" to 10, "notes" to 10))
        assertEquals(setOf("title", "notes"), (plan as ApplyPlan.Write).fields.keys)
    }

    @Test
    fun `a newer clock wins, an equal or older one is ignored`() {
        val local = RowState(mapOf("title" to hlc(10)))
        assertTrue(RemoteApply.plan("tasks", local, upsert("title" to 11)) is ApplyPlan.Write)
        assertEquals(ApplyPlan.Ignore, RemoteApply.plan("tasks", local, upsert("title" to 10)))
        assertEquals(ApplyPlan.Ignore, RemoteApply.plan("tasks", local, upsert("title" to 9)))
    }

    @Test
    fun `fields of one merge group win or lose together`() {
        // bucket and due_date are the "when" group: one clock for both.
        val local = RowState(mapOf("when" to hlc(20)))
        assertEquals(ApplyPlan.Ignore, RemoteApply.plan("tasks", local, upsert("bucket" to 10, "due_date" to 10)))
        val plan = RemoteApply.plan("tasks", RowState(mapOf("when" to hlc(5))), upsert("bucket" to 10, "due_date" to 10))
        assertEquals(setOf("bucket", "due_date"), (plan as ApplyPlan.Write).fields.keys)
    }

    @Test
    fun `only the groups that win are written`() {
        val local = RowState(mapOf("title" to hlc(20), "notes" to hlc(1)))
        val plan = RemoteApply.plan("tasks", local, upsert("title" to 10, "notes" to 10))
        assertEquals(setOf("notes"), (plan as ApplyPlan.Write).fields.keys)
    }

    @Test
    fun `a delete raises the tombstone, an older or equal one is ignored`() {
        val plan = RemoteApply.plan("tasks", RowState(mapOf("title" to hlc(5))), delete(10))
        assertEquals(hlc(10), (plan as ApplyPlan.Tombstone).tombstone)

        val deleted = RowState(mapOf("title" to hlc(5)), tombstone = hlc(10))
        assertEquals(ApplyPlan.Ignore, RemoteApply.plan("tasks", deleted, delete(10)))
        assertEquals(ApplyPlan.Ignore, RemoteApply.plan("tasks", deleted, delete(7)))
        assertEquals(hlc(12), (RemoteApply.plan("tasks", deleted, delete(12)) as ApplyPlan.Tombstone).tombstone)
    }

    @Test
    fun `a deleted row shows again only when something was written after the delete`() {
        assertTrue(RowState(mapOf("title" to hlc(5))).isVisible)
        assertFalse(RowState(mapOf("title" to hlc(5)), tombstone = hlc(10)).isVisible)
        assertTrue(RowState(mapOf("title" to hlc(5), "notes" to hlc(11)), tombstone = hlc(10)).isVisible)
        assertFalse(RowState(emptyMap(), tombstone = hlc(10)).isVisible)
    }

    @Test
    fun `a write older than the tombstone is kept but does not bring the row back`() {
        // The delete arrived before the row did (it was created, then deleted, on another device).
        val state = RowState(emptyMap(), tombstone = hlc(10))
        val plan = RemoteApply.plan("tasks", state, upsert("title" to 5))
        assertTrue(plan is ApplyPlan.Write)
        val after = RowState(mapOf("title" to hlc(5)), tombstone = hlc(10))
        assertFalse(after.isVisible)
    }
}
