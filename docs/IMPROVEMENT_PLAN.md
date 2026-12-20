# OS11 Android - Improvement Plan

> Purpose: make the Android app fast, complete and trustworthy **before** sync is built.
> This file is the working checklist. Follow it in order. Tick a box only when the task's **Done when** line is
> true and has been checked, not when the code is merely written. Update "Last updated" and the checkboxes at the
> end of every task.

Last updated: 2026-11-11 (Phase 4 closed by the owner's statement "phase 4 is completed": goals committed on `feat/goals` as `66941b8` and `ba2730f`; Phase 4B started on `feat/look-and-feel`, Gate D1 decisions recorded in ADR-A16 (light and dark following the phone, bundled Inter, circle checkbox); earlier the same day: P4.1 default-ID migration built, tested and passed on the perf copy, then installed on the real phone; the phone test also found a crash-at-launch bug in any migration, fixed; earlier: Phase 1 done; Phase 2 done: every task P2.1 to P2.10 checked on the phone, only the owner's "I have used the app and agree" of Gate 2 is open; Phase 3 done by measuring, no app code changed; next Phase 4, which starts with the owner's ranked feature list; Gate G1 decisions 1-3 recorded in ADR-A15)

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

**Update 2026-11-11 08:38:** the real app now has the release build of `dfdb924` (database version 3, default ids
`ws_default` / `area_default`), installed in place after the owner said they had exported. See P4.1 for what was and
was not checked.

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
- [x] **P2.1 Shared task interaction host.** Extract Inbox's detail sheet, actions sheet and pickers into one
      composable keyed by task id. Migrate screens one at a time in this order: My Day, Planned, Project, Area,
      Important, All Tasks, Completed, Bucket, Tag detail, Search. Delete the duplicated per-screen code as each
      moves. One commit per screen group.
      *Done when:* on the perf copy, opening a task from each screen shows notes, subtasks, tags and attachments
      exactly as Inbox does, and no screen passes `notes = null`.
      *(Result, 2026-11-10: `TaskInteractionHost.kt` serves Inbox and the ten other screens; none passes
      `notes = null` any more (grep finds only a mapper in `TaskItem.kt`). Each screen's own `selectedTaskFor*` state,
      its sheet code and the per-screen `editTask` / `trashTask` / `addSubtask` ViewModel functions are deleted. The host
      also takes an optional `onSkipOccurrence` (Bucket keeps "Skip this occurrence"), shows the task's repeat rule, and
      exposes `toggleStarred` (the star on Tag detail rows did nothing before). On the perf copy (A142, 2,009 tasks) the
      detail sheet was opened from My Day, Planned, Project, Area, Important, All Tasks, Completed, Tag detail, Search
      and a Bucket (Anytime): every one shows Tags, Subtasks, Notes, Reminders, Attachments and Repeat, with real
      subtasks and tags where the task has them (for example "Subtasks (3)" and 3 tags on "Draft schedule #41" from both
      My Day and Search). On My Day, long-press opens the actions sheet and "Change date" then Tomorrow then Done moved
      the task to 2026-11-11 with the "Date scheduled / Undo" snackbar. A task added in the Area screen appeared at once.
      Not exercised on the phone: Indent, Duplicate and Trash from the non-Inbox screens (same host code as Inbox, which
      was checked), "Skip this occurrence" (no recurring task in the data; covered by unit tests), the Search screen's
      actions sheet (Search rows have no long-press). Behaviour changes to know about: Tag detail's "Move to trash" now
      trashes the task (it used to only remove the tag; tag removal is in the detail sheet); the detail sheet no longer
      closes itself when a Bucket task is completed. Still open and listed below: reminders (P2.2), repeat editing
      (P2.3), Move to (P2.4), swipe-left When on every list (P2.5).)*
- [x] **P2.1a Fix: lists did not update after a write (found while checking P2.1 on the phone).** `TrackedWriter`'s
      write transaction did not notify Room, so every list kept its old rows until the screen was recreated.
      *Done when:* a regression test fails without the fix and passes with it, and the phone shows a new task, a star
      and an indent within a second.
      *(Result: `LiveQueryUpdatesTest` (3 tests) fails on the writer path and passes after `inTransaction` calls
      `db.invalidationTracker.refreshAsync()`; on the perf copy the Inbox count rose within 1 s of saving, a star
      filled within 1 s and an indented row left the list within 1 s. Full suite: 228 tests, only the known
      `MigrationTest` failure. **Commit still waiting for the user.** The real app on the phone was updated in place at
      17:29 on 2026-11-10 (release build of the working tree, so it also carries the migrated Inbox; `firstInstallTime`
      unchanged; Inbox and My Day compared by screenshot before and after: identical). No JSON export was taken first;
      the owner chose that earlier. The fix itself was not exercised on the real app, to avoid writing to real data.)*
- [x] **P2.2 Reminders.** Wire add/delete reminder in the sheet to `ReminderService`. Check the notification and
      exact-alarm permission flow.
      *Done when:* a reminder set 2 minutes ahead fires a notification on the phone, and survives an app restart.
      *(Result, 2026-11-10, **checked on the phone** (A142, Android 16, perf copy). FOUND AND FIXED a real bug: the app
      never asked for the POST_NOTIFICATIONS permission anywhere, so on Android 13+ a reminder was saved but never
      showed. Adding a reminder now asks (the system prompt appeared and was allowed), and the sheet says "Notifications
      are off for OS11, so reminders will not appear" with a button to the settings if they stay off. Then: "+ In 1 hour"
      showed "Tue 10 Nov, 9:17 pm" at 20:17 and Delete removed it; a reminder typed as "today 8:26pm" in the date sheet
      fired a notification on the `os11_reminders` channel with its 4 action buttons at about 20:29, and the notification
      center showed "Draft schedule #41: Reminder"; a second reminder (20:38) was set, the app's process was killed with
      `am kill`, and the notification still arrived at about 20:42 (the alarm started the app). Delivery is late
      because the perf copy does not have the "exact alarms" special access, so Android used an inexact alarm with a
      window of 3 to 5 minutes (not changed: it is a system setting for the person to allow; the Reminder Reliability
      screen explains it). Not tested: a reboot (`BootReceiver` re-arms after one; covered only by earlier work), and
      force-stopping the app, which Android always treats as cancelling its alarms. The detail sheet's Reminders section
      now lists the task's reminders (`ReminderService.observeItemsByTask`, new `ReminderItem`) and adds one from "+ In 1
      hour", "+ Tomorrow 9 AM" or "+ Pick date and time" (the existing date sheet, so any date and a 15-minute time);
      delete works. The time maths moved out of the composable into `ReminderPresets` (pure, takes "now" and a zone from
      the clock, so no `Instant.now()` in UI); a time not in the future is refused. Tests: `ReminderChoiceTest` (10),
      `TaskViewModelReminderTest` (6), host tests. Still to see on the phone: the notification actually arriving, the
      POST_NOTIFICATIONS and exact-alarm permissions, and a reminder surviving an app restart.)*
- [x] **P2.3 Recurrence.** Wire `onRecurrenceRuleChange` with a real picker (daily, weekly, monthly, custom) using the
      existing recurrence logic and `recurrence_vectors.json`.
      *Done when:* completing a recurring task creates exactly one next occurrence with the deterministic ID.
      *(Result, 2026-11-10, **checked on the phone** (A142, perf copy): "Every week" saved and shown; custom "Every 4
      weeks" saved and shown; completing that task (dated 2026-11-16) left one new copy dated 2026-12-14, exactly 28 days
      later, and it kept the task's "waiting on" state. The Repeat row opens `RecurrencePickerSheet`
      (does not repeat, every day/week/month/year, or custom "every N days/weeks/months/years", N up to 99), saved
      through `TaskSchedulingService.setRecurrence` / `clearRecurrence` (so Undo works). (Changed later: a repeat now works with no date, as on the desktop.) Then a repeat needed a due date, so
      with no date the row said "set a date first". `RecurrenceRules` builds and reads the rules; a test feeds every rule
      the picker can build to the real `RecurrenceEngine`. Completing a recurring task was already covered by
      `TaskSchedulingServiceTest` (next copy with the deterministic ID). Not built: "after completion" basis and weekday
      rules (the service supports the basis; the picker does not offer it yet). Tests: `RecurrenceRulesTest` (8),
      `TaskViewModelRecurrenceTest` (3), host tests.)*
- [x] **P2.4 Move to.** A "Move to" picker (Inbox, Area, Project) in the actions sheet and the Inbox bulk bar, using
      `TaskService.moveTask`. Match the desktop's rule that moving a parent cascades its subtasks.
      *Done when:* tasks move and show up in the right list on the phone; unit tests cover subtask cascade.
      *(Result, 2026-11-10, **checked on the phone**: "Move to..." from My Day listed Inbox, every area and project and
      moved "Plan backlog #81" to Health project 3 (the row showed it at once); moving the parent "Draft schedule #41"
      (3 subtasks) to Work project 2 raised that project's count from 59 to 63, so the subtasks went with it. Found and
      fixed a real gap first:
      `TaskService.moveTask` and `bulkMove` moved only the one row, so a parent's subtasks stayed behind. Now, as on the
      desktop, a parent takes all its subtasks (any depth) along, a subtask moved alone to another area or project leaves
      its parent, bulk move takes the subtasks of each selected parent whatever the order, and Undo restores locations
      and the parent link. 10 real-database tests (`TaskMoveIntegrationTest`; 6 failed before the fix). UI: "Move to..."
      in the actions sheet and in Inbox's bulk bar opens `MoveToSheet` (Inbox, each area, its projects, search;
      completed and archived projects hidden). Tests: `MoveTargetsTest` (8), `TaskViewModelMoveTest` (5).)*
- [x] **P2.5 Scheduling actions everywhere.** Swipe-left "When" on every list; Add/Remove My Day, Waiting For,
      bucket moves in the actions sheet; replace the hard-coded `"Someone"` with the real waiting-on field.
      *Done when:* each action works from at least My Day, Planned and a project, verified on the phone.
      *(Result, 2026-11-10, **checked on the phone**. From My Day: the long-press sheet lists Move to..., Remove from My Day, Waiting for..., Move to Anytime, Move to Someday,
      Start Pomodoro focus and Fullscreen Focus Mode; "Waiting for..." with "Priya" and "In 3 days" put the task into
      the Waiting For list ("Waiting For (1)"), and that list now has a "Waiting on (optional, default: Someone)"
      field. Tapping "Remove from My Day" took a task out of My Day ("3 of 43" to "3 of 42" completed) and "Add to My
      Day" from Inbox put one in (back to 43); "Move to Someday" put a task in the Someday list ("Someday (1)");
      swipe-left on a Planned row and on a project row each opened "Set When". Swipe-left "When" is wired on every list
      except Completed (My Day, Planned, Project list and calendar views, Area, Important, All Tasks, Bucket, Tag
      detail). The actions sheet gained Add to / Remove from My Day, "Waiting for..." (asks who, with a follow-up of
      none / tomorrow / 3 days / a week) or "Stop waiting", and Move to Anytime / Someday; it scrolls now. The Waiting
      For list's hard-coded "Someone" is replaced by a "Waiting on" field (blank still means "Someone", shown in the
      placeholder). Tests: `TaskViewModelSchedulingTest` (6), host tests.)*
