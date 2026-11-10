# OS11 Android - Improvement Plan

> Purpose: make the Android app fast, complete and trustworthy **before** sync is built.
> This file is the working checklist. Follow it in order. Tick a box only when the task's **Done when** line is
> true and has been checked, not when the code is merely written. Update "Last updated" and the checkboxes at the
> end of every task.

Last updated: 2026-11-10 (Phase 1 done; Phase 2 starting at P2.0)

---

## 0. Where things stand

### Already done (on `main`, pushed to origin at `7155950`)

- [x] Fixed data loss: parent-table upserts used `INSERT OR REPLACE`, which cascade-deleted children on every edit
      (`e92d4fb`, 16 tests in `UpsertPreservesChildrenTest`).
- [x] Seeded `perf` build type (`com.os11.app.perf`, "OS11 Perf", about 2,000 tasks) for realistic measurement (`8db6617`).
- [x] Task sheet saves title and notes after a 400 ms pause, flushes on close (`0a0caed`, `DebouncedDraftTest`).
- [x] Removed 49 `FLOWDBG` log lines, replaced the 700 ms tab fade, added loading states, lifecycle-aware state
      collection (`5e3b184`, `84c0c24`, `6d08651`, `7155950`).

### On the phone

The real app (`com.os11.app`) was updated in place on 2026-11-10 (16:06) with a release build of `main` at `7155950`,
so it has all the fixes above. The user's data was checked before and after (My Day: "class", due 2026-10-13;
Inbox: 2 tasks, "ajdjsn" and "bbb b"). **No JSON export of that data exists**: the user chose to install without one
(the in-app export could not be located on the phone). The only older copy is the stale tar from the morning in
`C:\Users\H P\OS11-phone-backup-2026-11-10\`. Re-export from the app before any risky step.

### Measured baselines (perf copy, 2,009 tasks, A142 / Android 16 / 120 Hz, release-equivalent)

Do not let any phase make these worse. Re-measure with the protocol in section 3.

| Metric | Value | Notes |
|---|---|---|
| Cold start to My Day (median) | about 500 ms | 10 runs, range 451-1607 ms. Was about 660 ms before the quick wins |
| Warm scroll, My Day | 90th percentile 11-13 ms | 3 runs |
| Warm scroll, Inbox | 90th percentile 12 ms | 2 runs |
| First scroll right after launch | 90th percentile 24-29 ms | 3 runs. Rougher than warm (JIT warm-up) |
| Frames drawn after one tab switch | about 190-200 in 3 s | Cause unknown. Each frame is cheap |
| Idle drawing | 0 frames in 10 s | All four tabs |
| Typing in task title | 1 database write per pause | Was 1 per keystroke |
| Unit tests | 215 run (214 plus `TaskViewModelInboxLoadingTest`), 1 known failure; `:domain:test` also green | `MigrationTest.migration_1_2_executes_ddl_for_version_history`, fails on the original code too |
| `spotlessCheck` | "Violations also present in 10 other files" (11 total) | Pre-existing. New code must not add any |

---

## 1. Working rules (follow every time)

1. **Never commit, merge, push, or install over the real app unless the user says so in that turn.** Offer it at the
   end of a task and wait. A user instruction such as "commit, then do X" covers exactly what it names.
2. **One branch per phase or task group**, cut from `main`, named `type/short-name` (for example
   `feat/shared-task-host`). Merge only by fast-forward, only when asked. `main` is never committed to directly.
3. **Bugs are test-first.** Write a test that fails for the right reason, see it fail, then fix. Where a unit test
   cannot show the problem, take a before/after measurement on the perf copy instead and record the numbers.
4. **Before any commit** run `:app:testDebugUnitTest :app:spotlessCheck --continue`. Expected: only the known
   `MigrationTest` failure and "10 other files". Anything else is a regression: fix it first. Format new files with
   the Spotless single-file hook (see section 4).
5. **Commit style:** `type(scope): subject`, a body that says why, and the trailer
   `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Separate concerns go in separate commits, so any one
   can be reverted alone.
6. **The user's real data is untouchable.** Never run `adb uninstall com.os11.app`. Never edit tasks in the real app.
   Anything that writes data is tested on the perf copy.
7. **Report honestly.** Give numbers with run counts. Say "not measured" or "tested in code only" when that is the
   truth. If an earlier conclusion turns out wrong, retract it in the next report.
