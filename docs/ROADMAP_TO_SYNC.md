# OS11 Roadmap: from today to sync

The simple view. Tick a box (`- [x]`) only when the task is really finished and checked.
The detailed working plan, with the exact "done when" rules for each task, is `docs/IMPROVEMENT_PLAN.md`.

Last updated: 2026-11-10 (after Phase 3)

**Sync costs nothing.** It works directly between your phone and your computer over your own Wi-Fi.
No cloud, no subscription, no outside service. Both devices must be on the same network when they sync.

---

## Phase 1: Put the fixes on your real phone  (DONE)

- [x] Fix the bug that deleted a task's subtasks and tags whenever the task was edited
- [x] Build a test copy of the app with about 2,000 fake tasks (so your real data is never used for testing)
- [x] Typing in a task no longer saves on every keystroke
- [x] Remove debug logging, make tab changes faster, add loading states
- [x] Install the fixed app on your phone without losing your data

---

## Phase 2: Make every button actually work

Goal: every task screen behaves like Inbox does.

- [x] **Shared task sheet.** One detail sheet and one long-press menu, used by all 11 task screens
  - [x] Inbox
  - [x] My Day, Planned, Project, Area
  - [x] Important, All Tasks, Completed
  - [x] Bucket (Anytime / Someday / Waiting For), Tag detail, Search
- [x] Fix: lists did not refresh after you changed something
- [x] Commit the 10-screen migration
- [x] **Reminders.** Setting a reminder on a task really notifies you, and survives an app restart
- [x] **Repeat.** Set "every day / week / month / custom"; completing a task creates exactly one next copy
- [x] **Move to.** Move a task into an area or project (subtasks move with it)
- [x] **Scheduling everywhere.** Swipe to set a date, add to My Day, mark as waiting-for on every list
- [x] **Pomodoro from a task.** Start a focus session straight from a task
- [x] **Clean up leftovers.** Real mic icon in Quick Add, hide the debug menu in the release app, board "add" asks for a name, fix the wrong counts and texts in Settings
- [x] **Manage areas and projects.** Rename, change color and icon, move a project, delete with Undo
- [x] **Notification history.** Fired reminders show up in the notification center
- [x] **Final check.** Go through every screen and every action; confirm speed is no worse than before

**Phase 2 is finished when:** no button does nothing, and you have used the app and agree.

---

## Phase 3: Speed  (measure first, only fix what the numbers justify)

- [x] Start-up speed profile: measured, and the one that ships already gives the best possible result, so no new one is needed (the fake one in the code is deleted)
- [x] Why the screen draws about 200 frames after a tap: it is Android's normal button ripple (Google's own Clock app does the same); cheap and harmless
- [x] Database slow spots: measured, none slow enough to change
- [x] Replace the invented speed numbers in the docs with real measured ones
- [x] Save the measuring script so anyone can repeat the test

**Phase 3 is finished when:** speed is the same or better, and the docs tell the truth.

---

## Phase 4: Make Android match the desktop

### Decisions (needed before sync)
- [x] Default IDs: Android adopts the desktop's fixed IDs (`ws_default`, `area_default`)
- [x] What syncs first: tasks, projects, areas, tags, reminders, attachments. Goals and Pomodoro history stay on each device at first
- [x] Date format: one standard format (ISO 8601 UTC)
- [ ] **Your ranked list:** which desktop features matter most to you (I will give you a short list to rank)

### Database change (careful, needs a backup and your review)
- [ ] Take a fresh export of your data from the app (Profile menu, Settings, Data, Export JSON). Do this before the update: once your phone has the new database, an older build cannot open it, so the export is the only way back
- [x] Switch the default IDs to the desktop's fixed IDs, with a safe migration (built 2026-11-11, not on your real phone yet)
- [x] Test the migration on a database shaped like yours (the 2,000-task test copy of the app upgraded with nothing lost; testing it also found and fixed a crash that any future database update would have caused)
- [ ] You review and approve before it goes on your real phone

### Features (in the order you choose)
- [ ] Group by (time, tag, project, area, priority)
- [ ] Search inside a list, with highlighting
- [ ] More info on task rows (repeat, waiting-on, counts)
- [ ] My Day suggestions
- [ ] Month calendar in Planned
- [ ] Goals (the desktop's newer goals model): built and tested in code on 2026-11-11, with your existing goals converted rather than dropped. Not yet checked on a phone and not yet on your real phone
- [ ] Custom groups
- [ ] Fuller dashboard
- [ ] Backup list and restore
- [ ] Weekly review
- [ ] Pin areas and projects
- [ ] Import files exported from the desktop

**Phase 4 is finished when:** the features you ranked are built, or you chose to postpone them.

---

## Phase 4B: Look and feel (added at your request)

Why it is its own phase: Phase 4 changes your data and adds screens. This phase changes how every screen looks. Doing it
right after Phase 4 means the new screens get the new look too, and a visual change can never get in the way of a
database change. It does not touch the database, so it is **recommended before sync but not required**: if it takes long,
it can happen after sync. Each step is shown to you with before and after pictures, and nothing goes on your real phone
without your approval.

### Your decisions (I will show pictures, not ask in the abstract)
- [ ] Keep the desktop's look, or let the phone look different where that works better on a small screen?
- [ ] Dark only, or also a light theme (or follow the phone's setting)?
- [ ] Bundle the Inter font (a small open-licence font file), or keep the phone's own font?
- [ ] Which screens first (suggested: My Day, Inbox, the task row, the task sheet)

### The work
- [ ] **Theme:** colours, spacing, corner radii, in one place, with a text-contrast check
- [ ] **Font:** the chosen font everywhere, still readable at the largest font sizes
- [ ] **Components:** buttons, checkboxes, chips, sheets, dialogs, empty screens, the quick-add bar
- [ ] **Layout:** screen by screen, in your order, with before and after pictures
- [ ] **Fewer taps:** count the taps for everyday actions (add a task, complete, set a date, move, repeat, reminder, Pomodoro, find), then cut steps where it is cheap
- [ ] **Check:** nothing got slower (same speed test as Phase 3), nothing lost, accessibility checks repeated

**Phase 4B is finished when:** you have approved the look of the main screens, the app is no slower, and every action still works.

---

## Phase 5: Sync

### Getting ready (all of these before writing sync code)
- [ ] Phases 2, 3 and 4 finished, and the database design frozen (Phase 4B, look and feel, is recommended first but is not required)
- [ ] Desktop plan written (the desktop has no sync code yet) and its 15 required changes agreed
- [ ] The Android "outbox" of changes actually empties itself (today nothing empties it)
- [ ] Shared test cases written so both apps agree on how to merge changes
- [ ] Compare both databases one more time against the desktop as it is then

### Building sync
- [ ] **Step 1:** the sync engine, tested against a pretend desktop
- [ ] **Step 2:** the connection over Wi-Fi, and pairing the phone with the computer
- [ ] **Step 3:** sync with the real desktop app, including files and attachments
- [ ] **Step 4:** make it robust (bad Wi-Fi, interrupted sync, conflicts) and test thoroughly

**Phase 5 is finished when:** a change on the phone shows up on the computer and the other way round, with no lost data.

---

## Small cleanups (do when convenient)

- [ ] Fix the one test that already failed before our work (`MigrationTest`)
- [ ] Clear the 11 old code-style warnings in one tidy commit
- [ ] Delete old merged branches
- [ ] Check whether the `temp/` folder in the repo should be removed
- [ ] Settings > Modules shows two raw names ("collaboration", "companion_sync"); find out why
