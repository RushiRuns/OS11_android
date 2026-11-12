# ADR-A18: A permanently deleted row keeps its data until the tombstone is purged

Status: Accepted (2026-11-12). The owner decided it ("Yes, keep the data") after the two-device simulator showed that
the delete rule in SYNC.md section 5 cannot converge. Android side decided; the desktop needs its own ADR (change 16 in
SYNC.md section 12) before sync goes live. The database change it needs is built (Room version 5, see Consequences).

## Context
SYNC.md first said: a permanent delete removes the row and writes a tombstone; a delete is ignored if a local edit is
newer; an incoming edit newer than the tombstone brings the row back. Phase 5 began with a two-device simulator
(`ConvergenceTest`, random creates, edits and deletes, changes delivered late, out of order and twice). Creates and edits
alone converged on 3,000 of 3,000 sequences. With deletes, about 520 of 3,000 did not.

The smallest example: both devices hold task T with a title and notes. Device B deletes T. Before it hears of that,
device A edits the title. A keeps the whole row (its edit is newer than the delete, so the delete is ignored). B, on
receiving the edit, can only rebuild a row from the one field the edit carried, because it dropped the rest when it
deleted. The notes are gone on B and kept on A, and nothing ever brings them back. The test
`the rule as first written does not converge...` keeps this example.

## Decision
1. **A deleted row keeps its field values and its merge-group clocks next to the tombstone** until the tombstone is
   purged. Permanent delete means "tombstone written, row hidden", not "data gone".
2. **Every piece of a row is a register that only moves forward**: each merge group is last-write-wins on its clock
   (equal clocks keep the local value), the tombstone is the newest delete clock seen, and nothing else. So merging is
   commutative, associative and idempotent.
3. **A row shows when it has no tombstone, or some group has a clock newer than the tombstone** (`RowState.isVisible`).
   An edit after a delete therefore shows the whole row again, with the fields the delete did not touch.
4. **`RemoteApply` (in `:domain`) is the rule**: `Write(fields)`, `Tombstone(hlc)` or `Ignore`. A delete never drops
   data; it raises the tombstone. The data layer's writer and the desktop both follow it, and the shared vectors in
   `domain/src/test/resources/vectors/sync/remote_apply_vectors.json` are the conformance test.
5. **Purge** is the only thing that removes the data: tombstone retention is unchanged, 90 days and acknowledged by every
   trusted peer; at purge the row's data, clocks and tombstone go together. A peer unseen for more than 90 days does a
   full resync, as before.
6. Cascades: each child of a deleted row is kept and tombstoned the same way (SYNC.md section 5 already requires a
   tombstone per child).

## Alternatives considered
- **Keep the physical delete and make resurrection rebuild the row from a snapshot the sender attaches.** The sender of
  the edit does not know the row was deleted elsewhere, so it cannot know to attach one; and a snapshot request after the
  fact still cannot restore groups older than the tombstone under the old rule. Rejected.
- **Never resurrect**: a delete always wins. Loses the edit of the other device silently, which the design rules out
  (SYNC.md section 1: nothing silently destroyed). Rejected.
- **Last-writer-wins on the whole row.** Throws away concurrent edits of different fields. Rejected.

## Consequences
- `SYNC.md` sections 5 and 6 and change 16 in section 12 are updated; `Merge.shouldApplyDelete` and
  `Merge.shouldResurrect` stay only as the first-written rule, no longer used by the engine.
- **Android data model, built 2026-11-12 (Room version 5, `MIGRATION_4_5`):** `sync_tombstone` has a nullable
  `snapshot` column holding the row's synced fields as JSON. `TrackedWriter` writes it in the same transaction as the
  delete, for every delete path (tasks, with the reminders and attachments deleted with them, areas, projects, sections,
  tags, milestones, reminders, attachments; links between rows keep `{}`). The fields a write sends and the fields a delete
  keeps come from one function per entity, so they cannot drift apart. `sync_field_clock` rows were never removed on
  delete and stay. Old tombstones keep a NULL snapshot. **`sync_schema_version` is not bumped:** sync has never shipped,
  so no peer speaks an earlier version; this rule is part of version 1.
- **Built 2026-11-12 (S1):** `ApplyRemoteWriter`, the writer that applies a remote edit to a tombstoned row: it rebuilds
  the row from the snapshot and then applies the winning groups, per `RemoteApply`; while a row stays hidden, a write
  that wins is merged into the snapshot instead. Tested on two real databases (`ApplyRemoteWriterTest`, including the
  "edit before hearing of the delete" case on both devices, and `RoomSyncConvergenceTest`, 25 seeds of random creates,
  edits and deletes).
- **Not built yet:** purge, which removes the snapshot with the tombstone (the existing
  `SyncTombstoneDao.deleteOlderThan` already deletes the whole row, snapshot included; the rule "90 days and every peer
  has acknowledged it" is still to do).
- Found while building and **resolved 2026-11-12**: the rows that are links between two others (`task_tags`,
  `task_dependencies`) were written with an empty payload and so had no clock; a remote re-add after a delete could not
  beat their tombstone under `RemoteApply`. They now have one field, `present`, with a clock: every add writes it, every
  delete keeps it, and a delete's outbox payload carries `delete_hlc` (database version 6 added the receive cursor; no
  migration is needed for the field, because `sync_field_clock` already holds any entity and field).
- A permanent delete costs storage for 90 days instead of freeing it at once. An attachment's file bytes are not a synced
  field, so they could still be deleted at once and only the row's metadata kept; to be decided when blob transfer is
  built (S3).
- The desktop must do the same; until its ADR exists the Android side cannot go live.