8. **Governance documents are rules, not suggestions.** Read `ARCHITECTURE.md` (24 rejection rules) and
   `SYSTEM.md` (NEVER DO list) before Phase 2 code. A new dependency needs a `DEPENDENCIES.md` entry. Changes to
   `SCHEMA.md` or a Room migration need the user's review of the migration path. Feature changes update
   `ANDROID_VS_DESKTOP.md`. Reusable code goes in `UTILITIES.md`. Consult `DONE.md` before closing a feature.
9. **SYSTEM.md conventions apply to all new code** (read in full on 2026-11-10): Route/Screen split for features,
   `@Preview` (dark theme) for every new component and screen, tokens only (no literal dp, sp, color or duration;
   motion via `OS11AnimationSpecs` and `LocalReduceMotion`), `collectAsStateWithLifecycle()`, 48dp targets plus
   semantics, no gesture as the only path, reversible actions get Undo and no confirmation, no `System.currentTimeMillis()`
   or `LocalDate.now()` outside `Clock`, no business rules in ViewModels or composables, scheduling fields only via
   `TaskSchedulingService`. Run `:domain:test` too (it holds the Konsist architecture tests); `:app:testDebugUnitTest`
   alone is not the whole check. At the end of a feature also update `CHANGELOG_INTERNAL.md` and `UTILITIES.md` and
   walk `DONE.md`.
10. **At the end of each task:** tick its boxes here, update "Last updated", and update the memory note
   (`os11-sync-and-android-quality-plan`) if something durable changed.

### The loop for every task

A. Read the code involved in full. B. Take a baseline (test or measurement). C. Write the failing test.
D. Implement. E. Run targeted tests, then the full check (rule 4). F. Build the perf copy, install, verify on the
phone with screenshots. G. Update docs and this checklist. H. Ask the user whether to commit, merge, push.

---

## 2. Phases

Order matters. Each phase has an exit gate. Do not start the next phase until the gate is met, unless the user
says to.

### Phase 1 - Put the fixes on the real app

Goal: the user's actual OS11 gets the data-loss fix, the typing fix and the quick wins, with their data intact.

