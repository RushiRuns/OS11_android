package com.os11.app.data.sync

import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.SyncFieldClockEntity
import com.os11.app.data.db.entities.SyncLocalStateEntity
import com.os11.app.data.db.entities.SyncPendingEntity
import com.os11.app.data.db.entities.SyncTombstoneEntity
import com.os11.domain.logic.sync.ApplyPlan
import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.logic.sync.HlcClock
import com.os11.domain.logic.sync.MergeGroups
import com.os11.domain.logic.sync.RemoteApply
import com.os11.domain.logic.sync.RowState
import com.os11.domain.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * The only remote writer of synced tables (SYNC.md section 3): carries out what [RemoteApply] decides for a change
 * from a peer. It must run inside the caller's write transaction (the peer store's), so a crash leaves a change and
 * its cursor either both applied or both not.
 *
 * - A write that wins is laid over the stored row, or creates it. If the row was deleted (ADR-A18) the data it kept in
 *   the tombstone's snapshot comes back first; while the row stays hidden, the snapshot absorbs the write instead.
 * - A delete raises the tombstone; when nothing newer is in the row, the row's fields go into the snapshot and the row
 *   (with the reminders and attachments of a task) is removed.
 * - A change that points at a row this device does not have yet is parked in `sync_pending` and retried when that
 *   row arrives (SYNC.md section 7, "missing parent").
 * - Nothing is put in the outbox: with two devices there is nobody to relay to.
 */
internal class ApplyRemoteWriter(
    private val db: OS11Database,
    private val hlcClock: HlcClock,
    private val clock: Clock,
) {
    private val entities = RemoteEntities(db)
    private val json = Json { ignoreUnknownKeys = true }

    private class Local(val state: RowState, val tombstone: SyncTombstoneEntity?)

    suspend fun apply(change: Change) {
        hlcClock.bindToIdentity(db)
        applyOne(change, depth = 0)
    }

    private suspend fun applyOne(change: Change, depth: Int) {
        val adapter = entities.get(change.entity) ?: return // an entity this build does not know
        foldClock(change)
        val local = loadLocal(change.entity, change.entityId)
        when (val plan = RemoteApply.plan(change.entity, local.state, change)) {
            ApplyPlan.Ignore -> Unit
            is ApplyPlan.Write -> write(adapter, change, local, plan, depth)
            is ApplyPlan.Tombstone -> tombstone(adapter, change, local, plan)
        }
    }

    /** The peer's clock moves ours forward (SYNC.md section 4); persisted with the change. */
    private suspend fun foldClock(change: Change) {
        val newest = (
            change.fields.values.map {
                it.hlc
            } + listOfNotNull(change.deleteHlc)
            ).maxOfOrNull { Hlc.parse(it) }
        if (newest != null) {
            hlcClock.receive(newest)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = hlcClock.current().raw))
        }
    }

    private suspend fun loadLocal(entity: String, id: String): Local {
        val clocks = db.syncFieldClockDao().getClocksForEntity(entity, id)
        val groups = clocks.groupBy { MergeGroups.getGroupName(entity, it.field) }
            .mapValues { (_, rows) -> rows.maxOf { Hlc.parse(it.hlc) } }
        val tombstone = db.syncTombstoneDao().getTombstone(entity, id)
        return Local(RowState(groups, tombstone?.let { Hlc.parse(it.hlc) }), tombstone)
    }

    private suspend fun write(adapter: RemoteEntity, change: Change, local: Local, plan: ApplyPlan.Write, depth: Int) {
        val entity = change.entity
        val id = change.entityId
        val won = plan.fields.mapValues { it.value.value }
        val clocks = local.state.groupClocks.toMutableMap()
        plan.fields.forEach { (field, write) ->
            val group = MergeGroups.getGroupName(entity, field)
            clocks[group] = maxOf(clocks[group] ?: Hlc.SEED, Hlc.parse(write.hlc))
        }
        val tombstone = local.tombstone
        val stored = adapter.load(id)
        val snapshot = tombstone?.snapshot?.let(::parseFields)

        if (RowState(clocks, local.state.tombstone).isVisible) {
            val full = (stored ?: snapshot ?: emptyMap()) + won
            val missing = adapter.missingParent(id, full, entities.exists)
            if (missing != null) {
                park(change, missing)
                return
            }
            adapter.save(id, if (stored == null) full else won, clock.nowIso())
            if (tombstone?.snapshot != null) db.syncTombstoneDao().upsert(tombstone.copy(snapshot = null))
        } else if (tombstone != null) {
            // Still deleted: the row's data stays in the snapshot, with this write on top.
            val merged = (snapshot ?: stored ?: emptyMap()) + won
            db.syncTombstoneDao().upsert(tombstone.copy(snapshot = JsonObject(merged).toString()))
        }
        db.syncFieldClockDao().upsertAll(plan.fields.map { (f, w) -> SyncFieldClockEntity(entity, id, f, w.hlc) })
        if (RowState(clocks, local.state.tombstone).isVisible) retryPending(entity, id, depth)
    }

    private suspend fun tombstone(adapter: RemoteEntity, change: Change, local: Local, plan: ApplyPlan.Tombstone) {
        val entity = change.entity
        val id = change.entityId
        val hidden = !RowState(local.state.groupClocks, plan.tombstone).isVisible
        val stored = adapter.load(id)
        var snapshot = local.tombstone?.snapshot
        if (hidden && stored != null) {
            snapshotAndRemoveChildren(adapter, id, plan.tombstone)
            snapshot = JsonObject(stored).toString()
            adapter.remove(id)
        }
        db.syncTombstoneDao().upsert(SyncTombstoneEntity(entity, id, plan.tombstone.raw, clock.nowIso(), snapshot))
    }

    /** The reminders and attachments of a deleted task go with it, each keeping its data (the delete's own clock). */
    private suspend fun snapshotAndRemoveChildren(adapter: RemoteEntity, id: String, hlc: Hlc) {
        for (child in adapter.children(id)) {
            val existing = db.syncTombstoneDao().getTombstone(child.entity, child.id)
            val raw = if (existing != null && Hlc.parse(existing.hlc) > hlc) existing.hlc else hlc.raw
            db.syncTombstoneDao().upsert(
                SyncTombstoneEntity(child.entity, child.id, raw, clock.nowIso(), JsonObject(child.fields).toString()),
            )
            entities.get(child.entity)?.remove(child.id)
        }
    }

    private suspend fun park(change: Change, waitingFor: Dependency) {
        db.syncPendingDao().upsert(
            SyncPendingEntity(
                id = change.id,
                entity = change.entity,
                entityId = change.entityId,
                payload = json.encodeToString(Change.serializer(), change),
                waitingForEntity = waitingFor.entity,
                waitingForEntityId = waitingFor.id,
                receivedAt = clock.nowIso(),
            ),
        )
    }

    /** A row arrived: apply the changes that were waiting for it (and, through them, the ones waiting for those). */
    private suspend fun retryPending(entity: String, id: String, depth: Int) {
        if (depth >= MAX_RETRY_DEPTH) return
        for (pending in db.syncPendingDao().getPendingFor(entity, id)) {
            db.syncPendingDao().delete(pending.id)
            applyOne(json.decodeFromString(Change.serializer(), pending.payload), depth + 1)
        }
    }

    private fun parseFields(text: String): Map<String, JsonElement> = json.parseToJsonElement(text).jsonObject

    private companion object {
        const val MAX_RETRY_DEPTH = 20
    }
}
