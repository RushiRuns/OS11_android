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
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.RemoteApply
import com.os11.domain.logic.sync.RowState
import com.os11.domain.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
@Suppress("TooManyFunctions")
internal class ApplyRemoteWriter(
    private val db: OS11Database,
    private val hlcClock: HlcClock,
    private val clock: Clock,
    /** Removes the files of attachments the other device deleted; null where files are not kept (most tests). */
    files: AttachmentFiles? = null,
) {
    private val entities = RemoteEntities(db, files)

    /** For the writes a merge of two tags makes (tracked, so the other device learns them), inside this transaction. */
    private val local by lazy { TrackedWriter(db, hlcClock, clock) }
    private val json = Json { ignoreUnknownKeys = true }

    private class Local(val state: RowState, val tombstone: SyncTombstoneEntity?)

    suspend fun apply(change: Change) {
        hlcClock.bindToIdentity(db)
        applyOne(change, depth = 0)
    }

    /** The fields at hand are only some of a row never seen here: one it cannot exist without is missing. */
    private fun isPartOfAnUnknownRow(adapter: RemoteEntity, full: Map<String, JsonElement>, known: Boolean): Boolean =
        !known && adapter.requiredFields.any { full[it] == null || full[it] is JsonNull }

    /** A change that must not be applied at all: not accepted by its entity, or a delete of a setting. */
    private fun mustIgnore(adapter: RemoteEntity, change: Change): Boolean {
        val notAccepted = !adapter.accepts(change.entityId, change.fields.mapValues { it.value.value })
        return notAccepted || (change.entity == "settings" && change.operation == Operation.DELETE)
    }

    @Suppress("ReturnCount")
    private suspend fun applyOne(original: Change, depth: Int) {
        val adapter = entities.get(original.entity) ?: return // an entity this build does not know
        // A row that must never come from a peer (a setting that is not on the allowlist), and a delete of a setting.
        if (mustIgnore(adapter, original)) return
        val change = redirect(original) ?: return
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

    @Suppress("CyclomaticComplexMethod", "ReturnCount")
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
            // Only some of the fields of a row this device has never seen (the creation did not come): it waits for
            // the rest instead of becoming an empty row. When the creation arrives, this change is applied after it.
            if (isPartOfAnUnknownRow(adapter, full, known = stored != null || snapshot != null)) {
                park(change, Dependency(entity, id))
                return
            }
            var afterSave: (suspend () -> Unit)? = null
            if (entity == "tags") {
                when (val merge = resolveTagCollision(id, full, change, plan)) {
                    TagMerge.MergedAway -> return
                    is TagMerge.Winner -> afterSave = merge.after
                    TagMerge.None -> Unit
                }
            }
            val missing = adapter.missingParent(id, full, entities.exists)
            if (missing != null) {
                park(change, missing)
                return
            }
            adapter.save(id, if (stored == null) full else won, clock.nowIso())
            if (tombstone?.snapshot != null) db.syncTombstoneDao().upsert(tombstone.copy(snapshot = null))
            afterSave?.invoke()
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

    // --- tags: the same name on both devices (SYNC.md section 7) ---------------------------------------------------

    private sealed interface TagMerge {
        data object None : TagMerge

        /** The incoming tag lost to the one here: it is not created. */
        data object MergedAway : TagMerge

        /** The incoming tag wins: the local one was removed, and [after] moves its links and sub-tags over. */
        class Winner(val after: suspend () -> Unit) : TagMerge
    }

    /**
     * `tags.name` is unique. Two devices that each made the tag "work" have two rows with different ids: the lower id
     * wins, the links and sub-tags of the loser move to the winner (tracked writes, so the other device learns them),
     * and the loser is deleted. Both devices apply the same rule on their own and land on the same winner. Without this
     * the insert fails on the unique index and the whole batch is lost.
     */
    @Suppress("ReturnCount")
    private suspend fun resolveTagCollision(
        id: String,
        full: Map<String, JsonElement>,
        change: Change,
        plan: ApplyPlan.Write,
    ): TagMerge {
        val name = (full["name"] as? JsonPrimitive)?.contentOrNull ?: return TagMerge.None
        val other = db.tagDao().getByName(name)
        if (other == null || other.id == id) return TagMerge.None
        if (id < other.id) {
            val links = db.taskTagDao().getTaskIdsForTag(other.id)
            val kids = db.tagDao().getChildTags(other.id)
            local.deleteTagInTransaction(other.id)
            rememberMerge(other.id, winner = id)
            return TagMerge.Winner {
                links.forEach { local.writeTaskTagInTransaction(it, id) }
                kids.forEach { local.writeTagInTransaction(it.copy(parentTagId = id)) }
            }
        }
        // The local tag wins: the incoming one is not created, only remembered as merged into it.
        val newest = (
            plan.fields.values.map { Hlc.parse(it.hlc) } +
                listOfNotNull(change.deleteHlc?.let { Hlc.parse(it) })
            ).max()
        db.syncFieldClockDao().upsertAll(plan.fields.map { (f, w) -> SyncFieldClockEntity("tags", id, f, w.hlc) })
        db.syncTombstoneDao().upsert(
            SyncTombstoneEntity(
                "tags",
                id,
                newest.raw,
                clock.nowIso(),
                JsonObject(
                    full + (MERGED_INTO to JsonPrimitive(other.id)),
                ).toString(),
            ),
        )
        return TagMerge.MergedAway
    }

    /** The tombstone of a tag that was merged away says which tag took its place (in its kept data). */
    private suspend fun rememberMerge(loser: String, winner: String) {
        val tombstone = db.syncTombstoneDao().getTombstone("tags", loser) ?: return
        val kept = tombstone.snapshot?.let(::parseFields) ?: emptyMap()
        db.syncTombstoneDao().upsert(
            tombstone.copy(snapshot = JsonObject(kept + (MERGED_INTO to JsonPrimitive(winner))).toString()),
        )
    }

    private suspend fun winnerOf(tagId: String): String? =
        db.syncTombstoneDao().getTombstone("tags", tagId)?.snapshot?.let(::parseFields)?.get(MERGED_INTO)
            ?.let { (it as? JsonPrimitive)?.contentOrNull }

    /** A change that mentions a tag that was merged away is pointed at the tag that won. */
    @Suppress("ReturnCount")
    private suspend fun redirect(change: Change): Change? {
        if (change.entity == "task_tags") {
            val parts = change.entityId.split('|')
            val winner = parts.getOrNull(1)?.let { winnerOf(it) } ?: return change
            // A new link to the merged tag becomes a link to the winner; removing a link to a tag that is gone is moot.
            return if (change.operation == Operation.UPSERT) change.copy(entityId = "${parts[0]}|$winner") else null
        }
        if (change.entity == "tags" && change.operation == Operation.UPSERT) {
            val parent = change.fields["parent_tag_id"]
            val parentId = (parent?.value as? JsonPrimitive)?.contentOrNull
            val winner = parentId?.let { winnerOf(it) }
            if (parent != null && winner != null) {
                return change.copy(
                    fields =
                    change.fields + ("parent_tag_id" to parent.copy(value = JsonPrimitive(winner))),
                )
            }
        }
        return change
    }

    private fun parseFields(text: String): Map<String, JsonElement> = json.parseToJsonElement(text).jsonObject

    private companion object {
        const val MAX_RETRY_DEPTH = 20
        const val MERGED_INTO = "__merged_into"
    }
}