- [x] **P1.1 Pre-flight.** *(Result: pre-flight clean; the user could not produce an export and chose to install without one.)* Phone connected, unlocked, `adb get-state` says `device`, keyguard not showing.
      Confirm the installed `com.os11.app` version and flags. **`run-as` no longer works on the real app** (it is a
      release build, so it is not debuggable): the earlier tar backup at
      `C:\Users\H P\OS11-phone-backup-2026-11-10\` is from the morning and is stale. Ask the user to run the in-app
      JSON export (Settings -> Data) and confirm it saved, before continuing.
      *Done when:* the user confirms a fresh export exists, or explicitly accepts installing without one.
- [x] **P1.2 Build.** *(Result: succeeded in 3 min 23 s.)* `:app:assembleRelease` from `main` at the latest commit (about 8 minutes).
      *Done when:* `app/build/outputs/apk/release/app-release.apk` exists and the build succeeded.
- [x] **P1.3 Install in place.** *(Result: `Success`, both packages present, no uninstall.)* `adb install -r <apk>`. Never uninstall. The signing key is unchanged, so data is kept.
      *Done when:* install prints `Success` and `pm list packages os11` shows both apps.
- [x] **P1.4 Verify.** *(Result: data identical before and after by screenshot; cold start median about 300 ms, 7 runs,
      286-380 ms; no crashes. Still to do by the user: try the typing fix on a throwaway task.)* Launch, screenshot My Day, confirm the user's tasks are still there. Do not edit them. Ask the
      user to try the typing fix on a throwaway task. Re-time cold start (7 runs).
      *Done when:* data is visible and intact and no crash appears in logcat.
- [x] **P1.5 Decide the perf copy.** *(Result: the user chose to keep it installed for Phase 2 testing.)* Keep `com.os11.app.perf` installed (needed for measuring) or remove it with
      `adb uninstall com.os11.app.perf` (this does not touch the real app).

**Gate 1:** real app updated, data verified, user told what changed.

### Phase 2 - Make the dead buttons work

Goal: every task screen behaves like Inbox does today. Today the full detail sheet and actions work only in
`InboxScreen.kt`; ten other screens pass `notes = null, subtasks = emptyList()` and silent no-op buttons.

Evidence to start from (verify each before coding, line numbers drift):
`ReminderService.createReminder` has no callers; `onRecurrenceRuleChange` is never passed; `TaskService.moveTask` has
no UI caller and Inbox bulk "Move" is `{ }`; swipe-left "When" is wired only in Inbox; `onStartPomodoro` /
`onStartFocusMode` are never passed; `BucketTasksScreen` hard-codes `"Someone"` for waiting-on.

- [x] **P2.0 Read and design.** Read `ARCHITECTURE.md`, `SYSTEM.md`, `DONE.md`, and `InboxScreen.kt`'s wiring in
      full. Write a short ADR (`docs/decisions/ADR-A14-shared-task-interaction-host.md`) for the approach in P2.1.
      *Done when:* the ADR is written and the user has seen the approach.
      *(Result: ADR-A14 Accepted on 2026-11-10. Decisions: approach and screen order as written; the "Move to" picker is
      a bottom sheet with Inbox, then Areas with Projects, plus search; keep conventional commit messages and
      `type/short-name` branches, not SYSTEM.md's `Phase N:` format.)*
- [x] **P2.0a Fix two slips from earlier work (found while reading SYSTEM.md).** The tab fade used a hard-coded 120 ms:
      now `OS11AnimationSpecs.fastTween(LocalReduceMotion.current)`. `PerfDataSeeder` read
      `System.currentTimeMillis()`: now `clock.wallMs()`.
      *Done when:* full check passes and a commit exists (`fix(ui): use motion tokens for the tab fade`).
      *(Result: full check passed: `:domain:test` green, 214 tests with only the known `MigrationTest` failure, lint
      unchanged and neither edited file listed. Also added `TaskViewModelInboxLoadingTest` because the quick wins had no
      test (DONE.md section 7); it passes. **Commit still waiting for the user.**)*
- [x] **P2.0b Catch up the governance docs for work already shipped.** SYSTEM.md section 9 requires
      `CHANGELOG_INTERNAL.md` and `UTILITIES.md` updates and a `DONE.md` walk per feature; the data-loss fix, the perf
      build, `DebouncedDraft` (reusable: belongs in `UTILITIES.md`), the quick wins and the real-app update have none.
      Also walk `DONE.md` honestly for each and record any unticked line.
      *Done when:* entries exist and the user has seen which `DONE.md` lines could not be ticked.
      *(Result: `CHANGELOG_INTERNAL.md` has seven new entries with the measured numbers; `UTILITIES.md` lists
      `DebouncedDraft` and `PerfDataSeeder` and explains why `PerfDataSeeder` is not a duplicate of `SeedGenerator`.
      `DONE.md` lines that could NOT be ticked for work already shipped: (a) commit format `Phase N: ...` (owner chose
      conventional commits); (b) the quick wins had no test until `TaskViewModelInboxLoadingTest` was added; (c) the
      typing fix has no Compose UI test of the sheet's draft and flush wiring, only the `DebouncedDraft` unit tests and a
      phone check; (d) `DebouncedDraft` keeps its draft in `remember`, so an edit still inside its 400 ms window is
      lost if the process is killed, and process death was not tested; (e) no `@Preview` exists for the sheet.)*
- [ ] **P2.1 Shared task interaction host.** Extract Inbox's detail sheet, actions sheet and pickers into one
      composable keyed by task id. Migrate screens one at a time in this order: My Day, Planned, Project, Area,
      Important, All Tasks, Completed, Bucket, Tag detail, Search. Delete the duplicated per-screen code as each
      moves. One commit per screen group.
      *Done when:* on the perf copy, opening a task from each screen shows notes, subtasks, tags and attachments
      exactly as Inbox does, and no screen passes `notes = null`.
- [ ] **P2.2 Reminders.** Wire add/delete reminder in the sheet to `ReminderService`. Check the notification and
      exact-alarm permission flow.
      *Done when:* a reminder set 2 minutes ahead fires a notification on the phone, and survives an app restart.
- [ ] **P2.3 Recurrence.** Wire `onRecurrenceRuleChange` with a real picker (daily, weekly, monthly, custom) using the
      existing recurrence logic and `recurrence_vectors.json`.
      *Done when:* completing a recurring task creates exactly one next occurrence with the deterministic ID.
- [ ] **P2.4 Move to.** A "Move to" picker (Inbox, Area, Project) in the actions sheet and the Inbox bulk bar, using
      `TaskService.moveTask`. Match the desktop's rule that moving a parent cascades its subtasks.
      *Done when:* tasks move and show up in the right list on the phone; unit tests cover subtask cascade.
- [ ] **P2.5 Scheduling actions everywhere.** Swipe-left "When" on every list; Add/Remove My Day, Waiting For,
      bucket moves in the actions sheet; replace the hard-coded `"Someone"` with the real waiting-on field.
      *Done when:* each action works from at least My Day, Planned and a project, verified on the phone.
- [ ] **P2.6 Start Pomodoro / Focus from a task.**
      *Done when:* the buttons appear in the sheet and start a session linked to that task.
- [ ] **P2.7 Placeholders.** Real mic icon in Quick Add; hide "Component Gallery (Debug)" outside debug builds; board
      "add" asks for a name instead of creating "New task"; remove the quiet-hours claim in Settings (or build it);
      fix the Browse "All Tasks" count; fix the "Per SCHEMA.md" text in Settings -> Data.
      *Done when:* none of these remain; screenshot each.
- [ ] **P2.8 Area and Project management.** Rename, color, icon, move project to another area, delete with
      confirmation and undo. (Pinning needs a schema change: defer to Phase 4.)
      *Done when:* all work on the phone, and delete is covered by a test that checks children are handled safely.
- [ ] **P2.9 Notification center.** Log fired reminders into notification history so the center is not Pomodoro-only.
- [ ] **P2.10 Close the phase.** Update `ANDROID_VS_DESKTOP.md`. Run a full pass on the perf copy: every screen, every
      action. Re-measure against section 0 baselines.

**Gate 2:** no no-op buttons remain; baselines not worse; parity doc updated; user has used the app and agrees.

### Phase 3 - Start-up and scroll (measure first)

Goal: remove the rough first scroll and the unexplained post-switch drawing. Every optimisation needs a measurement
that justifies it; skip any that does not show a gain.

- [ ] **P3.1 Real baseline profile.** Add a baseline-profile / Macrobenchmark module (new dependencies: add to
      `DEPENDENCIES.md` first, get the user's OK). Replace the hand-written class-only `baseline-prof.txt`. Delete the
      fake `MacrobenchmarkBaselines.kt` (hard-coded "passed" constants).
      *Done when:* the profile is generated on the phone, and first-scroll 90th percentile and cold start are
      measured against section 0.
- [ ] **P3.2 Trace the frames after a tab switch.** Record a Perfetto trace of one tab switch on the perf copy and find
      what draws for about 1.6 s.
      *Done when:* the cause is named, or ruled out as harmless with evidence.
- [ ] **P3.3 Data-layer candidates, only if measured.** Reminder reconcile runs on every write with no debounce;
      screens that load the whole tasks table (`observeAllSlim`) for counts; about 40 seed INSERTs on every launch;
      `PRAGMA synchronous` set only on one connection; per-write cost in `TrackedWriter`; per-tag count queries; the
      500 ms Pomodoro ticker. For each: measure on the 2,009-task copy, fix only if it matters, re-measure.
- [ ] **P3.4 Make the docs true.** Replace the invented numbers in `PERFORMANCE.md` and the QA report with measured
      ones, and save the measurement script as `tools/perf/measure.sh`.

**Gate 3:** baselines improved or unchanged, `PERFORMANCE.md` matches reality, measurement is repeatable by script.

### Phase 4 - Missing desktop features

**Gate G1 (decisions needed from the user before any data-model change):**
1. Default IDs: desktop uses `ws_default` / `area_default`; Android uses UUIDv5. Recommended: Android adopts the
   desktop literals.
2. Sync scope for v1.1: core hierarchy only; OKR, custom groups, legacy lists and history stay device-local.
3. Timestamp format: ISO 8601 UTC for new data; tolerate the desktop's old `datetime('now')` format.
4. Which desktop features the user actually uses, ranked by how often.

Then, in the user's order (candidates from the parity review): group-by (time, tag, project, area, priority);
in-view search with highlight; row badges (recurrence, waiting-on, pomodoro/attachment counts); My Day suggestion
categories; month calendar in Planned; OKR model (Android still has the old goals); custom groups; fuller Dashboard;
backup list and ZIP restore; weekly review. Pinning areas/projects. Import compatibility with the desktop's JSON.

Each feature: read the desktop implementation; write test vectors where logic is shared; schema changes only with
the user's review; UI; parity doc; perf copy check.

**Gate 4:** the user's ranked list is done or consciously deferred.

### Phase 5 - Sync (not started)

Follow `SYNC.md` and the Sync Phases in `OS11_Android_Phases_and_Tasks.md` (S1 engine against a mock desktop, S2 LAN
transport and pairing, S3 real desktop, blobs, hardening). Prerequisites, all of them:

- [ ] Gates 1-4 met and both schemas frozen except through a `sync_schema_version` bump.
- [ ] Desktop ADR-0011 written and the 15 desktop-side changes in `SYNC.md` section 12 agreed.
- [ ] `sync_queue` has a drain (it is never drained today) and the shared sync test vectors exist.
- [ ] Re-run the SCHEMA.md parity checklist against the desktop repo as it is then.

---

## 3. Measurement protocol (perf copy)

Always use the **perf copy** (`com.os11.app.perf`), never the real app. Compare only like with like.

Prerequisites: phone connected, **unlocked and kept awake** (Developer options -> Stay awake; the user sets this),
`adb get-state` = `device`, `dumpsys window` shows `isKeyguardShowing=false`. The perf copy needs its onboarding
clicked through once (Continue, Continue, "Skip task & finish setup" at screen px (545,2238), (545,2238), (545,2240)).
Seeding runs on first launch (about 21 s for 2,009 tasks); wait for `PerfSeed: seeding done` in logcat.

Screen is 1084 x 2412 px. Bottom tabs at y=2305: My Day x=136, Inbox x=408, Planned x=680, Browse x=952.

- **Cold start:** 7 runs of `am force-stop`, sleep 2, `am start -W -n com.os11.app.perf/com.os11.app.MainActivity`,
  read `TotalTime`. Discard the first run after an install; report the median and the range.
- **Warm scroll:** `dumpsys gfxinfo <pkg> reset`, then 6 times: swipe (300,1800)->(300,500) over 180 ms, wait 0.9 s,
  swipe back, wait 0.9 s; read total frames, janky %, and 50/90/95/99th percentiles. Run 3 times and report all.
- **First scroll after launch:** same swipes, but start straight after a cold start plus 4 s. Run 3 times.
- **Tab switch:** reset, tap a tab, wait 3 s, read total frames; 3 times per tab.
- **Idle:** reset, wait 10 s, read total frames.
- Always check `logcat` for `FATAL EXCEPTION` and `ANR in` at the end.

---

## 4. Tooling notes (learned the hard way)

- **Gradle must run in the Terminal panel tool**, not the Bash/PowerShell tools (they fail with "Unable to establish
  loopback connection"). Command shape (one line, cwd = repo):
  `$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'; .\gradlew.bat <tasks> --console=plain`
