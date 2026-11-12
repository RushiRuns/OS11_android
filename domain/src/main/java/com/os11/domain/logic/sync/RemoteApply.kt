package com.os11.domain.logic.sync

/**
 * What one device holds about one row, as far as merging is concerned: the clock of every merge group (a one-field
 * group is named after its field) and the tombstone, if the row was permanently deleted. A deleted row keeps its
 * group clocks (and values): see [RemoteApply].
 */
data class RowState(
    val groupClocks: Map<String, Hlc> = emptyMap(),
    val tombstone: Hlc? = null,
) {
    /** A row shows unless it was deleted and nothing was written to it after the delete. */
    val isVisible: Boolean
        get() = tombstone == null || groupClocks.values.any { it > tombstone }
}

/** What to do with one incoming [Change] (SYNC.md section 6). The data layer carries the plan out. */
sealed interface ApplyPlan {
    /** Nothing changes: the change is older than what the device has, or it was already applied. */
    data object Ignore : ApplyPlan

    /** Write these fields and their clocks. Only the groups that won are in [fields]. */
    data class Write(val fields: Map<String, FieldWrite>) : ApplyPlan

    /** Raise the row's tombstone to [tombstone]. The row's values and clocks stay where they are. */
    data class Tombstone(val tombstone: Hlc) : ApplyPlan
}

/**
 * Pure decision for an incoming change: local state + change -> plan. No database, no clock, no I/O, so the same rules
 * run in the Room-backed writer, in the two-device simulator and against the shared vectors.
 *
 * Every piece of a row is a register that only moves forward, so any two devices that have seen the same changes end up
 * identical, whatever the order and however many times a change arrives:
 *
 * - each merge group is last-write-wins on its clock (equal clocks keep local);
 * - the tombstone is the newest delete clock seen;
 * - the row shows ([RowState.isVisible]) when it has no tombstone or some group is newer than the tombstone.
 *
 * **A deleted row keeps its values and clocks** (until the tombstone is purged, 90 days and acknowledged by every
 * peer). The rule as first written in SYNC.md section 5, a physical delete that a newer edit can undo, cannot
 * converge: device B deletes a task, device A edits its title before it hears of that, A keeps the whole row (the
 * delete is older than its edit) while B, on receiving the edit, can only rebuild a row from the one field the edit
 * carried, so the notes are lost on B and kept on A. `ConvergenceTest` finds this on about one seed in six.
 */
object RemoteApply {
    fun plan(entity: String, local: RowState, change: Change): ApplyPlan = when (change.operation) {
        Operation.UPSERT -> planUpsert(entity, local, change)
        Operation.DELETE -> planDelete(local, change)
    }

    private fun planUpsert(entity: String, local: RowState, change: Change): ApplyPlan {
        val won = mutableMapOf<String, FieldWrite>()
        val byGroup = change.fields.entries.groupBy { MergeGroups.getGroupName(entity, it.key) }
        for ((group, entries) in byGroup) {
            // Fields of one group are written under one clock; take the newest defensively.
            val incoming = entries.maxOf { Hlc.parse(it.value.hlc) }
            val localClock = local.groupClocks[group]
            if (localClock == null || incoming > localClock) entries.forEach { won[it.key] = it.value }
        }
        return if (won.isEmpty()) ApplyPlan.Ignore else ApplyPlan.Write(won)
    }

    private fun planDelete(local: RowState, change: Change): ApplyPlan {
        val deleteHlc = Hlc.parse(requireNotNull(change.deleteHlc) { "A delete change needs deleteHlc" })
        val tombstone = local.tombstone
        return if (tombstone != null && tombstone >= deleteHlc) ApplyPlan.Ignore else ApplyPlan.Tombstone(deleteHlc)
    }
}
