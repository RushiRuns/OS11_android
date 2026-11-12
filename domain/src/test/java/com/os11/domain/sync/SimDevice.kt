@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.ApplyPlan
import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.logic.sync.MergeGroups
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.RemoteApply
import com.os11.domain.logic.sync.RowState
import com.os11.domain.time.TestClock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/** One row on a simulated device: the value of each field and the clock of each merge group. */
data class SimRow(
    val values: MutableMap<String, JsonElement> = mutableMapOf(),
    val clocks: MutableMap<String, Hlc> = mutableMapOf(),
)

/** What two devices must agree on once they have seen the same changes. */
data class SimSnapshot(
    val rows: Map<String, Pair<Map<String, JsonElement>, Map<String, Hlc>>>,
    val tombstones: Map<String, Hlc>,
    val visible: Set<String>,
)

/**
 * A device with no database: rows in a map, a real [DefaultHlcClock], a log of every change it made (the outbox) and
 * the same [RemoteApply] rules the Room-backed writer will use. Local writes follow SYNC.md section 5: one tick per
 * write, every field of a touched merge group carried under that clock.
 */
class SimDevice(val name: String, val clock: TestClock) {
    private val hlc = DefaultHlcClock(clock, name)
    val rows = mutableMapOf<String, SimRow>()
    val tombstones = mutableMapOf<String, Hlc>()
    val outbox = mutableListOf<Change>()
    private var changeCounter = 0

    private fun state(key: String) = RowState(rows[key]?.clocks ?: emptyMap(), tombstones[key])

    /** True if the row shows on this device: it exists and was not deleted after its last write. */
    fun has(entity: String, id: String): Boolean = state("$entity/$id").let { rows.containsKey("$entity/$id") && it.isVisible }

    /** Create or edit: [edits] are the fields the user changed; the rest of each touched group is carried along. */
    fun upsert(entity: String, id: String, edits: Map<String, JsonElement>) {
        val key = "$entity/$id"
        val row = rows.getOrPut(key) { SimRow() }
        val touched = edits.keys.flatMapTo(mutableSetOf()) { MergeGroups.getGroupFields(entity, it) }
        val stamp = hlc.tick()
        val fields = touched.associateWith { field ->
            val value = edits[field] ?: row.values[field] ?: JsonNull
            row.values[field] = value
            row.clocks[MergeGroups.getGroupName(entity, field)] = stamp
            FieldWrite(value, stamp.raw)
        }
        outbox += Change("$name-${changeCounter++}", Operation.UPSERT, entity, id, fields)
    }

    /** Permanent delete: a tombstone is written; the row keeps its values and clocks (see RemoteApply). */
    fun delete(entity: String, id: String) {
        val key = "$entity/$id"
        val stamp = hlc.tick()
        tombstones[key] = stamp
        outbox += Change("$name-${changeCounter++}", Operation.DELETE, entity, id, deleteHlc = stamp.raw)
    }

    /** Apply a change from the other device. Safe to call twice with the same change, in any order. */
    fun apply(change: Change) {
        val key = "${change.entity}/${change.entityId}"
        val newest = (change.fields.values.map { it.hlc } + listOfNotNull(change.deleteHlc)).maxOf { Hlc.parse(it) }
        hlc.receive(newest)
        when (val plan = RemoteApply.plan(change.entity, state(key), change)) {
            ApplyPlan.Ignore -> Unit
            is ApplyPlan.Write -> {
                val target = rows.getOrPut(key) { SimRow() }
                plan.fields.forEach { (field, write) ->
                    target.values[field] = write.value
                    target.clocks[MergeGroups.getGroupName(change.entity, field)] = Hlc.parse(write.hlc)
                }
            }
            is ApplyPlan.Tombstone -> tombstones[key] = plan.tombstone
        }
    }

    fun snapshot() = SimSnapshot(
        rows = rows.mapValues { (_, r) -> r.values.toMap() to r.clocks.toMap() },
        tombstones = tombstones.toMap(),
        visible = (rows.keys + tombstones.keys).filter { state(it).isVisible && rows.containsKey(it) }.toSet(),
    )
}