- Max 6 Terminal tabs open at once: close finished tabs with `stop_terminal_tab` (close: true).
- Targeted tests: `:app:testDebugUnitTest --tests '*Name'`. Full check: `:app:testDebugUnitTest :app:spotlessCheck --continue`.
- Perf copy: `:app:assemblePerf` (about 4-8 min), install with `adb install -r app/build/outputs/apk/perf/app-perf.apk`.
- Release: `:app:assembleRelease`, same install form. `adb` is at `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`.
- Format one new file: `.\gradlew.bat :app:spotlessApply '-PspotlessIdeHook=<full path to the file>'`.
- Robolectric's old SQLite can crash the test JVM on self-referencing cascades and drops `app/hs_err_pid*.log`:
  delete those files, never commit them.
- The repo uses CRLF working copies (`core.autocrlf=true`). That is fine; do not "fix" it.
- If the phone drops off `adb`: replug, set USB mode to File transfer, re-allow USB debugging; `adb kill-server` rarely helps.
- Temporary files go in the session scratchpad, not the repo.

---

## 5. Housekeeping backlog (do when convenient, one small commit each)

- [ ] Fix `MigrationTest.migration_1_2_executes_ddl_for_version_history` (it is a mock test of migration SQL text and
      has been failing since before this plan).
- [ ] Clear the 11 pre-existing Spotless violations in one formatting-only commit, so the check can pass.
- [ ] Delete the merged local branches (`fix/replace-upsert-cascade`, `fix/task-sheet-typing`, `perf/quick-wins`).
- [ ] Check whether the repo-root `temp/` folder (contains `.bak` copies) is tracked; if so, remove it.
- [ ] Add tests for the leaf-table `REPLACE` upserts left unchanged on purpose (reminders reset fired state on edit).
- [ ] `MainActivity` still uses `collectAsState` with `initial =`; revisit if it shows up in a trace.