- [x] **P2.6 Start Pomodoro / Focus from a task.**
      *Done when:* the buttons appear in the sheet and start a session linked to that task.
      *(Result, 2026-11-10, **checked on the phone**: from "Update summary #201" the Pomodoro screen opened running
      (24:56, FOCUSING) with that task as the linked task, and "Fullscreen Focus Mode" opened focus mode on it ("FOCUSING
      ON Update summary #201"). "Start Pomodoro focus" starts a work session
      linked to the task (`PomodoroService.startSession(taskId, title)`) and opens the Pomodoro screen; "Fullscreen Focus
      Mode" opens focus mode for the task. Both are hidden for a completed task. A `LocalNavigateToRoute` provided by
      `OS11NavHost` lets the shared sheet navigate without every screen passing a callback.)*
- [x] **P2.7 Placeholders.** Real mic icon in Quick Add; hide "Component Gallery (Debug)" outside debug builds; board
      "add" asks for a name instead of creating "New task"; remove the quiet-hours claim in Settings (or build it);
      fix the Browse "All Tasks" count; fix the "Per SCHEMA.md" text in Settings -> Data.
      *Done when:* none of these remain; screenshot each.
      *(Result, 2026-11-10, **checked on the phone**: Browse's "All Tasks" reads 1803 and the All Tasks screen reads
      "All Tasks (1803)" (it was 747); "Component Gallery (Debug)" is gone from the profile menu on the perf build;
      Quick Add shows a blue microphone (screenshot taken); a project section's "Add task" opens a "New Task" dialog and
      the task got the typed name ("Plan the budget"); Settings reads "Follow-up time, stale days"; the Data screen
      reads "When sync is on, only these 7 settings are shared between your devices. Every other preference stays on
      this device." Quick Add's voice button is a real microphone
      (`OSMicIcon`, drawn in code; it was a play arrow); "Component Gallery (Debug)" shows only when
      `BuildConfig.DEBUG`; the project board and list "add task" buttons ask for a name (`NewTaskDialog`) instead of
      creating "New task"; Settings no longer promises quiet hours (not built); Browse's "All Tasks" count is the number
      of open tasks (it was Inbox plus Planned, 747 against 1,801 on the perf copy); the Data screen's sentence no longer
      says "Per SCHEMA.md".)*
- [x] **P2.8 Area and Project management.** Rename, color, icon, move project to another area, delete with
      confirmation and undo. (Pinning needs a schema change: defer to Phase 4.)
      *Done when:* all work on the phone, and delete is covered by a test that checks children are handled safely.
      *(Result, 2026-11-10, **checked on the phone**. Seen working:
      the area's "Edit name, icon, color" dialog renamed "Work" to "Studio" and set a color, shown at once;
      "Delete area..." on an area with projects was refused with "Move or delete this area's projects and tasks
      first."; "Move to area..." took "Work project 1" to Home (the Studio area went from 4 projects to 3); "Delete
      project..." asked first ("Its 71 tasks go to Trash...") and then "Project deleted / Undo" appeared; deleting
      "Work project 3" and pressing Undo straight away brought it back with its 62 tasks (62 before and after);
      "Work project 2" was left deleted on purpose, so its tasks are in Trash on the perf copy. Later: a project's own
      edit dialog renamed "Work project 3" to "Launch plan" and set a color; a new empty area was deleted ("Area
      deleted / Undo") and Undo brought it back in Browse. The services had no edit at all and a
      lossy delete, so they were fixed first. `AreaService.updateArea`, `ProjectService.updateProject` (name, icon,
      color; Undo), `moveProjectToArea` (open tasks follow, as on the desktop; Undo). `deleteArea` follows the desktop:
      refused for the last area and for an area that still has projects or tasks. `deleteProject` used to restore only
      the project row on Undo, although deleting also removes its sections and milestones and clears its tasks' project;
      now tasks go to Trash (as on the desktop) and Undo restores the project, sections, milestones and every task's
      project, section and trash state (a task that was already in Trash stays there). 10 real-database tests
      (`ProjectAreaManagementIntegrationTest`). UI: the project's options menu has Edit name/icon/color, Move to
      area, Delete project (with confirmation); the area screen has an options menu with Edit and Delete area; the area
      screen now observes its area, so a rename shows at once. Pinning stays in Phase 4 (needs a schema change).)*
- [x] **P2.9 Notification center.** Log fired reminders into notification history so the center is not Pomodoro-only.
      *(Result, 2026-11-10, **checked on the phone**: after the reminder fired the notification center showed "Draft
      schedule #41: Reminder" ("1 new"). `NotificationService.recordReminderFired`
      writes a "reminder" history row and posts no second system notification; `AlarmReceiver` calls it after posting
      the reminder notification. Done when: a fired reminder shows in the notification center on the phone.)*
- [x] **P2.10 Close the phase.** Update `ANDROID_VS_DESKTOP.md`. Run a full pass on the perf copy: every screen, every
      action. Re-measure against section 0 baselines.
      *(Result, 2026-11-10: `ANDROID_VS_DESKTOP.md` has a new "Status after Phase 2" section (what matches, what is
      left). Full pass on the A142 perf copy: every task screen and every action this phase added was used (see
      P2.1 to P2.9), and Dashboard, Day Plan, Goals, Pomodoro, Trash, Tag Manager, Notification Center, Settings and
      Data all opened with no crash (0 `FATAL EXCEPTION` or `ANR in` lines in logcat over the whole session). Not
      re-tested: editing inside Goals, Dashboard export, Day Plan scheduling, Tag Manager merge (untouched by this
      phase). **Re-measured** with the section 3 protocol, same phone, perf copy (now about 1,740 tasks after test
      edits, 2,009 at the baseline, so not exactly like for like): cold start median **247 ms** (7 runs after
      discarding the first: 270, 226, 266, 239, 262, 233, 247; range 226 to 270; baseline about 500); warm scroll, My
      Day, 90th percentile **9, 8, 9 ms** (3 runs; baseline 11 to 13); warm scroll, Inbox, **12 and 9 ms** (2 runs;
      baseline 12); first scroll after launch **9, 9, 9 ms** (3 runs; baseline 24 to 29); idle **0 frames** in 10 s;
      frames after one tab switch **198 to 206** in 3 s (baseline 190 to 200, cause still unknown, Phase 3). So no
      baseline is worse. The perf copy now has the "Full GTD" module preset on, a deleted "Work project 2" (its tasks
      are in Trash), a renamed "Studio" area, a "Launch plan" project, a daily repeat on "Read summary #121" and two
      "Temp" test areas; it can be re-seeded.)*

**Gate 2:** no no-op buttons remain; baselines not worse; parity doc updated; user has used the app and agrees.

### Phase 3 - Start-up and scroll (measure first)

Goal: remove the rough first scroll and the unexplained post-switch drawing. Every optimisation needs a measurement
that justifies it; skip any that does not show a gain.

- [x] **P3.1 Real baseline profile.** Add a baseline-profile / Macrobenchmark module (new dependencies: add to
      `DEPENDENCIES.md` first, get the user's OK). Replace the hand-written class-only `baseline-prof.txt`. Delete the
      fake `MacrobenchmarkBaselines.kt` (hard-coded "passed" constants).
      *Done when:* the profile is generated on the phone, and first-scroll 90th percentile and cold start are
      measured against section 0.
      *(Result, 2026-11-10: **skipped on purpose, because the measurements show no gain is possible**; the fake
      `MacrobenchmarkBaselines.kt` is deleted. Instead of building the module, the best any profile could achieve was
      measured with no new dependency, by forcing three compile levels on the phone with `cmd package compile` (cold
      start median of 8 runs after discarding the first; first scroll = 3 runs, 90th and 99th percentile frame time):
      **no precompiled code** (as with no profile) 365 ms, first scroll 11 to 16 ms and 44 to 57 ms, 1.3 to 2.2 % janky
      frames; **the profile that ships** (hand-written `baseline-prof.txt`, installed by `profileinstaller`, after
      `compile --reset` so no usage data from my testing was in it) 283 ms, 9 to 10 ms and 14 to 16 ms, 0.1 to 0.2 %
      janky; **everything precompiled**, the ceiling for any profile, 305 ms, 9 ms and 13 to 14 ms, 0.1 to 0.2 %. The
      shipped profile already reaches the ceiling, so a generated one cannot add anything measurable and the
      Macrobenchmark module (new dependencies, long builds) is not justified. Caveat: this is the state after
      `compile -m speed-profile`, which is what a Play Store install gets; a sideloaded APK stays on the slower
      "no profile" numbers until Android's background compile runs. `DEPENDENCIES.md` S-7 records the decision.)*
- [x] **P3.2 Trace the frames after a tab switch.** Record a Perfetto trace of one tab switch on the perf copy and find
      what draws for about 1.6 s.
      *Done when:* the cause is named, or ruled out as harmless with evidence.
      *(Result, 2026-11-10: **named and harmless: it is Android's normal response to a tap on a ripple button, not
      OS11 work.** What the experiments showed on the A142 (Android 16, 120 Hz): a burst of about 200 frames (about 1.7
      s at 120 Hz) follows a tap on the bottom tab even when the tab is **already selected** (no navigation); tapping
      the Quick Add button gave 361 and a task row 275; tapping a blank area gave 0; opening the same four screens
      through Search's quick-navigation buttons, or opening Important, Completed and All Tasks (up to 1,700 rows), gave
      only 8 to 24 frames; turning on the app's own Reduce Motion (animation tokens off) changed nothing (202 to 206);
      turning off save/restore state on the tab navigation changed nothing (196 to 204; the change was reverted); and
      **Google's own Clock app gave 204 frames for the same test**, tapping its already-selected bottom tab. Each frame
      is cheap (average 3.2 ms, GPU 90th percentile 6 ms, 1 janky frame in 200, 0 missed vsyncs), the burst ends by
      itself, and the screen draws 0 frames when nothing is touched. A burst of about the same size also appeared once
      at about 12 s after launch with no touch; it was not traced (a normal app leaves no per-frame trace data unless
      it is marked "profileable", and Android Studio's trace reader is a server with no command line, so Perfetto
      could not be used on the app's frames; a standalone reader would have to be downloaded, which was not done). That
      one is unexplained but cheap in the same way. No code change.)*
- [x] **P3.3 Data-layer candidates, only if measured.** Reminder reconcile runs on every write with no debounce;
      screens that load the whole tasks table (`observeAllSlim`) for counts; about 40 seed INSERTs on every launch;
      `PRAGMA synchronous` set only on one connection; per-write cost in `TrackedWriter`; per-tag count queries; the
      500 ms Pomodoro ticker. For each: measure on the 2,009-task copy, fix only if it matters, re-measure.
      *(Result, 2026-11-10: **measured on the phone with a temporary instrumented build (reverted, not committed);
      nothing justified a change, so no code was changed.** `PRAGMA synchronous`: the writer and the reader connection
      both report `synchronous=1` (NORMAL), `foreign_keys=1`, WAL; so it is applied to every connection, not just one.
      Seed inserts on every launch: `seedDefaults` took 4.6 ms (1.6 % of the 283 ms cold start). Write cost: 40 star
      toggles, median 6.2 ms, 90th percentile 17.8 ms, 95th 19.0 ms, one outlier of 143 ms (the target is a 95th
      percentile under 20 ms, so it holds, narrowly). Reminder reconcile after each write: median 2 ms, maximum 7 ms
      with no pending reminders; it costs about one extra query per pending reminder and runs in the background, so
      it cannot stall the screen; worth a debounce only if bulk operations on a person with dozens of reminders ever
      feel slow. Screens that load the whole table: after a tab switch to Browse the slowest frame was 12 to 14 ms in
      two runs, so no stall. Per-tag counts: Browse (50 tags) is covered by the same measurement. Pomodoro 500 ms
      ticker: not measured; it only runs while a timer is active (ADR-A09 computes time from timestamps). Left over
      from the tab-switch measurements: opening Planned has one slow frame of about 35 ms in both runs (34.6 and 36.1
      ms); small and one-off, not chased.)*
- [x] **P3.4 Make the docs true.** Replace the invented numbers in `PERFORMANCE.md` and the QA report with measured
      ones, and save the measurement script as `tools/perf/measure.sh`.
      *(Result, 2026-11-10: `PERFORMANCE.md` lost its invented "measured" table and its fully ticked pre-ship
      checklist (14 boxes with no evidence); it now has a table of real phone measurements and a checklist where only
      the two checks that were run are ticked. `docs/QA_AND_SOAK_REPORT.md` lost its unreproducible 50,000-event monkey
      run, 24-hour battery soak, reboot, low-storage and "denied permissions PASS" claims (the last was false: the app
      never asked for the notification permission) and now lists what was really checked and what has not been run.
      `tools/perf/measure.sh` repeats the section 3 protocol and prints a Markdown table; it refuses to run against the
      real app. `DEPENDENCIES.md` S-7 no longer claims a "verified" baseline profile. The first full run of the script exposed two
      weaknesses (the phone's screen had turned off, giving 0-frame rows, and the compile level was not shown), which
      were fixed; the re-run on 2026-11-10 22:50 with `COLD_RUNS=6 SCROLL_RUNS=2`: compile level speed-profile, cold
      start median 236 ms (5 runs after the first), first scroll 90th percentile 9 ms (2 runs), My Day 8 to 9 ms,
      Inbox 9 to 12 ms, idle 0 frames, 204 to 206 frames after each tab tap, 0 crashes.)*

**Gate 3:** baselines improved or unchanged, `PERFORMANCE.md` matches reality, measurement is repeatable by script.
*(Met 2026-11-10: Phase 3 changed no app code, so the baselines are unchanged from the end of Phase 2 (cold start about
283 ms and first scroll 90th percentile 9 to 10 ms on the same build); the docs now match reality; and the script
repeats the measurements.)*

### Phase 4 - Missing desktop features

**Gate G1 (decisions needed before any data-model change).** Decisions 1 to 3 were delegated by the owner and are
recorded in `docs/decisions/ADR-A15-schema-decisions-before-sync.md` (2026-11-10):
1. Default IDs: Android adopts the desktop literals `ws_default` / `area_default`. **First Phase 4 task:** change the two
   `IdGenerator` functions, write a Room migration that rewrites the default rows and every row that points at them,
   update the shared ID vectors. Needs a fresh JSON export, a test on a realistically shaped database and the owner's
   review of the migration path before it ships.
2. Sync scope for v1.1: core hierarchy only; OKR goals, custom groups, legacy lists and history stay device-local
   (so goals and Pomodoro history will not appear on the other device in v1.1).
3. Timestamp format: ISO 8601 UTC with milliseconds and `Z` for new data; tolerate the desktop's legacy
   `YYYY-MM-DD HH:MM:SS` on read. Merges order by hybrid logical clock, not by these strings.
4. **Partly answered (owner, 2026-11-11):** "for now just implement goals feature" - Goals first and nothing else yet.
   The rest of the list is still unranked. This orders Phase 4; it does not block sync. See the feature list below.

- [x] **P4.1 Default-ID migration (Gate G1 decision 1).** *(Closed 2026-11-11 by the owner's statement that Phase 4 is
      completed; the open real-phone bullet below stands as written, I did not read Inbox/Browse counts before the update.)* Database version 3: the default workspace and area become
      `ws_default` / `area_default`, with every row that refers to them.
      *Done when:* code and tests are green (done), the migration passed on the perf copy (done), **the owner has a
      fresh JSON export and has reviewed the migration path (open)**, and only then it goes on the real phone (open).
      - [x] `DeterministicIds.defaultWorkspaceId()` / `defaultAreaId()` return the literals; `Migrations.kt`
            `MIGRATION_2_3` rewrites `workspaces`, `areas`, `projects`, `tasks`, plus the id text stored in
            `sync_queue`, `sync_field_clock`, `sync_tombstone`, `sync_pending`, `sync_conflict_log`,
            `version_history`, `task_history`. Copy first, repoint children, delete the old row last and only when
            nothing refers to it (foreign keys cascade on delete). A desktop-import overlap (`ws_default` already
            there) is merged, the desktop row wins. Every statement is repeatable.
      - [x] `DefaultIdMigrationTest` (8 tests): a version 2 database built from `2.json` with a renamed default area, 400
            bulk tasks, subtasks, trash, reminders, sync outbox and history; whole-database before/after comparison
            (only the two ids change, `updated_at` untouched); foreign keys ON; repeat run; desktop-import merge; no
            legacy rows; fresh install; the three partial indexes.
      - [x] Perf copy (2,009 tasks, A142, Android 16): upgraded in place from version 2. All Tasks 1741, Inbox 192,
            Important 137, Planned 536, Completed 204 and every area total unchanged; adding a task works (needs the
            `ws_default` row); search finds old and new tasks (the search index was rebuilt by the trigger on every
            task row); no crash. First launch after the upgrade took 1,860 ms including the migration (app not yet
            precompiled), so the migration of 2,009 tasks took under 1.9 s. Cold start afterwards: median 274 ms, 7
            runs, range 255 to 289, speed-profile, **phone held in landscape** (the Phase 3 baseline of 236 ms was
            portrait, so not strictly comparable; the same code measured 283 ms in another Phase 3 set).
      - [x] **Found by the phone, not by the unit tests:** Room's schema check after any migration rejects the three
            partial `tasks` indexes (`idx_tasks_bucket`, `idx_tasks_waiting`, `idx_tasks_inbox`) that `OS11DatabaseCallback`
            creates, so the first attempt crashed the perf copy at launch ("Migration didn't properly handle: tasks";
            the database was intact afterwards: the fixed build upgraded it with every count unchanged). Fixed: every migration is built with `migration()` which drops
            them first; `onOpen` recreates them. This would have crashed the real app on its first launch after the
            update, with or without the default-ID change. See `SCHEMA.md`.
      - [x] Owner: fresh JSON export from the real app (Profile menu, Settings, Data, Export JSON) and review of this
            migration. The owner said on 2026-11-11 that the export was done; **I could not see the file** (no new
            JSON/ZIP/CSV under `/sdcard` in the last 36 hours; it may be in a cloud drive). Rollback note: once the real
            app has migrated to version 3 an older build cannot open the database, so the export is the only way back.
      - [ ] Real phone: **installed 2026-11-11 08:38** (release build of `dfdb924`, `adb install -r`, same package,
            same signing key SHA-256 `797e8bea...`, `firstInstallTime` unchanged so data kept). First launch 1,540 ms,
            no crash, no ANR, no database error in the log; My Day opened and showed one task, "bbb b" (due 2026-11-10,
            "0 of 1 completed"). **Not finished:** the phone was in use (YouTube), so Inbox, Browse and the area totals
            were not read, and I have no before/after counts for the real data. Open: the owner opens the app once and
            confirms My Day, Inbox and Browse look right. Note: before the update the app showed the "Previous My Day
            Tasks" prompt (1 task); after it, the prompt was not showing and "bbb b" was on My Day. I tapped nothing; the
            migration does not touch My Day dates, so most likely the prompt was answered on the phone in between.
            Android later reclaimed the background process (`LOW_MEMORY`), which is not a crash. The previous release APK
            is kept at `app-release-previous-v2.apk` in the session scratchpad (it cannot open a version 3 database).
      - Not done: shared ID test vectors. No default-ID vector file exists on either side (`domain/src/test/resources/
        vectors` holds NLP, recurrence and scheduling only); the two literals are pinned in `DeterministicIdsTest`.
        The desktop needs the same pin in its ADR-0011 work.

- [x] **P4.2 Goals (the desktop's OKR model), database version 4.** *(Committed 2026-11-11 on `feat/goals`: code
      `66941b8`, documents `ba2730f`. Closed by the owner's statement that Phase 4 is completed.)* Objectives with key results (number, work, habit),
      check-ins, habit ticks, linking tasks and projects; the old single-number goals are converted, not dropped.
      Decisions and the list of deliberate differences from the desktop: `docs/decisions/ADR-A17-goals-okr-model.md`.
      *Done when:* tests green (done), migration passed on the perf copy with old goals in it (done 2026-11-11),
      screens checked on the phone (done on the perf copy), the owner has reviewed the migration and the screens, then
      the real phone is updated with a fresh export (done 2026-11-11 11:18, see below; the owner's review of the screens is open).
      - [x] `:domain` `logic/okr` (progress, health, pace, check-in due, list state, habit week streaks, validation),
            ported from the desktop's `okr.ts`; 20 tests, among them every case of the shared `okr_vectors.json`, which
            is built from the desktop's own `okr-domain.test.ts` plus boundary cases (pace grace edge, month-end
            clamping, April financial year). The numbers match the desktop's expected values.
      - [x] Tables `objectives`, `key_results`, `kr_check_ins`, `kr_habit_logs`, `key_result_id` on `tasks` and
            `projects`; `MIGRATION_3_4` converts old goals (each becomes an objective with a "Progress" number key
            result; goals with linked work also get a "Linked work" key result; a task linked to several goals goes to
            the oldest goal; the old streak counter is not carried over). `GoalsMigrationTest` (8) checks the
            conversion on a version 3 database built from `3.json`, and the migrated structure against Room's own
            `4.json` column by column, foreign key by foreign key and index by index; the SQL also matches Room's
            generated DDL character for character. Safe with foreign keys on and when run twice.
      - [x] `GoalService` (20 tests on a real in-memory database): create/edit/validate, check-ins and Undo, habit
            ticks, work rollups (a task counts once; trashed, subtask and archived items do not), link/unlink (linking
            again moves it), delete goal and delete key result with Undo restoring history and links, complete/pause/
            archive with Undo, reset history.
      - [x] Screens: goals list (active/paused, collapsed completed and archived, state badge, check-in button, options),
            goal detail (progress, key result cards per kind, quick update, linked work, history, edit/delete), sheets
            for create, edit, key result, check-in (stale first) and link work. Undo through the app's snackbar.
      - [x] Backup: export and import carry the new tables with the desktop's key names; a backup from before version
            4 (old `goals` / `goal_links`) imports as objectives (`GoalsBackupTest`, 4 tests).
      - [x] Full check (2026-11-11, after the habit, task sheet and the two fixes): 365 unit tests, only the known
            `MigrationTest` failure; Spotless flags only the 3 old files; Detekt 14 issues, all old, none in goals
            code.
      - [x] **Perf copy on the phone** (2026-11-11, real device, release-like perf build): upgraded in place from
            version 3 with old-style goals created beforehand: no crash, every Browse count identical, the old goals
            converted (progress and periods kept). Created a goal and used all three key result kinds, a check-in with
            Undo, a habit tick, deleting a goal with Undo (restores it with its key result), the task sheet's Goal row
            and picker, and the habit auto-tick (completing a linked task ticked today). Search still finds tasks
            ("summary" returned 50) and the cold start is a median of 240 ms over 7 runs (225 to 525 ms; the first run
            was 525), speed-profile compiled, so the migration did not slow it. Two defects found and fixed: a goal made
            today showed "Overdue by 34d" (first check-in now counted from the creation day), and converted goals
            showed "Linked work 0 of 0" because the old app allowed linking a subtask (now moved to its top-level
            task). The second fix is covered by tests only: the perf copy had already been converted before it.
      - [x] **Real phone** 2026-11-11 11:18: the owner confirmed a fresh JSON export in chat (I never saw the file), then
            the release build was installed in place (`adb install -r`, package `com.os11.app`, same signing certificate
            `797e8bea...`, version code unchanged). First launch: no crash (cold start 439 ms), the migration ran, My Day
            ("bbb b", 0 of 1), Inbox (2 tasks) and Browse counts (Important 0, My Day 1, Inbox 2, Planned 1, All 3,
            Completed 1) look right, and Goals opens on its empty state (the real app had no goals, so nothing was
            converted). No buttons that edit data were tapped.
      - [x] Owner review of the goals screens on the real phone, then commit. Review: the owner said on 2026-11-11 that
            Phase 4 is completed (I have no separate list of what they checked). Committed on `feat/goals`, not pushed.
      - [x] Added 2026-11-11 at the owner's request: **habit auto-tick** (completing a task whose own link is a habit
            key result ticks today; `HabitAutoTick`, hooked into single and bulk completion; never un-ticks;
            best effort so a failure cannot stop a completion; 7 tests on a real database) and **a Goal row in the
            task detail sheet** (pick a key result of an active goal, or none; moving is automatic; 3 view model
            tests and 2 service tests). Both checked on the perf copy on the phone 2026-11-11 (completing a linked task ticked
            today on the goal's habit key result; the Goal row and its picker opened and listed the goals' key results).
      - Still not built (listed in ANDROID_VS_DESKTOP.md): key result choice on the project form, sparkline,
        "show completed" in the link picker, goal glyph on task cards, the separate Habits tab.
      - Open question for the desktop side: because goals are device-local, `tasks.key_result_id` and
        `projects.key_result_id` must be excluded from the synced fields (SYNC.md section 12 item 6; desktop ADR-0011).

Then, in the user's order (candidates from the parity review): group-by (time, tag, project, area, priority);
in-view search with highlight; row badges (recurrence, waiting-on, pomodoro/attachment counts); My Day suggestion
categories; month calendar in Planned; OKR model (Android still has the old goals); custom groups; fuller Dashboard;
backup list and ZIP restore; weekly review. Pinning areas/projects. Import compatibility with the desktop's JSON.

Each feature: read the desktop implementation; write test vectors where logic is shared; schema changes only with
the user's review; UI; parity doc; perf copy check.

**Gate 4:** the user's ranked list is done or consciously deferred.
**Met 2026-11-11 by the owner's statement "phase 4 is completed".** Only goals were built (the owner's ranking was "for
now just implement goals feature"); every other item in the list above is consciously deferred, not done: group-by,
in-view search with highlight, row badges, My Day suggestion categories, month calendar in Planned, custom groups,
fuller Dashboard, backup list and ZIP restore, weekly review, pinning, desktop JSON import compatibility. They can be
pulled into a later phase or after sync; none blocks sync.

### Phase 4B - Look and feel (added 2026-11-10 at the owner's request; started 2026-11-11 on `feat/look-and-feel`)

Goal: the app looks better and common operations take fewer steps, without slowing it down or touching the database.
This is a separate phase on purpose: Phase 4 changes data and adds screens, and this phase changes how every screen
looks, so doing it right after Phase 4 means the new screens get the new look too, and one bad batch of visual changes
cannot block a data migration. It does not change the schema, so it is **recommended before sync but not a technical
prerequisite**: if it runs long it can move after sync without blocking it. Time-box it (suggested: one task group per
session, owner reviews screenshots before the next).

What already exists and makes this cheaper: every colour, size, radius and duration lives in `ui/theme/Tokens.kt`
(feature code may not use literals; ADR-A04), so a new theme is mostly a token change; the components are the `OS*`
set, with a debug component gallery; `PerfDataSeeder` gives realistic data for before/after screenshots; and
`tools/perf/measure.sh` proves a change did not slow things down. What does not exist: the Inter font (the code says
`InterFontFamily = FontFamily.SansSerif`, so the phone's default font is used today), a light theme (the rules say
dark only), and any measure of how many taps an operation takes.

**Gate D1 (owner decisions needed before design work; ask in concrete terms with before/after pictures):**
1. Direction: keep the desktop's look (parity) or let Android diverge where it looks better on a phone?
2. Theme: stay dark only, or add a light theme (and "follow the phone")? Adding light changes ADR-A04 and every token.
3. Font: bundle Inter (an open-licence font file added to the app, about 0.3 to 0.8 MB; needs a `DEPENDENCIES.md`
   entry) or keep the phone's font?
4. Which screens matter most, so they are done first (suggested start: My Day, Inbox, the task row, the task sheet).

- [x] **D1 Owner decisions** (above) recorded in an ADR (ADR-A16, `docs/decisions/ADR-A16-look-and-feel-direction.md`).
      *Done when:* the owner has seen before/after mock-ups of one screen and chosen a direction.
      Answers, 2026-11-11, after a before/after mock-up of My Day (current dark, proposed light, proposed dark while
      adding a task): (1) direction: UI like Things 3 and Apple Reminders, convenience like Apple Reminders, Android may
      differ from the desktop; (2) theme: light and dark, following the phone; (3) font: bundle Inter; (4) checkbox:
      circle. Question 4 of Gate D1 (which screens first) was not ranked: start with My Day, Inbox, the task row, the task
      sheet and Quick Add, as suggested above; the owner can reorder at any time. The first mock-up was an inline
      picture; a fuller one (seven screens, light and dark) is a private Artifact, linked in ADR-A16. Its details are
      "Proposed" and reviewed per screen in D5. After a second round (2026-11-11) the owner added: the app must have its
      own character and not read as a Things 3 / Reminders clone; sans-serif only; no timeline on My Day; and picked
      accent Sky blue, title font Bricolage Grotesque (text stays Inter), and to keep typing-syntax chips, Inbox routing
      chips, area colours and tag shapes. All of it is in ADR-A16 ("Owner rules added" and "Picks").
- [x] **D2 Theme and tokens.** Adjust colours, spacing and radii in `Tokens.kt` only (plus a light set if chosen).
      Check contrast (text against its background meets WCAG AA) and that nothing uses a literal value.
      *Done when:* the Konsist token rules still pass, contrast is checked, and the owner approves screenshots of the
      four tab screens.
      Built 2026-11-11 on `feat/look-and-feel` (committed as `9f345d6`, with D3):
      - [x] Light and dark palettes in `Tokens.kt` (warm paper and ink, Sky blue default accent, deeper status and tag
            colours on paper), contrast helpers in `Contrast.kt`. The stored default accent `#4da3ff` now means "the
            theme's default" (Sky), so no migration. A custom accent that is too light or too dark for the page is moved
            toward black or white until it passes. Material colour scheme built for both themes.
      - [x] Settings > Appearance > Theme (System / Light / Dark), stored as the device-local `appearance_mode`
            (not in the sync allowlist, not the desktop's `theme`). `MainActivity` follows it, keeps the splash up until
            the saved settings are read (no wrong-theme first frame), and sets the status and navigation bar icons to
            match. Splash and window background follow the phone's night mode (`values` and `values-night`).
      - [x] `OSSwitch` thumb no longer a literal white (invisible on paper); accent swatch tick picks white or ink.
      - [x] Contrast checked by `ThemeContrastTest` (11 tests): text 4.5:1 on every surface, tertiary text, placeholders,
            text on accent fills, accent text on its own tint, accent fills, checkbox outline, status and priority
            colours, all 12 tag colours, in both themes, for Sky and the five preset accents. It first failed for Purple
            (4.23:1 text on the fill) and Rose (4.48:1 accent text on a raised surface); the palette logic was fixed,
            not the test.
      - [x] Checks 2026-11-11: 378 app tests, only the known `MigrationTest` fails; Konsist architecture rules pass;
            Detekt back to the 14 old issues; Spotless reports only the 3 old files. The real components were also
            rendered in both themes in a throwaway Robolectric test and looked right (the test was deleted again).
      - [x] Screenshots of the four tab screens in Light and Dark, plus Settings > Appearance, taken on the real phone
            (A142, perf copy `com.os11.app.perf` installed over itself at 13:50; the emulator cannot start because C:
            has about 2 GB free). System followed the phone's dark mode on first launch; Light switched at once; the
            status bar and gesture bar icons flipped with the theme. Nothing was clipped or unreadable. Sent to the
            owner as side-by-side pictures. Not measured: start-up time (first launch after install 1.5 s, not
            comparable; D3 and D7 measure with `tools/perf/measure.sh`).
      - [x] The owner approved the look of the four tab screens on 2026-11-11 ("Approve D2") after seeing the
            Light and Dark screenshots from the phone. D2 is done.
      - Known and left for later: the two home-screen widgets (`QuickAddWidget`, `MyDayWidget`) keep fixed dark colours
        and do not follow the theme; most screens still use the old top bar and bottom bar bands (D5 removes them).
- [x] **D3 Font.** *(Done 2026-11-11, committed as `9f345d6`; results below.)* Bundle the chosen font, wire it through `Fonts.kt`, check large font sizes (Settings > Appearance
      Font Size, and the phone's own font scaling) do not clip.
      *Done when:* text uses the font on the phone, no screen clips at the largest sizes, and cold start is no worse
      (`tools/perf/measure.sh`).
      Built 2026-11-11 on `feat/look-and-feel`, after the owner said "Yes, download":
      - [x] Downloaded and checked (sizes equal the headers, real fonts with the expected axes): Inter variable
            (876,576 bytes) and Bricolage Grotesque variable (408,496 bytes) from `github.com/google/fonts`, plus both
            `OFL.txt`. Fonts in `res/font`, licences in `assets/licenses`, entries in `DEPENDENCIES.md`.
      - [x] `Fonts.kt`: `InterFontFamily` (400/500/600/700 from the one variable file) for all text,
            `DisplayFontFamily` (Bricolage Grotesque, 600/700, `opsz` 36) for `viewTitle`, `subViewTitle` and `statNumber`
            only, which are now Bold. `os11Type` and `OS11Theme` take the display family. No serif anywhere.
            `TypeFontsTest` (3 tests). Note: Bricolage's default instance is 96pt ExtraBold, so weight and `opsz` are set
            explicitly.
      - [x] Checks: 381 app tests, only the known `MigrationTest` fails (`TrackedWriterTimingTest` failed once while
            Gradle was also assembling the APK and passed alone, 30 s run, so it was load noise); Detekt at the 14 old
            issues; Spotless only the 3 old files; Konsist passes.
      - [x] Baseline before the fonts (perf copy, D2 build, speed-profile, Light theme, A142, `tools/perf/measure.sh`):
            cold start median 268 ms (7 runs after discarding the first: 282 229 295 276 225 268 265, range 225 to 295);
            first scroll p50 6 ms, p99 11 to 12 ms, 0.11% janky; warm scroll My Day p99 10 to 12 ms, Inbox p99 11 to 17 ms;
            idle 0 frames; no crashes. Perf APK 12,550,813 bytes.
      - [x] Fonts are stored **uncompressed** in the APK (`androidResources { noCompress += "ttf" }` in
            `app/build.gradle.kts`): stored compressed (as first built), every one of the six font instances inflates the
            whole file when opened, and the system cannot map it. Perf APK sizes: before the fonts 12,550,813 bytes;
            fonts compressed 13,282,105; fonts uncompressed (shipped) 13,857,041, which is **+1,306,228 bytes (+10.4%)**
            for the two fonts.
      - [x] Cold start, honestly. The first comparison (268 ms before, 310 ms after) was wrong: the same "before" APK
            measured 324 ms an hour later, so the phone drifts by about 50 ms between sessions. Builds were then
            installed one after another and measured in turn (speed-profile each time, first run discarded, medians of 7
            runs in ms): original 331 and 342 against fonts compressed 355 and 341 against fonts uncompressed 333 and
            327; later original 323 and 351 against uncompressed 323 and 368; the last valid pair, phone idle and both
            builds at speed-profile, original 376 against final 382 (+6 ms). Conclusion: no regression larger than the
            noise (about +-20 ms) could be found, and a cost of a few ms cannot be ruled out. The compressed build looked
            a little slower (348 against 338 on average), which is why the fonts are stored uncompressed.
            **Measuring tip:** a background security scan on the phone (`com.sophos.smsec`, up to 380% CPU) runs after
            every APK install and made cold start 2 to 3 times slower for a few minutes; check `top` and wait for it to
            settle before measuring. Scroll was unchanged (warm scroll p99 10 to 16 ms, the same as before; first scroll
            p99 13 to 14 ms against 11 to 12).
      - [x] Text uses the fonts on the phone: Bricolage Grotesque for the top bar title, the date and screen titles,
            Inter for the rest. Largest sizes checked on My Day, Inbox, Planned, Browse and Settings > Appearance: app Font
            Size Extra (1.25x) was fine everywhere. The phone's own font scale at 1.5 found two real problems, now fixed:
            the bottom bar labels were cut off (the bar had a fixed height; it now grows when the phone's font scale is
            above 1 and is unchanged at the default size) and Browse broke words and numbers in the middle ("20 / 5",
            "Pomod / oro"; the smart-list cards may now grow, the count stays on one line, and `OSChip` never breaks inside
            a word). After the fix at 1.5 nothing is clipped; a few Browse labels shorten with an ellipsis ("Comple...",
            "Waiting F...", "Pom...") which D5 should solve by laying the grid out differently. Not tested: the phone's
            maximum scale (2.0). The phone's font scale was put back to 1.0 and the app's Font Size to Medium.
      - [x] Final checks on the shipped code: 381 app tests, only the known `MigrationTest` fails; Konsist passes;
            Detekt at the 14 old issues; Spotless only the 3 old files.
- [x] **D4 Components.** Review the `OS*` components in the gallery against the new direction: row, checkbox, chips,
      buttons, sheets, dialogs, empty states, the quick-add bar. One change per component, all screens inherit it.
      *Done when:* each component has a dark-theme preview and the owner has approved the gallery.
      Built 2026-11-11 on `feat/look-and-feel`, uncommitted; the last box (owner approval) is open:
      - [x] **Checkbox** (`OSCheckbox`): circle, 24dp (token `checkboxSize`), 1.5dp ring; completing draws the tick,
            fills with the spring (motion site 1) and sends one ring outward; reduced motion shows the end state.
      - [x] **Task row** (`TaskRow`): no priority bar and no always-on star. Priority is a mark in front of the title,
            `!` medium, `!!` high, `!!!` critical (`osPriorityMark`, low shows none); a star shows only on starred tasks
            (starring stays in the actions sheet); title 16sp (`taskTitle`, size token `md` 14 to 16, so it also grows on the
            project board, Pomodoro and timeline); the second line is drawn only when there is something to show, the date is
            red when overdue, tags are their shape plus name (first two, then "+n"); a hairline starts under the title.
            Swipe and TalkBack actions are unchanged.
      - [x] **Chips** (`OSChip`, new `OSTagChip`): pills on a new `surfaceChip` colour, no outline unless selected or
            tinted; tag chips show the shape. **Buttons** (`OSButton`, `OSIconButton`): pills, Secondary on the chip
            surface, Danger text picked by contrast (`os11ReadableOn`), Ghost uses `accentText`; the two dialogs' Cancel
            buttons were Primary and are now Secondary.
      - [x] **Sheets and dialogs**: corner radius 28dp (new token `radius.sheet`), quieter drag handle. **Text field**: radius 12.
            **Empty state**: title in the display face. New **`OSProjectGlyph`**: a project's progress as a rounded square.
      - [x] Contrast: the new `ThemeContrastTest` cases found that the dark critical mark (4.24:1 on a raised surface) and,
            by arithmetic, the light high mark on a selected row would fail; dark danger, high and critical and light high
            were adjusted (dark `#FF6159` and `#FF5C7A`, light `#BE2417`).
      - [x] Checks: 387 app tests, only the known `MigrationTest` fails (new: `PriorityMarkTest`, 4 contrast cases);
            Konsist passes; Detekt at the 14 old issues, none new (an earlier run showed 13 only because the formatter had
            rewritten the old `TrackedWriter.kt`, which has a missing final newline); Spotless only the 3 old files.
            The gallery gained tag chips, priority marks, project glyphs and task rows in every state; rendered in both
            themes (before and after pictures sent to the owner). On the phone (perf copy) the four tab screens were
            checked in Light and Dark, completing and un-completing a task worked, no crash from OS11. Warm scroll is
            unchanged (My Day p99 10, 16, 12 ms before and 10, 15, 12 after; Inbox 13, 12, 13 before and 12, 11, 12 after;
            same phone, idle, both compiled to speed-profile).
      - Not in D4, moved on purpose: the quick-add redesign (keyboard-docked row, `@ / #` chips, Return opens the next row)
        and the Inbox routing chips are behaviour changes, so they go to D6 (operation efficiency); area colours need area
        data, the Browse grid, the top and bottom bars and the task details field list belong to D5 (screens).
      - [x] The owner approved the gallery (2026-11-12).
- [x] **D5 Layout, screen by screen.** In the owner's priority order: spacing, hierarchy, what is shown on a task row,
      sheet layouts, empty and loading states, landscape and small screens. Before and after screenshots for each.
      *Done when:* every screen has been looked at and the owner has signed off each batch.
      Owner rule (2026-11-11): every screen must look like its board on the design canvas, light and dark. Boards:
      My Day, Inbox, Adding a task, Task details, Planned, Browse, Project, Fresh start.
      Batch 1, built 2026-11-11 on `feat/look-and-feel`, uncommitted; the last box (owner approval) is open:
      - [x] **App chrome, on every screen:** bottom bar on the page colour with a hairline on top and the boards' outline
            icons (`OSIcons`: sun, tray, calendar, bullets), labels 12sp medium; round add button, 56dp, flat, 20dp from
            the edge. A screen that draws its own header gets no shell top bar (Browse now; the other tabs keep the old
            top bar until their batch). The profile menu opens from the screen's own profile button.
      - [x] **Browse** (board "Browse, areas as rooms"): search field and profile at the top; the six smart lists as one
            panel of tiles (Important, Anytime, Someday, Waiting for, All tasks, Completed; My Day, Inbox and Planned are
            tabs); "Areas" with each area as a coloured room (tinted header, "n open", projects with a progress square
            and their open count); the progress comes from done tasks over all tasks of the project. Area colours are
            handed out in order from the new `areaColors`; stored area colours are not used (none could be set).
      - [x] **Task details sheet** (board "Task details, with OS11 character"): where the task lives and Done on top, the
            title in the display face with the circle, notes as a line under it (the formatting toolbar shows while
            the field is focused), then a field list: When, Reminder, Repeat, Priority, Tags, Goal; then Subtasks with
            an inline add, then Attachments. Every control it had is still there (date picker, clear date, reminders
            with delete and the three quick adds, repeat picker and clear, priority, tags, goal, subtasks, files and
            links). The sheet sits on the page colour and stops short of the top so the page shows above it.
      - [x] New tokens: `surfaceGroup`, `surfaceCard`, `surfaceField`, `hairline`, `areaColors`; type styles
            `largeTitle`, `sheetTitle`, `sectionTitle`, `tileNumber`, `cardTitle`, `bodyLarge`, `label`, `rowMeta`, `tab`,
            `description`; dark chip colour set to the board's; light secondary text 2 levels darker so it passes 4.5:1 on
            the search field.
      - [x] Checks: 396 app tests, only the known `MigrationTest` fails (new: `TaskDetailFormatTest`, two contrast
            tests; `TaskInteractionContentTest` updated for the new sheet text); Konsist passes; Detekt at the 14 old
            issues after splitting the new screens into smaller files; Spotless only the 3 old files. Looked at on the
            phone (perf copy) in Light and Dark: Browse, the task sheet with notes, reminders, subtasks, keyboard up.
      - Differences from the boards, on purpose (the boards do not show these, and no path may be removed): Browse also
        has "+ Area", Tags (Manage, + Tag) and a "More" card (Dashboard, Day Plan, Goals, Pomodoro) under the rooms; the
        task sheet changes Priority by tapping the row, which opens the choices (the board only shows the value), and a
        tag is removed in the tag picker (no x on each tag); Attachments sit under the subtasks.
      - [x] The owner approved batch 1 (2026-11-12: "I approve of whatever that is completed in the D5").
      Batch 2, My Day, built 2026-11-11 on `feat/look-and-feel`, uncommitted (board "My Day with OS11 character"):
      - [x] Search and profile icons, the large "Today", the date and "n left" under it, no shell top bar (the bell is
            only in the profile menu now), open tasks, then "Show n completed" which reveals the done ones. New shared
            `OSScreenActions`, `OSLargeTitle`, `OSInlineAddRow` (also used for subtasks in the task sheet).
      - [x] Task row (all screens): ring and first line aligned at the top, date then subtasks then project joined with
            a dot, overdue date in the board's red (`textOverdue`), hairline in the board's line colour, tags as shape
            plus name 8dp apart; dates read "Yesterday", "Mon 16 Nov" or the time for today (`rowDueLabel`), not
            "2026-11-05"; the `!!` mark is the board's orange (`priorityMarkHigh`).
      - [x] Kept but moved out of the board's way: the "Add task to My Day" field is the last row of the list (the
            plus in the ring's place), and Suggestions is one quiet line after it that opens the list. The progress bar
            is gone (the board has none; "n left" says it). The Day Plan icon is gone from My Day: Day Plan is reached
            from Browse > More, which also keeps My Day free of timeline-like parts as the owner asked.
      - [x] Checks: tests pass except the known `MigrationTest` (new: `MyDayFormatTest`, due-label tests, overdue and
            mark contrast); Detekt at the 14 old issues; Spotless only the 3 old files. `DashboardPerformanceTest` failed
            once while a build ran beside it and passes alone. Phone (perf copy): My Day looked at in dark and light, top
            and end of the list, "Show 2 completed" opens and hides the done tasks.
      - [x] The owner approved My Day (2026-11-12).
      Batch 3, Inbox, built 2026-11-11 on `feat/look-and-feel`, uncommitted (board "Inbox with OS11 character"):
      - [x] Search and profile icons, the large "Inbox", "n to sort" with the count in the strong colour, the top task on
            a quiet card (accent ring, "Captured 2h ago", four chips: Today, Anytime, Someday, Project), the other tasks
            with the same row as My Day ("Note attached" is text now), "New task" as the last row, no shell top bar.
      - [x] The chips do what their names say: Today sets the due date to today and adds the task to My Day (so it
            leaves the Inbox); Anytime and Someday move it to that bucket; Project opens the Move to picker. The card
            then shows the next task. `scheduleForToday` is new in `TaskViewModel`.
      - [x] Kept but moved: Select and Sort are quiet buttons on the "n to sort" line (they were icons in the old
            header); the add field is the "New task" row; drag to reorder, the bulk bar, swipes and TalkBack actions are
            unchanged. `ReorderableTaskList` gained an optional header and footer.
      - [x] Checks: 407 app tests, only the known `MigrationTest` fails (new: `InboxFormatTest`); Detekt at the 14 old
            issues after moving the empty state and the reorder step out of `ReorderableTaskList`; Spotless only the
            3 old files. The timing tests (`TrackedWriterTimingTest`, `DashboardPerformanceTest`) fail only when a build
            runs beside them.
      - [x] Phone (perf copy), dark and light: the screen matches the board; Project opens the picker; Today took the top
            task out of the Inbox (190 to 189), it shows on My Day, and the card moved on with an Undo snackbar; the end
            of the list shows "New task"; Select shows the bulk bar; Sort opens the sheet. Not tried: the Anytime and
            Someday chips.
      - [x] Found on the phone and fixed: in selection mode the round add button covered the bulk bar's last action
            (Trash). The shell now has a flag (`LocalAddButtonHidden`) and the Inbox hides the button while selecting.
            Built and tested, not yet looked at on the phone (the phone went to its screen saver).
      - Differences from the board, on purpose: the drag handle at the end of each row stays (reordering needs a visible
        handle, and the board has none); Select and Sort sit on the subtitle line. Found, not changed: the Inbox query
        still lists tasks that were moved to Anytime or Someday (it only excludes tasks with an area, a project, a
        parent or a date), so after Anytime or Someday the task stays in the list as a plain row; the card skips it and
        "n to sort" does not count it. Also: the Move to sheet runs under the status bar like the other sheets did
        before batch 1 (matched in a later batch).
      - [x] The owner approved the Inbox (2026-11-12).
      Batch 4, Planned, built 2026-11-11 on `feat/look-and-feel`, uncommitted (board "Planned with OS11 character"):
      - [x] Search and profile icons, the large "Planned", "n tasks this week" (count in the strong colour), the week as
            seven days (short weekday, number in a 36dp circle, up to three marks under it: one per area, red for a past
            day with unfinished tasks; today is the filled circle), then Overdue (red label), Today (accent label with
            the date), Tomorrow and Upcoming (quiet labels), no shell top bar. New `WeekDayStrip` and `DayMarker`; the
            old `WeekStrip` stays for the Project calendar view until the Project batch.
      - [x] Rows on Planned show the area's colour as a small square before the project or area name
            (`TaskRow(showAreaColor = true)`, `TaskUiModel.areaColorIndex`, same area order and colours as Browse).
      - [x] Kept but moved: week arrows and "Show All" are quiet controls on the "n tasks this week" line (the old strip
            had a month header with arrows); the add field is the last row ("New task for Wed 11 Nov"); picking a day
            shows that day's tasks under one label. Pure rules are in `PlannedLogic` (tested).
      - [x] Checks: 414 app tests, only the known `MigrationTest` fails (new: `PlannedLogicTest`); Detekt at one fewer
            than the 14 old issues (the Planned section builder's long parameter list is gone, and the task row's meta line
            was split so it adds none); Spotless only the 3 old files.
      - [x] Phone (perf copy), dark and light: the week strip with marks, the red Overdue label, the Today label with
            the date, area squares, picking a day (rows under one label, "Show All"), the week arrows ("week of 16 Nov"),
            and the add row at the end all look right. Small thing left as is: with a day picked, each row still says
            "Tomorrow" (the label above already names the day).
      - [x] The owner approved Planned (2026-11-12).
      Batch 5, Project, built 2026-11-11 on `feat/look-and-feel`, uncommitted (board "Project with OS11 character"):
      - [x] A back chevron and a "more" button on top; the project's card tinted by its area's colour (area name with its
            square, the progress glyph beside the name in the display face, the description, a progress bar and "3 of 8");
            sections under label pills with their open count; rows without the project's name (the card says it once);
            "Waiting on Sam" as a pill under the task (all screens); "Show n completed" brings the done tasks back into
            their sections; "New task" and a quiet "+ Add Section" at the end. No shell top bar.
      - [x] Kept but moved (the board shows none of these): the five views (List, Board, Timeline, Calendar, Table) are in
            the "more" menu with the current one ticked, instead of a row of chips; the status chip (Active, On hold,
            Completed, Archived) sits at the end of the card's first line; a section's add, rename, move and delete are
            in a "..." menu next to its count, and tapping the label folds it; the old progress ring is gone (the card
            has the bar). Board, Timeline and Calendar views get a slim title with "3 of 8" instead of the card; the
            Board view has a "New task" row under it. The Calendar view still uses the older week strip with arrows.
      - [x] Checks: 414 app tests, only the known `MigrationTest` fails; Detekt at one fewer than the 14 old issues
            (parameter-bundle classes are marked like the old list was); Spotless only the 3 old files.
      - [x] Phone (perf copy), dark and light: the card, glyph, progress bar and status chip, label pills with counts,
            the "more" menu (views ticked, then the actions), the status menu, a section's menu, "Show 9 completed" and
            "Hide completed", "New task" and "+ Add Section" at the end, and the Board, Calendar and Timeline views under
            the new slim title all work. Inside the Board, Timeline and Calendar views the content keeps its older look
            (there is no board for them). Not seen: a project with a description or a task someone is waited on.
      - [x] The owner approved Project (2026-11-12).
      Batch 6, Adding a task (the quick-add redesign, D6's first item), built 2026-11-12 on `feat/look-and-feel`,
      uncommitted (board "Adding a task with OS11 character"):
      - [x] The "Quick Add" sheet with its title and close button is gone. Add Task is a panel docked above the keyboard
            (a dialog with a light dim, so the screen stays visible): Done at the top, the new row with an accent ring and
            the keyboard already up, the words the parser understood coloured as you type (a date in the accent, a
            project in its area's colour, a tag on a quiet chip), small pills under the row for what it found (date as
            "Thu 12 Nov, 5:00 PM", project with its area, tags with their shape, priority, repeat, pomodoros; each has a
            small x to take that word out), one bar above the keyboard with @ Area, / Project, # Tag, the date, the
            priority and the microphone. The keyboard's Done key and a round save button save the task and keep the row
            open for the next one.
      - [x] How the chips work: @, / and # type the sign and the bar then shows the matching names (tap one to finish the
            word); the date chip opens the date picker and types the chosen date (and time) into the row, which the
            parser already reads; the priority chip offers Low, Medium, High, Critical and types `!high` and so on.
            Nothing about parsing changed. `QuickAddViewModel` now also gives the project's area and the tag colours for
            the pills (`QuickAddFormat` has the date text and is tested).
      - [x] Checks: 420 app tests, only the known `MigrationTest` fails (new: `QuickAddFormatTest`); Detekt at one fewer
            than the 14 old issues; Spotless only `DriverTransactionTest` and `TrackedWriter` (old) plus the formatting
            of `QuickAddViewModel`, which this batch changes on purpose.
      - [x] Phone (perf copy), light and dark: the panel opens from the round add button with the keyboard up; typed
            /project and #tag words are coloured and get pills with an x; the # chip types the sign and the bar then shows
            the tag names (tapping one finishes the word); the date chip opens the date picker and types the chosen date
            (a pill reads "Fri 13 Nov"); the round save button saves, empties the row and shows 'Added "Call Dana"';
            Done at the top closes. A typed time showed as "17:00" because this phone uses a 24-hour clock. Not tried:
            @ Area, the / chip, the ! menu, the microphone (typing through the test tool dropped letters, so longer
            sentences were not tried). The date chip puts the date in as 2026-11-13, which the parser reads; the pill
            shows it as a friendly date.
      - Differences from the board, on purpose: the board shows the page behind with the new row inside the list; here the
        row is in a panel above the keyboard, with the page dimmed lightly behind it, because the panel works from every
        screen (the round add button, search, the home-screen widget). The board's accent "save and add another" key is
        the keyboard's own Done key, which Android does not let an app recolour, so the same action is also the round
        button at the end of the row.
      - [x] The owner approved Adding a task (2026-11-12).
      Batch 7, the header of the list screens, started 2026-11-12 on `feat/look-and-feel`, uncommitted (the owner said
      he likes the My Day, Inbox and Planned header and not the old bar of name, search, bell and profile):
      - [x] Someday, Anytime, Waiting For (`BucketTasksScreen`), Important, All Tasks, Completed, an area, a tag, Tag
            Manager and Trash now draw the same header as My Day: search and the profile menu on top (a back chevron at
            the start, an area's "more" menu before search), then the large title with a quiet line under it ("12 tasks",
            "3 of 8 done", "No items"). The shell's old top bar (title, search, bell, profile) is no longer drawn for them
            (`HEADER_OWNERS` in `OS11AppShell`). The bell is in the profile menu, as on the other screens. New:
            `OSListHeader` and `countText` (tested in `OSListHeaderTest`); `OSScreenActions` gained `onBack` and `extra`.
      - [x] Phone (perf copy), light and dark: Someday, Waiting For, Important, Completed, an area and Trash show the My Day
            header (back chevron, the area's "..." menu, search, profile, large title, "n tasks" or "n items"). Not looked at:
            Anytime, All Tasks, a tag and Tag Manager (same code), and the area's "..." menu.
      - [ ] Still on the old bar (no board and no word from the owner yet): Goals and Goal detail (board drawn, see below),
            Dashboard, Settings and its pages, Pomodoro, Day Plan, Search, Notification Center, Component Gallery.
      Goals board drawn 2026-11-12 (canvas "Goals, with OS11 character", file `Charm-Goals.dc.html`); the owner said "Build
      it as drawn" and batch 8 built it the same day on `feat/look-and-feel`, uncommitted:
      - [x] Header like My Day, with "+ New goal" at the end of the quiet line; one card per goal (progress ring with the
            percent, title, area, quarter and rhythm, a state pill such as "Check-in due" or "Behind pace", one segment per
            key result, a Check in button that is accent when a check-in is due), a paused goal dimmed without a button,
            "Show 2 completed" and "Show 1 archived" at the end.
      - [x] Built: `GoalsScreen` (header with "+ New goal" at the end of the quiet line, grouped background, cards, the
            "Show n completed" and "Show n archived" lines) and `GoalCard` (ring with the percent in the area's colour, a pill for
            the one state that needs attention, one `OSProgressBar` per key result, Check in as `OSButton`: accent when due,
            quiet otherwise; a paused or archived goal is dimmed and has no bars or button). `GoalFormat` gained
            `goalsSubtitle`, `goalMeta`, `stateTone` (tested in `GoalFormatTest`). The shell draws no top bar for Goals
            (`HEADER_OWNERS`). Goal detail, its sheets and the check-in sheet are unchanged.
      - Differences from the board, on purpose: the Check in button is 48dp high (the app's smallest touch target), not 44; the
        "..." button is a 48dp touch target at the same place; with no area the ring is the accent colour and the meta line
        starts with the period; with no key results the card has no bars and no Check in button, as before.
      - [x] Phone (perf copy), light and dark: the header, the cards, the "Behind pace" and "Paused" pills, the ring in
            the area or accent colour, bars and Check in for a goal with key results, the dimmed paused card, "Show 1 completed"
            and the options sheet all match the board. Found and fixed: a completed goal still showed its old "Behind pace"
            pill (now only active and paused goals show a pill); the fixed build is NOT yet looked at on the phone (it went
            off the cable). Not seen: a "Check-in due" or red pill (no such data on the perf copy), an area-coloured ring
            (the two test goals have no area).
      - Seen on the phone, not part of this work: the Browse tab does not go to the Browse list when Goals or Trash (opened
        from the profile menu, so no tab is lit) is on top; it restores the pushed screens it saved (`restoreState` in the
        shell). Left as it was; a candidate for D6.
      - [x] The owner approved the built Goals screen (2026-11-12).
      Batch 9, the Fresh start sheet (the midnight prompt about yesterday's open tasks), started 2026-11-12 on
      `feat/look-and-feel`, uncommitted; the owner said "Fresh start sheet":
      - [x] `FreshStartSheet` replaces `RolloverSheet` (board "Fresh start"): a small sun dot and "Wed 11 Nov · a new day", the large
            "Fresh start", "2 tasks from yesterday are still open.", the open tasks in a grouped card with an empty ring each
            (the list scrolls inside the sheet after about 5 rows), then three buttons: accent "Keep both for today" ("Keep it for
            today" for one, "Keep all n for today" for more), quiet "Send back to backlog", and plain "Decide later". The sheet
            is the shared `OSSheet` (surface, handle, radius and scrim as on the boards). What the buttons do is unchanged: keep
            and backlog call `handleRollover`, "Decide later" and swiping the sheet away call `dismissRollover`. New token `sun`
            (decorative); new text in `MyDayFormat` (`freshStartDateLine`, `staleCountLine`, `keepLabel`, tested).
      - Differences from the board, on purpose: the sheet is as tall as its content, not a fixed 540dp; the rings are not
        tappable (as on the board).
      - [x] Phone (perf copy), dark and light: the sheet matches the board (sun dot and date, title, count line, the grouped
            card with rings, the three buttons); "Decide later" closes it. Seen with a temporary preview that showed the sheet
            with two made-up titles (removed again), because the perf copy has no open task from a past My Day and nothing
            in the app can make one. Not seen: the real data path (keep for today, backlog) and a long list scrolling.
      - [x] The owner approved the Fresh start sheet (2026-11-12).
      Boards for the screens that had none, drawn 2026-11-12 (canvas section "3. Screens that had no board", files
      `Charm-Settings`, `Charm-Appearance`, `Charm-Notifications`, `Charm-Search`, `Charm-GoalDetail`, `Charm-Dashboard`,
      `Charm-Pomodoro`, `Charm-DayPlan`; the owner chose "Screens with no board"). Nothing of them is built yet:
      - [x] Drawn, each in light and dark, from what the screens show today (no new features): Settings (the nine rows in three
            groups, with icons), Appearance (also the pattern for the other settings pages), Notification Center (unread
            dot, type icon, timestamp, dismiss, "Mark all read", "Clear all"), Search (before typing: recent searches and
            quick navigation; results: Actions and Tasks with the match in accent), Goal details (title, ring, state, notes,
            Check in, key results with one expanded), Dashboard (four tiles, progress, priority, trend, heatmap), Pomodoro
            (large ring, three controls, cycle dots, linked task, today's numbers), Day Plan (timeline with blocks in area
            colours, unscheduled tasks, Add to Plan).
      - Choices to confirm: all of them take the My Day header (back chevron where the screen is pushed); the round add
        button is hidden on Pomodoro, Day Plan and Search; the match is shown in the accent colour in Search results.
      Batch 10, those eight boards built 2026-11-12 on `feat/look-and-feel`, uncommitted (the owner said "Build all as drawn"):
      - [x] Settings (nine rows in three groups, accent icon chips, quiet lines, chevrons), the settings pages (Appearance,
            Notifications, Modules, Data, Privacy, About, Reminder Reliability: My Day header with back chevron, grouped
            background, cards without outlines; the bodies keep their controls), Notification Center (grouped card of rows,
            unread dot, tinted icon per kind, "n new" with "Mark all read" and "Clear all"), Search (back chevron and field,
            recent searches as rows, quick navigation chips, Actions and Tasks as grouped cards, the match in accent bold; new
            `SearchHighlight` tested), Goal details (title in the display face, large ring, state, notes, Check in, key results as
            cards), Dashboard (My Day header with the CSV export beside search, number tiles, cards on the grouped background),
            Pomodoro (header with focus-mode and settings buttons, round controls, small cycle dots, tiles), Day Plan (header
            with date and count, blocks in the accent tint).
      - [x] New icons in `OSIcons` (Bell, Palette, Database, Lock, Info, Tag, Battery, Trash, Edit, Check, Target, Gear, Link,
            Reset, Skip, Pause, Play, ArrowRight); `OSScreenHeader` gained a public `OSActionButton`; the shell lists these
            screens in `HEADER_OWNERS` and hides the round add button on the settings pages, Pomodoro, Day Plan, Search and
            Goal details (`hidesAddButton`).
      - Differences from the boards, on purpose: Dashboard keeps its date-range chips and has a back chevron; Pomodoro keeps
        the Focus / Break / Long pills and its round buttons keep their old accessibility names; Day Plan keeps its draggable
        timeline and docked list, and its blocks are accent tinted (area colours would need the areas loaded there); the
        settings pages' bodies are not redrawn; Goal details keeps its Edit and Delete buttons.
      - [x] Compiled and tested 2026-11-12: 435 app tests, only the known `MigrationTest` and one timing test fail; Detekt 12
            (the old count).
      - [x] Phone (perf copy): in light Settings, Appearance, Notification Center, Search (before typing and with results),
            Goal details, Dashboard, Pomodoro and Day Plan; in dark Settings, Appearance, Notification Center, Pomodoro and
            Dashboard. All match their boards. Found and fixed: on Goal details the quiet Check in button nearly vanished on
            the grouped page (now on a card), and the title sat 4dp too far left. Not seen: Day Plan blocks (no scheduled tasks
            on the perf copy), Search and Goal details in dark, a key result expanded, a Check-in due state.
      - [x] The owner approved the built screens (2026-11-12). Not drawn: the other settings pages, the Pomodoro
            timer settings sheet, the Day Plan start-time and duration sheet, Onboarding, Focus mode.
      Batch 11, the rest of D5 (the owner said "complete whatever is remaining in the D5"), 2026-11-12 on `feat/look-and-feel`,
      uncommitted:
      - [x] The old "add a task" field and plus button under the headers of Someday, Anytime, Waiting For, Important, All Tasks,
            an area and a tag are now the quiet inline add row (`OSInlineAddRow`) used on My Day; what they add is unchanged.
      - [x] Day Plan blocks take their area's colour (tint and a 4dp bar), with the priority mark in front of the title, as on the
            board; `DayPlanViewModel` now also reads areas and projects (`DayPlanBlock.areaColorIndex`, via
            `PlannedLogic.areaIndex`).
      - [x] Dashboard: the priority bar and legend use the board colours (critical red, high orange, medium amber, low accent)
            and the legend wraps; Onboarding cards and the Focus mode ring track use the card and track tokens.
      - [x] The bodies of the settings pages keep their controls: they have the new header, the grouped background and cards
            without outlines, which is the Appearance pattern. The small sheets (Pomodoro settings, Day Plan block sheet,
            goal sheets) already use the shared rounded sheet and display-face titles, so no separate boards were drawn.
      - [x] Focus mode: Skip had a refresh icon, Pause a cross and Reset the same refresh icon; they now use the outline Skip,
            Pause, Play, Reset and Check icons, as on Pomodoro, with reset on the left and skip on the right.
      - [x] Phone (perf copy, dark): the add row on Waiting For, an area and Important; the Dashboard's wrapping legend and
            colours; Day Plan with three scheduled tasks (blocks in the area colours, "3 scheduled"); Onboarding; Focus mode.
            All look right. Not seen: these in light, the add rows adding a task (unchanged code), Onboarding's other two steps.
      - [x] The owner approved everything done in D5 so far, batch 11 included (2026-11-12).
      - [x] Last D5 checks on the phone (perf copy, 2026-11-12): batch 11 in light (Important, area, Waiting For, Dashboard, Day
            Plan, Focus mode); Search with results and with a query that matches nothing, in dark; Goal details with a key result
            opened, in dark; Onboarding steps 2 and 3; the empty Notification Center; My Day, a task's sheet and Add Task in
            landscape; My Day, Settings and Appearance at 320dp wide (display size 880x1958, then reset); My Day, Settings and
            Appearance at the Extra font size (then back to Medium). Everything fit; nothing was cut off.
      - [x] Found and fixed in that pass: the large title took a third of the height in landscape (it is now 28sp when the screen
            is under 480dp high, `OSLargeTitle`); the opened key result's "WORK" and "HISTORY" labels were upper case (now
            "Work", "Supporting work", "History"); Edit and Delete under a key result are plain coloured words, not buttons;
            Onboarding's unselected cards have no outline.
      - [x] Not seen: a goal that is due for a check-in (it appears only after the check-in period has passed, so it cannot be made
            today). The "Waiting on" field on Waiting For stays a bordered text field on purpose (a form field, not a list row).
      - [x] D5 is complete.
      - D5 is complete as far as screens go; what remains of Phase 4B is D6 and D7.
- [x] **D6 Operation efficiency.** (The owner signed it off on 2026-11-12.) First count the taps for the everyday operations as they are now (add a task, complete,
      set a date, move to a project, set a repeat, add a reminder, start a Pomodoro, find a task); then remove steps
      where it is cheap (fewer taps, better defaults, a shortcut on the row) without removing any path.
      *Done when:* the table of tap counts exists with before and after, and each reduced operation was tried on the
      phone. Every gesture still has a button path (SYSTEM.md).
      D6 started 2026-11-12 on `feat/look-and-feel` (the owner said "now lets move D6"), uncommitted. Counting rule: a tap, swipe
      or key press is one; typing and the keyboard opening are not; every count starts on the open My Day screen. Counts read
      from the code first; the Verified column is filled when each was tried on the phone.
      | Operation | Before | After | Verified on phone |
      |---|---|---|---|
      | Add a task (title only), inline row on My Day: tap the field, Done key | 2 (when the row is on screen; it is the last row, so a long list also needs scrolling: one swipe on the perf list) | 2 | yes: on Waiting For (row visible) 2 taps; on My Day one swipe then 2 taps, the count went up by one |
      | Add a task, round add button: button, save button or Done key (one more to close the panel when leaving) | 2 | 2 | yes: "Added" shown after 2 |
      | Complete a task: tap the circle | 1 | 1 | yes: "40 left" became "39 left" |
      | Set a task's date to today from its row: swipe left, Today, Done | 3 | 2 | yes: before 3 (the sheet stayed open after Today), after 2 |
      | Same from the task sheet: tap the row, When, Today, Done | 4 | 3 | yes: after 3 |
      | Move to a project: long-press, Move to, pick | 3 | 3 | yes |
      | Set a repeat (task has a date): tap the row, Repeat, "Every day" | 3 | 3 | yes |
      | Add a reminder: tap the row, "+ In 1 hour" (visible without scrolling) | 2 | 2 | yes: "Thu 12 Nov, 12:59 pm" added |
      | Start a Pomodoro on a task (the timer starts): long-press, Start Pomodoro focus | 2 | 2 | yes: "Focusing 24:52" |
      | Add a task to My Day from another list: long-press, Add to My Day | 2 | 2 | yes: count went 39 to 40 |
      | Find a task: Search icon, tap the field, tap the result | 3 | 2 | yes: keyboard up after the first tap, typing worked |
      | Go to a tab's list from Goals, Trash, a project or a settings page (opened on that tab) | 2 to 5: the tab tap left you on the screen, then back presses | 1 | yes: before the Browse tab stayed on Goals, after it showed the list |
      Reductions made (no path removed):
      - [x] Date picker ("Set When"): Today, Tomorrow and Next Week set that date and close in one tap, keeping a time already
            chosen; the calendar still lets you pick a day, give it a time, then confirm with Done; Someday and Clear Date are
            unchanged. The same sheet is used by the task sheet, the row swipe, Inbox bulk date, Add Task and goal dates.
      - [x] Search: opening it puts the cursor in the field and brings up the keyboard (the field was not focused).
      - [x] Tabs: from a screen that is not a tab list, a tab tap shows that tab's list (`showsTab`, tested in `ShellTabsTest`);
            from a tab's own list the tabs still keep their place.
      - Left as they are because they already take the fewest steps: complete, add, repeat, reminder, Pomodoro, My Day. "Move to"
        is three taps and needs the list of places; a shortcut would add a way, not remove steps.
      - [x] Checks: 438 app tests, only the known `MigrationTest` fails; Detekt 12 (old).
      - [x] Phone (perf copy): each reduced operation tried before (build d5f) and after (build d6); the unchanged ones tried once.
            The inline add row was tried again afterwards, on Waiting For and on My Day.
- [x] **D7 Close the phase.** (The owner approved Gate 4B on 2026-11-12.) Re-measure with `tools/perf/measure.sh` against the Phase 3 numbers; update
      `ANDROID_VS_DESKTOP.md`; walk `DONE.md` for each changed component.
      *Done when:* the numbers are not worse, accessibility checks (contrast, touch targets 48 dp, screen reader labels)
      were repeated on the changed screens, and the owner agrees.
      D7 started 2026-11-12 on `feat/look-and-feel` (the owner said "now work on D7"), uncommitted.
      - [x] Contrast: `ThemeContrastTest` has a new case for the goal pills, notification icons and Day Plan blocks (text and
            icons against their tinted backgrounds, all six accents, light and dark); it passes.
      - [x] Touch targets and labels, scanned on the phone (perf copy) with `uiautomator dump`: every clickable or checkable
            node under 48 dp (126 px at 420 dpi) or without text or a description, on the four tabs, a project, an area, the task
            sheet, Add Task, the profile menu, Goals, Goal details, Settings, Appearance, Notifications, Dashboard, Pomodoro,
            Search, Day Plan, Waiting For, Important, Tag Manager, Trash, Focus mode and Onboarding.
      - [x] Fixed after the scan: the task check circles had no name (now "Mark <task> done" / "not done", "Select <task>" in
            selection mode, `CheckDescriptions.kt`) in task rows, Search, Day Plan's unscheduled list, Inbox, the Project board,
            milestones, tag picker and the task sheet; header buttons were 44 dp high (now 48, `ActionsRowHeight`); the inline
            add row's plus was 24 dp high (48); Planned's week arrows 40x32 (48x48); Browse room headers 46 (48); Inbox routing
            chips, Add Task bar chips, project section name chips and menus, the reminder suggestion pills, "+ Tag" and Day
            Plan's "Select All" now have a 48 dp target around the same-looking pill (the pill keeps its drawn size); the task
            sheet's title row and subtask rows are 48 dp; the Appearance accent swatches are 48 dp and named; the Focus mode
            "Keep screen on" switch has a name.
      - [x] Checks after the fixes: 439 app tests, the known `MigrationTest` fails and `TrackedWriteBenchmarkTest` (a timing test)
            failed once while the computer was busy building and passed alone; Detekt 12 (old).
      - [x] Re-scan on the phone with the final accessibility build (d7): My Day, Inbox, Planned, Browse, the task sheet, Add
            Task, Search, the profile menu, Goals, Goal details, Dashboard, Pomodoro, Trash, Tag Manager, Notification
            Center, Settings and its six pages, Waiting For, Important, Anytime, Someday, All tasks, Completed, an area, a
            project and Day Plan: no control under 48 dp and none without a name, except rows cut off by the tab bar or the
            Add button (their visible slice is what the scan sees).
      - [x] Found on the phone during that scan, a D6 bug: after "Goals, then Inbox (or Browse), then My Day" the My Day tab
            did nothing (it showed Inbox/Browse again). Cause: the D6 tab rule dropped the screens above My Day inside the
            same `navigate` call (`saveState = false`, `restoreState = false`), which left a saved stack that the next tap on
            My Day restored. Fix: `openTab` in `OS11AppShell.kt` first pops to My Day when the tap comes from a screen that
            is not a tab list, then does the usual save/restore navigate. `ShellTabNavigationTest` runs real
            `NavHostController` sequences (the bug, the D6 case "Browse, Goals, Browse tab", tabs one after another, back);
            the old rule fails two of them, the new one passes all.
      - [x] Tab fix tried on the phone (build d7b): "Goals, Inbox, My Day", "Goals, Browse, My Day", "Browse, Inbox, Planned,
            My Day" and "Browse, Goals, Browse tab" all end on the right screen; system Back from Browse goes to My Day.
      - [x] 200% font (system font size at its largest, then put back to 1.0): My Day, Inbox, Planned, Browse, the task sheet,
            Add Task, Goals, Settings, Appearance, Dashboard and Pomodoro. Everything wraps and nothing is cut off, except
            four places that were not good and are fixed: the task sheet's labels ("Reminder", "Priority") broke mid-word, so
            at a system text size of 1.5x or more the label sits above its value; Browse's six smart-list tiles showed
            "Import...", "Some...", so they go two across at 1.5x or more; the segmented controls (Appearance font size and
            density, Goal sheets, Dashboard) broke "Medium" and "Comfortable" in two, so they stack one under another at 1.5x
            or more; Pomodoro's Focus / Break / Long switcher broke "Long 15m" into three lines, so it is a flow row.
      - [x] The four fixes above tried on the phone at 200% (build d7c): task sheet, Browse, Appearance and Pomodoro now
            wrap cleanly. Not looked at at 200%: Trash, Tag Manager, Notification Center, Search, Day Plan, Focus mode,
            Onboarding, a project, an area, Goal details and the lower part of the task sheet (the earlier D5 pass looked at
            most of these at the app's own Extra size, not at the system's 200%). System font size put back to 1.0.
      - [x] Speed, final build d7c, `tools/perf/measure.sh` plus alternating installs on the same phone (table in
            `PERFORMANCE.md`): cold start median 319 ms (306 to 335, 7 runs); against the build before the visual work in the
            same session 331 and 326 ms before, 311 and 341 ms now (11 runs each); warm scroll 90th percentile 10 to 11 ms
            both before and now, 99th 14 to 17 ms both; idle frames 0; tab switch 202 to 204 frames; no crash. The phone
            itself is about 60 ms slower today than on 2026-11-11 for the same D2 build, so the Phase 2 and 3 absolute numbers
            (247 ms, 8 to 9 ms) are not reproducible and are not claimed. The measure script's swipe now starts at y=800: the
            header is 4 dp taller and the old y=500 landed on it in Inbox.
      - [x] `DONE.md` walked for the components D7 changed (the header action buttons, `OSInlineAddRow`, `OSSegmented`, the
            task row and its check circle, the Add Task and Inbox chips, the task sheet, Browse tiles, Pomodoro's switcher,
            the shell tab rule). Ticked: touch targets and names (31 screens re-scanned on the final build); layout at 200% (11 screens, 4
            fixed); empty metadata renders nothing; priority mark; no new animation, no new permission or dependency,
            nothing on the start-up path; no network; Konsist passes; UTILITIES.md, ANDROID_VS_DESKTOP.md and the changelog
            updated; tests written (`ShellTabNavigationTest`, the contrast case). Not ticked, with the reason:
            - "No hardcoded dp": screens carry the board's literal dp values (as all of D5 does) and the new 48 dp targets are
              literals too; `layout.minTouchTarget` exists and a sweep could move them onto it (a clean-up, not done here).
            - "TalkBack reads in a sensible order and every gesture has a custom action": the names were checked with
              `uiautomator`, not with TalkBack itself; the rows' custom actions are unchanged.
            - "State survives a font scale change": the app was restarted after the change, not changed live.
            - "Checked against the component gallery": the debug-only gallery was not re-rendered after the segmented control
              and the new targets.
            - "The full `./gradlew check` is green": `MigrationTest` still fails (old), Detekt shows its 12 old issues, and
              Spotless still flags old files.
      - [x] The formatter (`spotlessApply`) also added the missing last newline to `TrackedWriter.kt`; its other old rewrite
            (`DriverTransactionTest`, androidTest) was put back.
      - [x] The owner agreed on 2026-11-12 ("Approve Gate 4B"): the look on the main screens approved, nothing slower, no
            behaviour lost.
      - [x] Real phone, 2026-11-12 15:26: after the owner asked for it ("do a real phone install", and "no need for any
            export", the app only holds throwaway data) the release build of `main` (`1b9611f`, package `com.os11.app`,
            versionCode 1, signed with the same debug certificate as before, SHA-256 `797e8bea...`) was installed in place with
            `adb install -r`: first install time unchanged, database version still 4, so no migration runs. **First launch
            not yet checked**: the phone was locked with a video app behind the lock screen, and I do not unlock it.

**Gate 4B:** the owner has approved the look on the main screens, nothing got slower, and no behaviour was lost. *Met 2026-11-12.*

### Phase 5 - Sync (STARTED 2026-11-12 on branch `feat/sync`, uncommitted)

Follow `SYNC.md` and the Sync Phases in `OS11_Android_Phases_and_Tasks.md` (S1 engine against a mock desktop, S2 LAN
transport and pairing, S3 real desktop, blobs, hardening). Prerequisites, all of them:

- [ ] Gates 1-4 met and both schemas frozen except through a `sync_schema_version` bump. (Phase 4B, look and feel, is
      recommended first but is not a prerequisite: it does not touch the schema and can follow sync if it runs long.)
- [x] Desktop ADR-0011 **accepted 2026-11-12** (drafted the same day (`C:\Dev\OS11\docs\decisions\ADR-0011-lan-sync-with-android-companion.md`, status
      Accepted by the owner, committed in the desktop repo; no desktop code changed yet) and the 16 desktop-side
      changes in `SYNC.md` section 12 agreed by that acceptance (the 16th, deleted rows keep their data, was found by the simulator on 2026-11-12).
- [ ] `sync_queue` has a drain (it is never drained today) and the shared sync test vectors exist.
- [ ] Re-run the SCHEMA.md parity checklist against the desktop repo as it is then.

**S1 progress, 2026-11-12 (nothing here needs the desktop yet):**

- [x] `MergeGroups` carried a `goals` group for the old goals table; goals are device-local (SYNC.md, ADR-A17), so it was removed.
- [x] `RemoteApply` (pure, in `:domain/logic/sync`): local row state + incoming change -> `Ignore`, `Write(fields)` or
      `Tombstone(hlc)`; `RowState.isVisible`. `RemoteApplyTest` (7 cases).
- [x] A two-device simulator (`SimDevice`) and `ConvergenceTest`: random creates, edits and permanent deletes on two
      devices with their own clocks, delivered late, out of order and twice; 3,000 seeds converge. **Finding:** the rule as
      first written in SYNC.md (a physical delete that a newer edit can undo) diverges on about 520 of 3,000 seeds (a test
      keeps the minimal example). **Decided 2026-11-12 by the owner ("Yes, keep the data"), ADR-A18:** a deleted row keeps its
      values and clocks next to the tombstone until purge; SYNC.md section 5 and 6 and desktop change 16 updated.
- [x] Shared vectors `domain/src/test/resources/vectors/sync/remote_apply_vectors.json` (17 cases: clocks, ties, groups,
      tombstones, edit after delete) and `RemoteApplyVectorTest`; the desktop must pass the same file.
- [x] **Android data model for ADR-A18, built 2026-11-12 (owner: "Yes, build it"):** Room version 5, `MIGRATION_4_5` adds
      `sync_tombstone.snapshot`; `TrackedWriter` keeps the row's synced fields on all 11 delete paths (one field function
      per entity shared by the write and the delete); `sync_field_clock` rows were never dropped and stay; no
      `sync_schema_version` bump (sync has never shipped). Tests: `TombstoneSnapshotMigrationTest` (5), `DeleteKeepsDataTest`
      (7). **Perf copy upgraded 2026-11-12 16:25** (v4 to v5 in place, `adb install -r`, first install time unchanged): it starts on
      My Day with its data, search still finds tasks (the search index is intact), and a permanent delete from Trash (71 to
      70 items) ran with no error in the log, which also shows the new column exists. The snapshot's content itself could
      not be read on the device (the perf build is not debuggable); the unit tests check it. **Real phone, 2026-11-12 16:35
      (owner: "Yes, upgrade it"):** the release build with database version 5 (built from the uncommitted `feat/sync`
      tree; package `com.os11.app`, versionCode 1, same debug certificate `797e8bea...`, the APK holds the version 5
      schema) was installed in place with `adb install -r`, first install time unchanged. First launch (where the 4 to 5
      migration runs) was not checked by me (a video app was in front), but the owner then used the app on it and
      confirmed it works ("the app works completely fine"), so the migration ran on the real data. The writer for remote
      edits and the presence clocks for the link tables are built, below.
- [x] **Session engine, 2026-11-12:** `SyncFrame` types and `SyncCodec` (JSON with a `t` field: hello, hello_ack, changes,
      ack, resync_request, error, ping, pong, bye), `SyncPeerStore` (the port to a device's data) and `SyncSession`, a pure
      state machine (frames in, frames out; `start`, `receive`, `retry`, `poll`): version and peer check, batches of at most
      200 items and 256 KB, one in flight, advance only on the ack, duplicates and old batches acked and never applied,
      resume from the cursors. Tested with `SimPeerStore` and a `Link` that drops, duplicates, reorders and cuts the
      connection mid-batch while both devices keep writing: 2,000 seeds at 25 % drop and 20 % duplicates, plus 500 clean
      ones, all converge; frames travel as JSON text. The coroutine `SyncTransport` interface is not written: it is the thin
      wrapper S2 puts around the session (the domain module has no coroutines).
- [x] **Room-backed sync layer, built 2026-11-12 (owner: "Yes, build them"), uncommitted:** database version 6
      (`MIGRATION_5_6` adds `sync_peer_state.last_received_seq`, the cursor in `hello`). `RoomSyncPeerStore` implements the
      session's store port on the real tables (outbox read from `sync_queue` by `seq`, cursors in `sync_peer_state`, a
      batch and its cursor applied in one write transaction). `ApplyRemoteWriter` follows `RemoteApply` on real tables:
      folds the peer's clock into the local one, rebuilds a deleted row from its snapshot when a newer edit arrives
      (ADR-A18), keeps absorbing writes into the snapshot while a row stays hidden, removes a task's reminders and
      attachments with it (their data goes to their own tombstones), parks a change whose parent row is missing in
      `sync_pending` and retries it when the parent arrives, and writes nothing to the outbox. `RemoteEntities` has one
      adapter per synced table (workspaces as a reference only); `SyncedFieldWriters` is the reverse of `SyncedFields`
      (unknown fields ignored); `SyncedFields` now covers every synced column of areas, projects, sections, tags,
      milestones, reminders and attachments (milestones and projects were missing fields). Link tables
      (`task_tags`, `task_dependencies`) have a `present` field with a clock, and every delete's outbox payload carries
      `delete_hlc`. `SyncSession` and its store port became `suspend`. Tests: `ApplyRemoteWriterTest` (9),
      `RoomSyncConvergenceTest` (25 seeds x 30 random creates, edits and deletes over two real databases, two sessions in
      between and at the end: all converge), `PeerCursorMigrationTest` (4, from the exported `5.json`), plus the existing
      suites. Whole app suite 475 tests green; domain tests and Detekt green; app Detekt still the 12 old findings.
      **Not yet done:** the perf copy and the real phone are still on version 5 (the upgrade to 6 needs the phone and the
      owner's yes).
- [x] **S2a, pairing and auth protocol, 2026-11-12 (pure `:domain`, no new dependency):** frames `pair`, `pair_ok`,
      `challenge`, `auth` (field names fixed in SYNC.md section 9); `DeviceAuth` (HMAC-SHA256 over nonce bytes and the
      phone's device id, constant-time verify, hex helpers); `PairingPayloads.parse` (the QR text: size limit, version,
      host, port, 64-hex fingerprint, token, device checked, reason codes for the UI); `PairingClient` (a state machine
      from QR to `PairedPeer`, refuses an answer from another desktop or a bad secret, `PairedPeer.toString` hides the
      secret); `SyncEndpoint` (one interface for a transport to drive, implemented by `SyncSession` and the gates);
      `ClientAuthGate` and `ServerAuthGate` in front of a session (nothing reaches the session before a correct answer;
      lost challenge, lost answer and lost hello ack all recover by retry; an old answer fails on a new connection).
      `vectors/sync/auth_vectors.json` was made with Node `crypto`, not with the Kotlin code, so the two
      implementations agree; the desktop must pass the same file. `AuthPairingTest` (14) green, domain Detekt green.
- [x] **S2b, transport and runner, 2026-11-12 (first Android networking; owner: "Yes, start S2b"):** OkHttp 4.12.0 added
      (the version Coil already pulls in, so no APK growth; `mockwebserver` and `okhttp-tls` test-only; all three in
      DEPENDENCIES.md). In `app/data/sync/lan/`: `PinnedTls` (a client that trusts exactly the certificate whose SHA-256 is
      the QR fingerprint, TLS 1.2+ only, no proxy, no redirects, no retries, per-desktop, system trust store untouched;
      expiry is deliberately not checked, the pin is the identity), `LanWebSocketTransport` (`wss://` only, JSON text
      frames, frames over 1 MB or that do not parse fail the connection, binary frames ignored until S3),
      `SyncSessionRunner` (drives any `SyncEndpoint`: retry every 5 s while unanswered, push 2 s after a local write, a
      short session says bye once idle and the peer has been quiet for 1.5 s, outcomes Ended / Refused(code) /
      Disconnected(cause)), `PairingRunner` (QR to `PairedPeer` over the pinned connection, never throws for network
      problems). `ReconnectBackoff` in `:domain` (2 s doubling to 5 min, reset on success, up to 20 % jitter). No cleartext
      path exists and a test checks the manifest. Tests: `LanTransportTest` (9, real TLS and WebSocket through
      MockWebServer: pair then sync both ways, token works once, wrong certificate refused before any frame, wrong secret
      refused with nothing applied, nothing listening, cleartext server, silent server, unparsable frame, open connection
      survives the setup timeout), `PinnedTlsTest` (8), `SyncSessionRunnerTest` (11, virtual time),
      `ReconnectBackoffTest` (4). **The tests found two real bugs, both fixed:** (1) a server that accepts the TCP
      connection and then says nothing (or a cleartext server) hung `connect()` forever, because the WebSocket read
      timeout of 0 also applies to the TLS handshake; now a 15 s call timeout covers only the setup, and a stalled setup
      is reported as `TIMEOUT`; (2) the runner sent `bye` before recording that the session ended, so a fast peer's close
      could be reported as a disconnect (seen once in the full suite, regression test added).
      **Moved out of S2b:** `tools/mock-desktop/` (Node). It needs a certificate generator and the `ws` package, and
      nothing on the phone can use it until the pairing screen exists, while `LanTransportTest` already covers the same
      stack over real TLS. It comes with S2c.
      **Known limit:** the short-session stop is a timing rule (idle plus 1.5 s of quiet). On a very slow peer it can end
      early; nothing is lost (the next session resumes from the cursors). A `head_seq` in `hello` would make it exact;
      that is a protocol change for the desktop contract, so it is a decision for later, not done here.
- [x] **S2c, pairing store and scan screen, 2026-11-12 (owner: "Yes, start S2c"):** `PairedDesktopStore` (`devices` row for
      who is trusted; the secret, the pinned fingerprint and the last known address are one JSON entry in `SecretStore`
      under `sync.peer.<device id>`, SCHEMA.md updated; pairing again with a known desktop refreshes the row in place so
      its sync cursors, which cascade from `devices`, survive; nothing is saved when the secret cannot be stored).
      `PairingService` (scanned text to saved desktop, with `PairingMessages` turning every failure into one plain
      sentence), `QrDecoder` (ZXing core on the camera's Y plane: rows padded to a stride, light-on-dark and rotated
      codes), `QrScanner` (CameraX preview plus analyzer, camera open only while the scan panel shows),
      `SettingsSyncScreen` and its view model (only the first code read counts), Hilt `SyncModule`, route
      `SettingsSync`, and a Settings row **"Sync (preview)"** that says nothing syncs yet. Camera permission is asked only
      when the person taps "Scan pairing code" (SYSTEM.md); CAMERA and the optional-camera `uses-feature` were already in
      the manifest. New dependencies CameraX 1.4.1 and ZXing core 3.5.3 (both already approved in DEPENDENCIES.md).
      Tests: `PairedDesktopStoreTest` (7), `PairingServiceTest` (6, real TLS fake desktop, nothing saved on any
      failure, the token never presented to a wrong certificate), `QrDecoderTest` (7), `PairingMessagesTest` (3),
      `SettingsSyncViewModelTest` (6). **Not verified on a device:** the camera path (permission prompt, preview, a real
      scan) cannot run in unit tests; it needs a phone and a code on a screen. The release build with R8 was built (a
      14.4 MB APK, not installed anywhere) to check that minification does not break the new libraries at build time;
      it was not run. Whole app suite 532 tests green, domain 121, app Detekt still the 12 old findings. Note:
      `TrackedWriteBenchmarkTest` (P95 limit 50 ms) failed once at 89 ms while the R8 build ran in parallel and passed
      on its own, so do not run it next to a release build.
- [x] **S2c-3, the mock desktop, 2026-11-12 (owner: "Yes, build it"):** `tools/mock-desktop/` (Node, `ws` 8.18.0 and
      `qrcode` 1.5.4 pinned and locked, installed with `--ignore-scripts`; DEPENDENCIES.md updated). `wss` with a
      self-signed certificate made once by OpenSSL; a one-time token (single use, 5 minutes, a new one shown after each
      use) as a QR code in the terminal and as `pairing-qr.png`; pairing; challenge-response; `hello_ack` with the cursor;
      batches (200 items / 256 KB, one in flight, resent every 5 s); applying and acknowledging the phone's batches (a
      repeat is acknowledged and applied once); sample tasks with every synced task field; every refusal code of
      SYNC.md. It is a second implementation written from SYNC.md, not from the Kotlin code. Tests: 22 in Node's built-in
      runner (the shared `auth_vectors.json`, and the session state machine through batching, duplicates, lost frames
      and refusals), and `MockDesktopIntegrationTest` (7) which starts the Node process and runs the phone's real
      pairing, pinned-TLS transport, auth gate and session runner against it: pairing, a session in both directions, a
      second session that moves nothing, token reuse, wrong secret, never-paired phone, wrong certificate. They skip when
      Node or the packages are missing. **Finding:** none, the two implementations agreed on the first run; the Node
      tests did catch a wrong expectation of mine about the 256 KB batch limit (sample tasks are about 2 KB each, so a
      batch ends at about 130 of them). README in the folder.
      **To try it on the phone:** `npm install --ignore-scripts` and `npm start` in `tools/mock-desktop`, allow Node
      through the Windows firewall when asked (the phone connects from outside the computer), put the app with the S2c
      screens on the phone (an install, which needs the owner's yes), then Settings, Sync (preview), Scan pairing code.
      After pairing nothing moves yet: that is S2f.
      **First real pairing, 2026-11-12 23:13 (perf copy on the A142, mock desktop on the PC, same Wi-Fi):** the perf copy
      was upgraded from database version 5 to 6 in place (first install time unchanged; it opened on My Day with its
      seeded data, 40 tasks left today, no crash in the log). The owner scanned the code shown on the PC screen with the
      in-app scanner; the mock logged `paired` (with the phone's name "My Android") and a fresh code, and the Sync screen
      listed "Mock desktop, 192.168.1.5:7411, Not connected yet". That list only shows a desktop whose secret was read
      back from the Keystore-backed store, so the store works on a real device too. So the camera permission, the
      CameraX preview, decoding a roughly 250-character code from a monitor, pinned TLS to the OpenSSL certificate over
      Wi-Fi, the pair frames and the SecretStore write all work on the real hardware. A bare connection from the phone to
      the PC's port was tested first, to rule out the firewall (Node already had inbound rules for private networks).
      **Not tried on the phone:** an expired or reused code, denying the camera permission, pairing the same computer
      again. **The real phone is still on version 5**: the 5 to 6 upgrade needs the owner's yes and a fresh look at the
      first launch afterwards.
- [x] **S2d, discovery, 2026-11-12 (owner: "Yes, start S2d"):** the phone finds a paired desktop on the network itself
      (SYNC.md section 9, Discovery), with the saved address as the fallback. Pure part in `:domain`: `DiscoveryPolicy`
      ranks what the network showed (an advertisement naming this desktop, then ones naming none, then the address saved
      at pairing; one naming a different desktop, or with an unusable address, is dropped; each address once). App:
      `NsdDesktopDiscovery` (`NsdManager` browsing `_os11-sync._tcp.`; the Android 14 service-info callback, and before that
      one `resolveService` at a time on one thread, because a second concurrent resolve fails), `toDiscoveredServices`
      (one service per usable IPv4 address, those on the phone's own subnet first, then other private ranges; TXT read as
      UTF-8 and capped), `DesktopLocator` (looks up to 4 s, stops at the first advertisement naming this desktop, quietly
      falls back to the saved address when discovery cannot run), `PairedDesktopStore.updateAddress` (for the connection
      step to call once the pinned certificate has proved an address), and a line per paired computer on the Sync screen
      ("Found on the network at ...", "Not found on the network. Will try ..."), plus "Look for it again". No new
      permission and no new dependency in the app. **Design decisions:** discovery only supplies addresses and is never
      trusted (anyone on the Wi-Fi can advertise any name; the pinned fingerprint decides); the TXT record `dev` (the
      desktop's device id) and `v` are a hint for ranking, not an identity, and the phone works without them; the desktop's
      advertisement carrying them is a small addition to desktop change 4 (SYNC.md section 12), for the owner to take to the
      desktop. **Found while building:** a computer with several network adapters advertises all their addresses and only
      one is reachable, so choosing the "first private-looking" one could cost a 10 s connect timeout; the phone now ranks
      by its own subnet. The mock desktop advertises with `--advertise` (the `bonjour-service` package, the desktop's own
      choice, installed only on request). Tests: `DiscoveryPolicyTest` (8, domain), `DiscoveryMappingTest` (8),
      `DesktopLocatorTest` (6, virtual time), store (3 more), view model (4 more). **Not verified on a device:** `NsdManager`
      itself (it needs a real advertisement on a real network); the mock was prepared for that.
      **On the phone, 2026-11-12 23:54 (perf copy on the A142, mock desktop advertising with `bonjour-service` 1.4.4):**
      the first run CRASHED the app, and the 560 unit tests had not seen it. The system hands back the TXT attributes as a map
      over an `ArrayMap`, whose entry set throws `UnsupportedOperationException` when copied (`entries.take(n)`, `toList()`);
      that happened on a system callback thread, so the whole process died. Fixed: the attributes are read by iterating, a
      malformed record is now caught and skipped (it can never end the app), and `DiscoveryMappingTest` has a map that
      refuses to be copied; the test was checked to fail on the old code with the same exception. After the fix, on the
      phone: with the mock advertising, the Sync screen showed "Found on the network at 192.168.1.5:7411" within 1.5 s
      (the real advertisement carries four addresses, one IPv4 and three IPv6 including a link-local one, and the phone
      chose the IPv4 one; Android 14's service-info callback path); with the mock stopped it showed "Looking for it on the
      network..." and, after the 4 s window, "Not found on the network. Will try 192.168.1.5:7411". No crash either way.
      **Lesson for later device code:** anything Android hands back (maps, lists, `Bundle`s) can be a view that a plain JVM
      collection test does not reproduce; test such inputs with a collection that behaves like the Android one, and run
      the screen on the perf copy before calling it done. Not tried: Android before 14 (the one-at-a-time resolve path; the
      phone is on 14 or later), several desktops at once, the phone changing Wi-Fi while searching.
- [x] **S2e, status line, Sync now, unpair, 2026-11-13 (owner: "Yes, start S2e"):** the Sync screen now shows, per paired
      computer, one status line (SYNC.md section 10: "Syncing...", "Synced 2 h ago", "Desktop not found. Last synced ...",
      plain refusals, never a dialog), a **Sync now** button and an **Unpair** button with a confirmation. `DefaultSyncNow` is
      the first real session on the phone: it locates the desktop (S2d), tries up to three addresses in order (an address
      that is not the paired computer fails at the pinned TLS handshake and the next is tried), authenticates, runs the
      session through `RoomSyncPeerStore` and the real remote writer, counts what moved, records the time on success
      (`devices.last_connected`; `sync_peer_state.last_synced_at` only moves when data moves, so it is not used for the line)
      and remembers an address that worked but was not the saved one. Only one sync runs at a time. Unpair removes the row, the
      secret and the cursors; data already received stays. `RelativeTime` in `:domain`, `SyncMessages` in the app. **Browse
      header indicator and pull-to-refresh are not built**: they change a screen the owner approved as a board, so they need a
      look first. **Finding while testing (the mock's real-time stamps against a test clock a year behind):** a peer clock more
      than a day ahead throws `ClockSkewException` out of the session; in the app that would have crashed on "Sync now". Now
      `ClockMismatch` ("The clocks on this phone and the computer do not match...") and a safety net `Failed` for anything
      unexpected; the batch in progress is one transaction, so nothing is half-applied; cancellation is not treated as a
      failure. SYNC.md's quarantine with "Apply Anyway" is still the open S1 item. Tests: `DefaultSyncNowTest` (10, real
      TLS fake desktop: success, dead first address, nothing answering, no addresses, wrong certificate, wrong secret, not
      paired, dropped connection, three-address limit, one at a time), `SyncNowMockDesktopTest` (6, the whole path with a REAL
      Room database and the real writer against the Node mock: the desktop's three sample tasks arrive as real tasks with
      their fields and the phone's task reaches the desktop; a second sync moves nothing; a later change goes over; a clock
      a day behind is refused without a crash; unpair), `SyncMessagesTest` (9), `RelativeTimeTest` (4), view model (+4).
      **Known limits, on purpose:** (1) a first sync sends only the outbox, not a full snapshot, so data that never went
      through the outbox does not reach the desktop yet (rows that predate the outbox, imports and restores, the
      data-only changes of migrations; the perf seed DID go through it, see the device check): full resync is an open
      S1 item; (2) the clock stamps changes with the placeholder device id `local-device`, not this phone's real id (fine for
      two devices, wrong for two phones; SYNC.md section 7, "Device ID placeholder", is open); (3) changes applied from the
      desktop do not refresh widgets or re-arm reminders yet (post-apply side effects, open S1 item); (4) nothing runs in the
      background: that is S2f.
      **Device check, 2026-11-17 09:41 (perf copy on the A142, S2e build, mock desktop advertising on 192.168.1.5):** Sync now
      worked first time. The screen went "Not synced yet", "Syncing..." (button disabled), "Synced just now. 3 changes
      received.". The phone sent its whole outbox, **4,144 changes** (the perf seed and the test usage of the last weeks), in 21
      batches of 200 and a last short one; the desktop's position for the phone ended at 4,144 and the session closed
      cleanly, in under 12 s. The desktop's three sample tasks arrived as real tasks and Search finds "Mock task 1, 2, 3"
      (so the search index sees remote-applied rows). A second press moved nothing ("Synced just now."): same position, no new
      changes applied on the desktop. No crash. This also corrects an assumption: the seed was written through the outbox, so
      it reached the desktop; the first-sync gap is only rows that never went through it. **Found:** the screen's footer and the
      Settings row still said "Nothing syncs yet" (fixed: sync is by hand for now); the mock logged every title of every
      batch (now a count and the first 10). **Not seen on the phone:** widgets and reminders after remote changes (the
      post-apply side effects are still an open S1 item), the failure lines ("Desktop not found", refusals), Unpair.
      **Next in S2, in order:** S2f WorkManager (15 minutes, unmetered, no foreground service); S2g network edge cases (Wi-Fi
      change, desktop asleep).
- [x] **S2f, syncing by itself, 2026-11-17 (owner: "Yes, start S2f"; device check below):** SYNC.md section 10 "As built"
      has the full description. `SyncTriggerPolicy` in `:domain` (15 min, 2 s write debounce, 3 s network settle, 15 s
      minimum gap, "seen recently" = 30 min, pause after a failure = 5 min). App: `SyncWorker` (WorkManager, one worker for
      the periodic and the one-time jobs, `UNMETERED`, no foreground service, no wake lock, always reports success to
      WorkManager) and `WorkManagerSyncScheduler` (`UPDATE` for the periodic job, `APPEND_OR_REPLACE` for requests so a
      running session is never cut off, expedited only on Android 12+ so no foreground service is ever needed);
      `BackgroundSync` (one session per paired desktop, a failure does not stop the next); `SyncTriggers` (started from
      `DeferredStartupManager` after the first frame; watches the paired list, the network and the outbox; one request
      at a time through a conflated channel); `ConnectivityNetworkEvents` (`NetworkCallback` for "not metered", no
      internet needed); `RoomOutboxWatch` (one DAO query on `MAX(seq)`, the write path is untouched). **Failures are
      kept:** `SyncAttempt` and `SyncStatusStore` (`SharedPreferences`, no schema change, so the real phone's database
      upgrade is not made any bigger); `RecordingSyncNow` wraps `DefaultSyncNow` so the button and the background job both
      record; `SyncActivity` (from `DefaultSyncNow`) makes the screen say "Syncing..." while the background job runs; the
      view model now reads both instead of keeping its own result. The Sync screen footer and the Settings row no longer say
      sync is by hand. **Tests (from the result files):** app 635 (was 591), domain 139 (was 133), all green;
      new: `SyncTriggersTest` (12, virtual time: pairing and unpairing, network settle and flapping, write debounce, burst,
      not reached lately, after a failure, the gap and the trailing request, start twice), `SyncAttemptCodecTest` (6),
      `VisibleResultTest` (4), `RecordingSyncNowTest` (6), `BackgroundSyncTest` (4), `PrefsSyncStatusStoreTest` (5, Robolectric),
      `ConnectivityNetworkEventsTest` (2, Robolectric), `WorkManagerSyncSchedulerTest` (1, the real WorkManager),
      `SyncTriggerPolicyTest` (6, domain), two more in `DefaultSyncNowTest` (active computer, cancelled run), the view model
      tests rewritten (17). App Detekt: the 12 old findings, none in new code; domain Detekt clean. **Two bugs the tests found
      before the phone did:** (1) a refusal code from the desktop that holds the `|` separator was cut short when read back;
      (2) `merge(...).conflate()` let two triggers that arrived during the gap through as two requests instead of one (an
      explicit conflated channel replaced it). One more was removed by design, not found by a test: a refused second press
      (`AlreadyRunning`) used to leave "Syncing..." on the screen after the other sync had finished; it is no longer kept. **Known limits, on purpose:** (1) the network and write triggers
      live in the app's process; with the process gone only the 15-minute job runs (a `PendingIntent` network callback would
      wake the app, not done); (2) the write trigger only runs after the app's first frame, so a write made by a widget
      or a notification action in a process that never showed the app waits for the periodic job; (3) a failed attempt
      still costs a 4 s search plus connect timeouts (up to about 19 s) every 15 minutes while the computer is off, which is
      the work of S2g; (4) "Sync now" still lives in the screen's view model, so leaving the screen cancels a manual
      sync that is still running (the background job is not affected); (5) a sync starts by itself a few seconds after
      pairing, which is new behaviour for a first pairing with thousands of outbox changes.
      **Device check, 2026-11-17 10:27 to 10:43 (perf copy on the A142, S2f build, mock desktop on 192.168.1.5 advertising;
      the owner said the phone was free):** (1) First launch after the install: two background sessions ran within about 5 s
      with no press of Sync now (the periodic job's first run, which WorkManager does at once when it is first scheduled, and
      the "network available" trigger 3 s after the first frame), the mock authenticated both, and the Sync screen said "Synced
      1 min ago". (2) `dumpsys jobscheduler`: the periodic job is registered with network request
      `NOT_METERED&INTERNET&TRUSTED&VALIDATED` and a minimum latency of 14 min 59 s; `dumpsys activity services` showed no
      foreground service (only WorkManager's job service while a job ran). (3) **Write trigger:** a task saved at 10:39:01 was
      applied by the mock (`count 1`, title as typed, cursor 4145 = the outbox position) and the session ended; the worker
      finished at 10:39:10, so about 9 s from save to done (2 s debounce, discovery, session). (4) **Failure shown from the
      background:** with the mock stopped, a second task saved at 10:39:34 led to a background attempt, and the Sync screen,
      opened afterwards, said (in red) "Desktop not found. Last synced 1 min ago." without any press of Sync now. (5) Each
      relaunch (force-stop, start) started exactly one background session about 3 s after the first frame, and the periodic
      job did not run again on relaunch (`UPDATE` keeps its timing). A failed attempt (the PC is on but nothing listens, so
      Windows drops the packets) took about 19 s (worker log 10:40:32 to 10:40:51): 4 s search plus the connect timeout.
      No `FATAL EXCEPTION` or ANR in the log. **Not seen on the device:** the "Syncing..." line during a background run (the
      first taps after a fresh launch are ignored, and by the time the screen was open the attempt had ended; the view model
      test covers it); that a failure survives the process being killed, separately from a new attempt (a relaunch starts a new
      attempt at once; `PrefsSyncStatusStoreTest` reopens the store and reads it back); whether the one-time request runs as an
      expedited job (not read from the system); Doze and App Standby; a metered network being skipped; a Wi-Fi without
      internet. **Found:** (a) WorkManager's `UNMETERED` also requires a network with internet that the system has validated
      (see the job's network request above), so on a Wi-Fi with no internet (a router with its uplink down) the 15-minute job
      and the requests wait, while the phone's own network trigger fires and the manual Sync now still works; (b) `cmd
      jobscheduler run -f` cannot be used to force a periodic job: WorkManager declines to run it before its scheduled time,
      so the device check of a failing periodic run has to use the write or network trigger; (c) a new pairing or a first
      install shows two sessions in a row (periodic first run plus the network trigger): harmless, a short initial delay on
      the periodic job would remove it; (d) `adb shell input text` drops letters when typing fast (the test tasks are named
      "Pushon" and "Puhto").
- [x] **S2g, network edge cases, 2026-11-17 (owner: "Yes, start S2g"; committed `64b6446`, device check below):** what the
      checks of S2f left open. **Built:** (1) the TCP connect timeout is 4 s, not 10 s (`PinnedTls.DEFAULT_CONNECT_TIMEOUT_MS`;
      the 15 s limit for connect, TLS and upgrade together is unchanged), because a sleeping or firewalled computer cost a
      failed attempt 19 s; (2) a background session that was **cut off after the computer was reached** is tried again by
      WorkManager (`BackgroundSync.shouldRetry`, `Result.retry()`, WorkManager's backoff 30 s and doubling, at most 3
      times); nothing else is retried soon (a computer that cannot be found is probably asleep, a refusal or a failure will
      not change by itself); (3) **Sync now runs in an app scope** (`ManualSync`, `AppScopeManualSync`), so leaving the Sync
      screen no longer cuts a running sync off (S2f limit 4 is gone), and an exception that gets out of it is caught instead of
      ending the app; (4) discovery removes its open Android 14 service callbacks when a search ends (`NsdDesktopDiscovery`),
      for a network that changes or drops before a found service answers; (5) mock desktop options for fault injection,
      `--forget-cursors`, `--more-tasks K`, `--drop-after N`, `--duplicate`, `--slow-acks MS` (README, 3 more Node tests).
      **Tests (from the result files):** app 646 (was 635), domain 139, mock 26 (was 23), all green; app Detekt the 12 old
      findings. New: `SyncResumeTest` (2, real TLS: a 450-change first sync is cut after the second batch and the next sync
      finishes, every task arrives once and none twice; and a cut after the first batch), `ManualSyncTest` (2),
      `BackgroundSyncTest` (+3, the retry rule), `PinnedTlsTest` (+1, the timeouts), view model tests adapted.
      **A test I wrote in S2f was flaky and is fixed:** `WorkManagerSyncSchedulerTest` started a real WorkManager, whose Room
      database kept a background thread alive after Robolectric's reset; the next test class failed with "Illegal connection
      pointer" that was not its own (`PomodoroServiceTest`, then `AttachmentServiceTest`, two full runs in a row; the S2f
      run had passed by luck). It now reads the job definitions (`periodicRequest()`, `soonRequest()`) and never starts
      WorkManager; the third full run was clean. **Device check, 2026-11-17 11:14 to 11:22 (perf copy on the A142, S2g
      build; the owner said the phone was free and allowed me to switch its Wi-Fi off and on with adb, which I always ended
      with Wi-Fi on):** (A) *a computer that does not answer:* with the mock stopped, a launch took 11.6 s from process start
      to the end of the background attempt, against about 22 s for the same launch before (a failed attempt of about 7.6 s
      instead of 18.5 s: 4 s search plus 4 s connect). (B) *cut mid-way, then retry:* the mock (`--forget-cursors
      --drop-after 2`) took two batches (cursor 200, 400) and cut the connection; WorkManager logged RETRY at 11:15:02 and
      the retry finished at 11:15:35 (33 s later); the second session started at 401 and the mock's cursor then went 600,
      800, ... 4146 in steps of 200: every one of the phone's 4,146 outbox changes was applied exactly once. (C) *duplicate
      delivery:* with `--more-tasks 3 --duplicate` the mock sent the three new tasks (seq 4 to 6) with every frame twice and
      the Sync screen said "Synced just now. 3 changes received." (not 6). (D) *leaving the screen:* Sync now pressed with a
      full resend pending, the Sync screen left 1.6 s later (back on My Day, checked from the screen text); the session went
      on to the end (cursor 4146, `session_end`) and the line read "Synced just now." when the screen was opened again.
      (E) *Wi-Fi lost during a session:* with `--slow-acks 500` (a resend lasting about 10 s), Wi-Fi switched off 3.5 s in
      (seven batches done, cursor 1400): the Sync line said "Sync was interrupted. It picks up where it stopped." within
      about a second, no hang; Wi-Fi back on at 11:21:22: a background run started about 4 s later, continued at 1600 and
      went through 4146 (no repeats, no gaps), done 17 s after Wi-Fi came back. (F) *Wi-Fi off and on while idle:* the
      network trigger ran by itself, the background run ended 7 s after Wi-Fi was switched on, and the mock logged a session.
      No `FATAL EXCEPTION` or ANR. **Not seen on the device:** a real sleeping computer (a stopped mock stands in: the
      phone cannot tell them apart, both drop the packets); WorkManager stopping a *background* session when the network
      constraint is lost mid-session (only a manual session was cut by Wi-Fi; the retry rule was seen on a cut by the
      desktop); a Wi-Fi change during the 4 s search (the callback cleanup is not exercised); Android before 14; the slow
      Wi-Fi where 4 s is too short for a live desktop (a TCP connect on the same Wi-Fi takes milliseconds; if a slow router
      ever needs more, `PinnedTls.clientFor(connectTimeoutMs = ...)` is the one place). **Found:** the mock's whole resend of
      4,146 changes takes about three seconds without `--slow-acks`, so a mid-session cut by hand needs the flag; adb input
      taps right after a fresh launch are still swallowed. **Known limits, on purpose:** an interrupted *manual* sync is not
      retried by itself (the network trigger, the periodic job or the next press finishes it); the retry is for the
      background path only; a computer woken after a long sleep is found by the next trigger, not by listening for it.
- [ ] Still to do in S1, in order: `sync_pending` age-out (14 days) and cycle checks on dependencies and sub-tasks; the
      24-hour skew quarantine; conflict log and its debug viewer; tag-name collision merge; full resync
      (`resync_request`); post-apply side effects (reminders re-armed, widgets, search index); the tombstone purge rule
      (90 days and every peer acknowledged); then `tools/mock-desktop/`. The Android side of S1 does not wait for the
      desktop; going live does.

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

- [x] (Done 2026-11-12: `MIGRATION_1_2` now creates `version_history` and its two indexes, built with `migration()`; the
      test passes. No known install is at version 1.) Fix `MIGRATION_1_2` and its test `MigrationTest.migration_1_2_executes_ddl_for_version_history` (failing since
      before this plan). Found 2026-11-11: the migration does not create `version_history`, tries to add
      `sync_queue.retry_count` (already in version 1, SQLite would refuse) and adds `last_attempt_at` (in neither
      schema), so a real version 1 database could not upgrade. Probably no install is at version 1; confirm, then
      rewrite it with `migration()` or delete it with a decision recorded.
- [x] (Done 2026-11-12: the real database now runs the FTS statements on every open and rebuilds the index when the
      table was missing, `OS11DatabaseCallback(repairSearchIndex = true)`; the in-memory test databases leave it off
      because their SQLite cannot use FTS5. The missing-table path could only be checked by reading the statements: a
      host JVM has no FTS5, and an instrumented test would install a debug build over the real app, so none was run.)
      `tasks_fts` and its triggers are created only in `onCreate`. A database created before they existed has no search
      index. Not known whether the real phone is affected (its database cannot be read without an export). Consider
      creating them in `onOpen` the way the partial indexes now are.
- [x] (Done 2026-11-12: `DriverTransactionTest` and `TrackedWriter.kt` reformatted, formatting only.) Clear the 11 pre-existing Spotless violations in one formatting-only commit, so the check can pass.
- [x] (Done 2026-11-12: every local branch merged into `main` was deleted after the merge.) Delete the merged local branches (`fix/replace-upsert-cascade`, `fix/task-sheet-typing`, `perf/quick-wins`).
- [x] (Done 2026-11-12: it was tracked, 22 files of old copies and unpacked libraries; removed with `git rm`.) Check whether the repo-root `temp/` folder (contains `.bak` copies) is tracked; if so, remove it.
- [ ] Add tests for the leaf-table `REPLACE` upserts left unchanged on purpose (reminders reset fired state on edit).
- [ ] `MainActivity` still uses `collectAsState` with `initial =`; revisit if it shows up in a trace.
