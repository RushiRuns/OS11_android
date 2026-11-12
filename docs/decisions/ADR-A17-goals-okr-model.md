# ADR-A17: Goals use the desktop's OKR model

Status: Accepted (2026-11-11). The owner asked for the goals feature ("implement goals feature"); the data-model details
below were decided by the assistant and need the owner's review before they reach the real phone (IMPROVEMENT_PLAN
rule 8). Implemented as database version 4 and plan task P4.2.

## Context
The desktop replaced its single-number goals with objectives and key results (its migration `0018_okr_model.sql`,
which dropped the old goal data as test data). Android still had the old model: one number with a target, a streak
counter, and task and project links in a many-to-many table. The two apps could not exchange or later sync goals.

## Decision
1. **Port the desktop's model, with the same table and column names**: `objectives`, `key_results` (kind `metric`,
   `work` or `habit`), `kr_check_ins`, `kr_habit_logs`, and a `key_result_id` column on `tasks` and `projects`.
   Same names mean a later import or sync maps one to one.
2. **All the arithmetic lives in `:domain`** (`logic/okr`: `OkrProgress`, `OkrStatus`, `OkrDates`, `OkrCalculator`,
   `OkrValidation`), ported function for function from the desktop's `okr.ts`. Nothing about progress, health, pace or
   "check-in due" is stored. The test cases are a shared file, `okr_vectors.json`, built from the desktop's own
   `okr-domain.test.ts` plus boundary cases (pace grace edge, month-end clamping, a financial year starting in April),
   so the desktop can run the same file.
3. **Existing goals are converted, not dropped.** Migration 3 -> 4 turns each old goal into an objective (id kept)
   with one metric key result "Progress", and gives goals that had linked tasks or projects a work key result
   "Linked work" that the linked items are attached to. A task can belong to only one key result: one that was linked
   to several goals goes to the oldest. A link to a *subtask* is moved up to its top-level task (goal screens ignore
   subtasks, so a link to one would be stored but invisible); the backup importer does the same. The old streak
   counter is not carried over. Backup files made before version
   4 are converted the same way on import (`LegacyGoals`). The old tables and their sync-queue rows are then dropped.
4. **Device-local in v1.1** (ADR-A15 decision 2). Goal writes go straight to the database and do not enqueue sync
   changes. Because tasks and projects *do* sync, **`tasks.key_result_id` and `projects.key_result_id` must be excluded
   from the synced fields** (SYNC.md section 12 item 6), otherwise a synced task would point at a key result that does
   not exist on the other device and violate its foreign key. Desktop ADR-0011 must say the same.
5. **Backup** carries the goals using the desktop's top-level names (`objectives`, `keyResults`, `krCheckIns`,
   `krHabitLogs`) and a `key_result_id` on tasks and projects. Import writes goals before projects and tasks, because
   those point at key results; a link to a key result missing from the file is dropped instead of failing the import.
6. **Where the phone deliberately differs from the desktop** is listed in ANDROID_VS_DESKTOP.md (Undo instead of
   confirmation dialogs, key results in saved order, no meaningless `0` in work and habit check-ins, supporting work
   shown for every kind). Added later the same day: auto-ticking a habit when its linked task is completed
   (`HabitAutoTick`; the desktop's rule, plus: only while the goal is active) and a "Goal" row in the task detail
   sheet. The first check-in of a goal is counted from the later of its period start and the day it
   was created (`OkrObjective.startedOn`), so a goal made today in a quarter that began weeks ago is not overdue the
   moment it exists; the shared test vectors keep the desktop rule because the field defaults to unset. Not built yet:
   the key result choice on the project form and the small charts.

## Alternatives considered
- **Keep the old model.** Zero migration risk, but goals could never match the desktop or sync, and the work would
  have to be redone before sync.
- **Drop the old goals, as the desktop did.** Simplest, but the desktop's owner declared its goals test data; this
  owner's phone may hold real ones, and the plan's rule is that nothing the owner entered is thrown away silently.
- **Sync goals now.** Rejected by ADR-A15: the two models only match after this change, and syncing them is the
  largest merge risk. Growing scope later is additive.

## Consequences
- Database version 4; schema 35 tables. Once the real phone migrates, an older build cannot open it (export first).
- The migration reuses `migration()` (drops the partial indexes first, ADR-A15 notes) and adds an add-column-if-missing
  step so an interrupted migration can run again.
- Hand-written SQL in `GoalsMigration.kt` must match what Room generates; `GoalsMigrationTest` compares the migrated
  database with `4.json` column by column, foreign key by foreign key, index by index.
- A goal screen can show more than the desktop's (work shown for number and habit key results) because the desktop's
  rollup bug was not copied.
