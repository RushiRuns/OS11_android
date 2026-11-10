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
