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
      through `TaskSchedulingService.setRecurrence` / `clearRecurrence` (so Undo works). A repeat needs a due date, so
      with no date the row says "set a date first". `RecurrenceRules` builds and reads the rules; a test feeds every rule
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
      Built 2026-11-11 on `feat/look-and-feel`, uncommitted (the last box stays open until the owner sees the phone):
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
            Light and Dark screenshots from the phone. D2 is done; it is not committed yet.
      - Known and left for later: the two home-screen widgets (`QuickAddWidget`, `MyDayWidget`) keep fixed dark colours
        and do not follow the theme; most screens still use the old top bar and bottom bar bands (D5 removes them).
- [x] **D3 Font.** *(Done 2026-11-11, not committed; results below.)* Bundle the chosen font, wire it through `Fonts.kt`, check large font sizes (Settings > Appearance
      Font Size, and the phone's own font scaling) do not clip.
      *Done when:* text uses the font on the phone, no screen clips at the largest sizes, and cold start is no worse
      (`tools/perf/measure.sh`).
      Built 2026-11-11 on `feat/look-and-feel`, uncommitted, after the owner said "Yes, download":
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
- [ ] **D4 Components.** Review the `OS*` components in the gallery against the new direction: row, checkbox, chips,
      buttons, sheets, dialogs, empty states, the quick-add bar. One change per component, all screens inherit it.
      *Done when:* each component has a dark-theme preview and the owner has approved the gallery.
- [ ] **D5 Layout, screen by screen.** In the owner's priority order: spacing, hierarchy, what is shown on a task row,
      sheet layouts, empty and loading states, landscape and small screens. Before and after screenshots for each.
      *Done when:* every screen has been looked at and the owner has signed off each batch.
- [ ] **D6 Operation efficiency.** First count the taps for the everyday operations as they are now (add a task, complete,
      set a date, move to a project, set a repeat, add a reminder, start a Pomodoro, find a task); then remove steps
      where it is cheap (fewer taps, better defaults, a shortcut on the row) without removing any path.
      *Done when:* the table of tap counts exists with before and after, and each reduced operation was tried on the
      phone. Every gesture still has a button path (SYSTEM.md).
- [ ] **D7 Close the phase.** Re-measure with `tools/perf/measure.sh` against the Phase 3 numbers; update
      `ANDROID_VS_DESKTOP.md`; walk `DONE.md` for each changed component.
      *Done when:* the numbers are not worse, accessibility checks (contrast, touch targets 48 dp, screen reader labels)
      were repeated on the changed screens, and the owner agrees.

**Gate 4B:** the owner has approved the look on the main screens, nothing got slower, and no behaviour was lost.

### Phase 5 - Sync (not started)

Follow `SYNC.md` and the Sync Phases in `OS11_Android_Phases_and_Tasks.md` (S1 engine against a mock desktop, S2 LAN
transport and pairing, S3 real desktop, blobs, hardening). Prerequisites, all of them:

- [ ] Gates 1-4 met and both schemas frozen except through a `sync_schema_version` bump. (Phase 4B, look and feel, is
      recommended first but is not a prerequisite: it does not touch the schema and can follow sync if it runs long.)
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

- [ ] Fix `MIGRATION_1_2` and its test `MigrationTest.migration_1_2_executes_ddl_for_version_history` (failing since
      before this plan). Found 2026-11-11: the migration does not create `version_history`, tries to add
      `sync_queue.retry_count` (already in version 1, SQLite would refuse) and adds `last_attempt_at` (in neither
      schema), so a real version 1 database could not upgrade. Probably no install is at version 1; confirm, then
      rewrite it with `migration()` or delete it with a decision recorded.
- [ ] `tasks_fts` and its triggers are created only in `onCreate`. A database created before they existed has no search
      index. Not known whether the real phone is affected (its database cannot be read without an export). Consider
      creating them in `onOpen` the way the partial indexes now are.
- [ ] Clear the 11 pre-existing Spotless violations in one formatting-only commit, so the check can pass.
- [ ] Delete the merged local branches (`fix/replace-upsert-cascade`, `fix/task-sheet-typing`, `perf/quick-wins`).
- [ ] Check whether the repo-root `temp/` folder (contains `.bak` copies) is tracked; if so, remove it.
- [ ] Add tests for the leaf-table `REPLACE` upserts left unchanged on purpose (reminders reset fired state on edit).
- [ ] `MainActivity` still uses `collectAsState` with `initial =`; revisit if it shows up in a trace.
