# ADR-A15: Schema decisions that must be settled before sync (Gate G1)

Status: Accepted (2026-11-10). The owner delegated decisions 1 to 3 to the assistant. Decision 4 (which desktop
features to build on Android, in what order) is still open; it orders Phase 4 but does not block sync.

## Context
Sync freezes the schema: once two devices exchange rows, an ID or timestamp convention cannot change without a
`sync_schema_version` bump and a migration on every device. Three conventions differ between the two apps today.

- **Default IDs.** The desktop hard-codes `ws_default` and `area_default` (migrations `0008_area_model.sql` and
  `0009_area_model_hardening.sql`, `AreaRepository`, `ProjectRepository`, `IntegrityRepository`, many tests). Android
  derives them with UUIDv5 in one place (`IdGenerator.defaultWorkspaceId()` / `defaultAreaId()` in the `domain` module).
- **Sync scope.** The desktop has OKR goals, custom groups, legacy lists and history tables. Android still has the older
  goals model. The two models do not match yet.
- **Timestamps.** Both apps' application code writes ISO 8601 UTC (`toISOString()` on the desktop in 53 places; ISO with
  milliseconds and `Z` on Android). The desktop's older migrations and `ImportService` also contain
  `datetime('now')`, which produces `YYYY-MM-DD HH:MM:SS` with no zone.

## Decision
1. **Android adopts the desktop's literals `ws_default` and `area_default`.**
   - The literals exist in a live desktop database, in migrations and in tests. Android computes the same two values in
     exactly one function, so changing Android is one function plus one migration.
   - Required work (Phase 4, before any sync code): change the two `IdGenerator` functions; a Room migration that
     rewrites the two default rows and every row that references them; update the shared ID test vectors.
   - That migration needs a fresh JSON export of the owner's data first, a test that runs it on a database shaped like
     the real one, and the owner's review of the migration path (IMPROVEMENT_PLAN rule 8). Nothing is changed in this
     ADR; it only fixes the direction.
2. **Sync scope for v1.1 is the core hierarchy only.** Workspaces, areas, projects, sections, tasks and subtasks, tags
   and their links, reminders and attachments, exactly as `SYNC.md` lists them. OKR goals, custom groups, legacy lists
   and history/analytics stay on the device that made them.
   - The two goals models differ; syncing them before they match is the largest merge risk.
   - Growing scope later is additive (a `sync_schema_version` bump). Shrinking it later is not.
   - Consequence the owner should know: goals and Pomodoro history will not appear on the other device in v1.1.
3. **Timestamps are ISO 8601 UTC with milliseconds and `Z` for all new writes.** Reads tolerate the desktop's legacy
   `YYYY-MM-DD HH:MM:SS` (treated as UTC) and normalise it at the sync boundary. Conflict resolution orders changes by
   hybrid logical clock, not by these strings, so a legacy format cannot decide a merge.

## Alternatives considered
- **Desktop moves to UUIDv5 default IDs.** Rewrites IDs in every desktop user's database, on the side that already holds
  the owner's main data. Rejected as the riskier side.
- **Map the two default ID pairs at the sync boundary.** No migration, but permanent aliasing code that every query,
  merge and test must remember. Rejected: it fails silently when someone forgets.
- **Sync everything in v1.1.** Rejected because the goals models do not match.
- **Epoch-millisecond timestamps.** Rejected: both apps already store ISO text and the backup/import formats use it.

## Consequences
- Phase 4 gains a first task: the default-ID migration, with export, test and owner review.
- Desktop ADR-0011 must state the same three decisions from its side.
- Before the migration is written, re-check that no other table stores the UUIDv5 default values as data.

## Implementation notes (2026-11-11, decision 1)
Built as database version 3 (`MIGRATION_2_3`, task P4.1 in `docs/IMPROVEMENT_PLAN.md`). Not yet on the owner's phone.
- **Re-check result.** Every column of the 33 tables was checked. Besides the five foreign keys (`areas.workspace_id`,
  `projects.workspace_id`, `projects.area_id`, `tasks.workspace_id`, `tasks.area_id`), the default ids can also be stored
  as text in: `sync_queue` (`entity_id`, `payload`), `sync_field_clock`, `sync_tombstone`, `sync_pending`
  (`entity_id`, `waiting_for_entity_id`, `payload`), `sync_conflict_log` (`entity_id`, both values), `version_history`
  (`entity_id`, `snapshot_data`) and `task_history` (`changed_fields`). All are rewritten. They matter: the outbox is
  what a later sync would send, so a stale id there would have created a second default workspace on the desktop. A search of
  the app code found nothing that keeps either id in settings or shared preferences, `goal_links` only point at tasks
  and projects, and `collaboration_members` belongs to a module that is off by default.
- **If the desktop's rows already exist.** After a desktop JSON import the database can hold both Android's UUIDv5 default
  rows and the desktop's `ws_default` / `area_default`. The migration merges them into one and keeps the desktop's row
  (its name and icon), keeps the area flagged as default, and drops the duplicate field clock.
- **Safety.** Old rows are deleted last and only when nothing refers to them, because the foreign keys cascade on delete
  (a workspace takes its tasks with it). Statements are repeatable, so an interrupted migration can run again.
- **A finding that is bigger than this ADR.** The first run on the phone crashed: Room refuses any migration when the
  database has indexes its schema does not declare, and `OS11DatabaseCallback` creates three (partial indexes). The unit
  tests could not show it. Every migration now drops them first and `onOpen` recreates them (`migration()` in
  `Migrations.kt`, rule in `SCHEMA.md`).
- **Consequence for the owner.** After the real phone migrates, an older build cannot open the database (version 3 to 2
  needs a migration that does not exist). The JSON export taken before the update is the way back.
