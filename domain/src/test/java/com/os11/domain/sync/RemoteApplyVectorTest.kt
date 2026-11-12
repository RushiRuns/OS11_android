@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.ApplyPlan
import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.logic.sync.MergeGroups
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.RemoteApply
import com.os11.domain.logic.sync.RowState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@Serializable
private data class VectorFile(val cases: List<Vector>)

@Serializable
private data class Vector(
    val id: String,
    val entity: String,
    val local: VectorLocal,
    val change: VectorChange,
    val expect: VectorExpect,
    val visibleAfter: Boolean,
)

@Serializable
private data class VectorLocal(val groupClocks: Map<String, String>, val tombstone: String? = null)

@Serializable
private data class VectorChange(
    val operation: String,
    val fields: Map<String, VectorField> = emptyMap(),
    val deleteHlc: String? = null,
)

@Serializable
private data class VectorField(val hlc: String)

@Serializable
private data class VectorExpect(
    val plan: String,
    val writtenFields: List<String> = emptyList(),
    val tombstone: String? = null,
)

/**
 * Runs `vectors/sync/remote_apply_vectors.json`, the cases the desktop must also pass: the same plan and the same
 * visibility for the same local state and change.
 */
class RemoteApplyVectorTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `every shared vector gives the expected plan and visibility`() {
        val text = javaClass.classLoader.getResourceAsStream("vectors/sync/remote_apply_vectors.json")
            ?.bufferedReader()?.use { it.readText() } ?: error("vectors/sync/remote_apply_vectors.json not found")
        val vectors = json.decodeFromString<VectorFile>(text).cases
        assertTrue("expected at least 15 vectors", vectors.size >= 15)

        for (v in vectors) {
            val local = RowState(v.local.groupClocks.mapValues { Hlc.parse(it.value) }, v.local.tombstone?.let(Hlc::parse))
            val change = Change(
                id = v.id,
                operation = if (v.change.operation == "delete") Operation.DELETE else Operation.UPSERT,
                entity = v.entity,
                entityId = "row",
                fields = v.change.fields.mapValues { FieldWrite(JsonPrimitive("v"), it.value.hlc) },
                deleteHlc = v.change.deleteHlc,
            )

            val after = when (val plan = RemoteApply.plan(v.entity, local, change)) {
                ApplyPlan.Ignore -> {
                    assertEquals("[${v.id}] plan", "ignore", v.expect.plan)
                    local
                }
                is ApplyPlan.Write -> {
                    assertEquals("[${v.id}] plan", "write", v.expect.plan)
                    assertEquals("[${v.id}] fields", v.expect.writtenFields, plan.fields.keys.sorted())
                    val clocks = local.groupClocks.toMutableMap()
                    plan.fields.forEach { (f, w) -> clocks[MergeGroups.getGroupName(v.entity, f)] = Hlc.parse(w.hlc) }
                    local.copy(groupClocks = clocks)
                }
                is ApplyPlan.Tombstone -> {
                    assertEquals("[${v.id}] plan", "tombstone", v.expect.plan)
                    assertEquals("[${v.id}] tombstone", v.expect.tombstone, plan.tombstone.raw)
                    local.copy(tombstone = plan.tombstone)
                }
            }
            assertEquals("[${v.id}] visible after", v.visibleAfter, after.isVisible)
        }
    }
}
