# ADR-A14: One shared task interaction host for every task list screen

Status: Accepted (2026-11-10). The owner approved the approach as written. Open question 3 is settled: keep
conventional commits (`type(scope): subject`) and `type/short-name` branches, matching the repo's actual history.

## Context
The task detail sheet, the long-press actions sheet and their pickers work completely only on Inbox. The wiring lives
in `InboxScreen.kt` (`InboxDetailSheetDelegate`, `InboxActionsSheetDelegate`, plus date, priority and tag pickers and
the bulk bar). Ten other screens (My Day, Planned, Project, Area, Important, All Tasks, Completed, Bucket, Tag detail,
Search) each keep their own `selectedTaskFor*` state and pass `notes = null, subtasks = emptyList()` into
`TaskDetailSheet`, so notes, subtasks, tags, attachments, reminders and repeat are empty or dead there. Several actions
have no UI at all: nothing calls `ReminderService.createReminder`, `onRecurrenceRuleChange` is never passed,
`TaskService.moveTask` has no caller, and Inbox's bulk "Move" is an empty lambda. Swipe-left "When" is wired only in
Inbox, and `onStartPomodoro` / `onStartFocusMode` are never passed.

`TaskViewModel` already exposes nearly everything the sheets need: detail state (task, subtasks, tags, attachments),
actions state, title/notes/date/priority edits, subtasks, tags, attachments, duplicate, indent/outdent/promote, trash,
selection and bulk operations including `bulkMove(areaId, projectId, sectionId)`.

## Decision
1. Add a `TaskInteractionHost` in `ui/features/task/`, split Route/Screen as SYSTEM.md section 3 requires:
   - `TaskInteractionRoute` obtains `TaskViewModel` via `hiltViewModel()`, collects its state with
     `collectAsStateWithLifecycle()`, and passes plain values and lambdas down.
   - `TaskInteractionHost` is stateless and previewable. It renders the detail sheet, the actions sheet and every
     picker (date, priority, tag, and the new Move to, reminder time and repeat pickers).
2. Screens get a tiny handle from `rememberTaskInteractions()` with `openDetail(taskId)` and `openActions(task)`, call
   it from their row callbacks, and place the host once at the bottom of the screen. They delete their own
   `selectedTaskForDetail` / `selectedTaskForActions` state and their duplicated sheet code.
3. All writes go ViewModel -> service -> repository through `TrackedWriter`. Move, When, waiting-for, bucket and
   recurrence changes go through `TaskSchedulingService` (ARCHITECTURE rule 15). The ViewModel holds no business rules.
   One-shot results (Undo snackbar, errors) use an effects channel, not booleans in state.
4. Inbox migrates first: its private delegates are extracted into the host, so parity with today's behaviour is proven
   before any other screen changes. Then My Day, Planned, Project, Area, Important, All Tasks, Completed, Bucket, Tag
   detail, Search, one commit per screen group.
5. `TaskViewModel` is not refactored in this phase (SYSTEM.md: no drive-by refactors). Each screen keeps its own list
   ViewModel; detail and actions state lives only in the host's `TaskViewModel`, so the database stays the single
   source of truth and nothing is duplicated.

## Alternatives considered
- **Copy the Inbox wiring into each of the ten screens.** This is roughly today's state, and it is why they drifted.
  Rejected: ten places to fix every bug.
- **Detail as a navigation destination.** Rejected: ARCHITECTURE.md fixes the detail view as a full-height bottom sheet
  over the current screen.
- **Split `TaskViewModel` into list and detail ViewModels first.** Cleaner, but it is a refactor with no user-visible
  gain. Deferred until the host exists and the real seams are clear.

## Consequences
- One place to test, fix and extend task interactions; each screen shrinks.
- Every new composable needs a `@Preview` in the dark theme (DONE.md), tokens only, 48dp targets and semantics, and
  every gesture action needs a visible alternative (swipe-left "When" also lives in the actions sheet).
- Reversible actions (move, change date, complete) show an Undo snackbar and no confirmation. Only irreversible ones
  (permanent delete) confirm.
- The host is a hub: watch file size and split files over about 400 lines.
- Each screen holds its own `TaskViewModel` instance; its list flow is `WhileSubscribed`, so an unobserved flow costs
  nothing.

## Questions for the owner
1. Is migrating in the order above right, or is a different screen more important to you first?
2. "Move to" picker: a bottom sheet showing Inbox, then Areas with their Projects underneath, with a search field.
   Acceptable, or do you want something else?
3. Commit and branch naming: SYSTEM.md section 9 says `Phase N: <feature> - <one line>` and branch `phase-N/<feature>`,
   but recent history uses conventional commits (`feat(scope): ...`). Which should new work follow?
