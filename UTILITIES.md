# OS11 Android - Utilities Registry

> Check here BEFORE writing any component, helper, or domain function.
> If it is not here, it does not exist yet. If it is here, use it; do not write a second one.
> Updated at the end of every session that creates something reusable (DONE.md section 8).

**Status: empty.** Nothing is built yet. The tables below show the shape and the planned entries from the phases doc. A planned entry is a promise of where something will live, not code that exists. Mark an entry **Built** only when it is merged and tested.

**Row format:** `Name | Location | One-line purpose | Phase | Status`

---

## Do NOT Create a Duplicate Of

Each of these exists exactly once. A second copy is a bug.

| Item | The one place |
|---|---|
| Writing to synced tables | `TrackedWriter` |
| Applying remote changes | `ApplyRemoteWriter` |
| Scheduling fields (`bucket`, `waiting_*`, `follow_up_*`) | `TaskSchedulingService` |
| Time source | `Clock` (injected) |
| ID generation, UUIDv5 | `IdGenerator` (injected) |
| Hybrid logical clock | `Hlc` in `:domain` |
| Field merge | `mergeField` in `:domain` |
| Fractional ordering | `FractionalIndex` in `:domain` |
| NLP parsing | `NlpParser` in `:domain` |
| Recurrence expansion | `RecurrenceEngine` in `:domain` |
| Tokens (colors, spacing, radius, type, motion) | `Tokens.kt` |
| Haptics | `OS11Haptic` helper |
| Reduced-motion check | `rememberReducedMotion()` |
| Reorderable list behavior | one shared `ReorderableTaskList` |
| Task row | `TaskRow` |
| Bottom sheet container | `OSSheet` |
| Undo and Snackbar bridge | `UndoManager` |
| Note HTML sanitizer | `NoteSanitizer` |
| Secret storage | `SecretStore` |
| Error mapping to user messages | `AppError.toMessage()` |
| Debounced saving of typed text | `DebouncedDraft` / `rememberDebouncedDraft` |
| Task detail sheet, actions sheet and single-task date picker on a task screen | `TaskInteractionHost` (screen gets `rememberTaskInteractions`, calls `openDetail` / `openActions` / `openDatePicker`) |

---

## Domain Functions (`:domain`)

| Name | Location | Purpose | Phase | Status |
|---|---|---|---|---|
| `Clock`, `SystemClock`, `TestClock` | `domain/time/Clock.kt` | Deterministic time abstractions for domain and tests. `today(dayStartsAt, zone)` is the user's date in the device's zone (midnight unless a day start is passed); `localDate()` is the calendar date, used for the next date of a recurring task | 3 | Built |
| `DayBounds` | `domain/time/DayBounds.kt` | A local day's first and last moment as stored (UTC) timestamps, and the local day of a stored timestamp | 12 | Built |
| `Hlc`, `DefaultHlcClock` | `domain/logic/sync/Hlc.kt` | Parse, format, compare, tick, receive hybrid clocks (<13 wall>-<4 counter>-<8 dev>) | 3 | Built |
| `mergeField`, `MergeResult` | `domain/logic/sync/Merge.kt` | Per-field last-write-wins by merge group with tombstone resurrection rules | 3 | Built |
| `MergeGroups` | `domain/logic/sync/MergeGroups.kt` | Field-to-group table from SYNC.md section 5 | 3 | Built |
| `Change`, `FieldWrite`, `Operation` | `domain/logic/sync/Change.kt` | Wire and outbox types, serializable via kotlinx.serialization | 3 | Built |
| `FractionalIndex` | `domain/logic/ordering/FractionalIndex.kt` | Fractional indexing `between`, `atStart`, `atEnd` with 53-bit mantissa precision safety | 3 | Built |
| `TaskValidation` | `domain/logic/validation/TaskValidation.kt` | Title, dates, bucket/due_date conflict, bounds, and priority rules | 3 | Built |
| `DependencyCycleCheck` | `domain/logic/validation/CycleChecks.kt` | Direct and transitive task dependency cycle detection (DFS) | 3 | Built |
| `ParentCycleCheck` | `domain/logic/validation/CycleChecks.kt` | Subtask nesting cycle detection (DFS) | 3 | Built |
| `NlpParser` | `domain/nlp/NlpParser.kt` | Quick Add text to structured fields | 7 | Planned |
| `RecurrenceEngine` | `domain/logic/recurrence/RecurrenceEngine.kt` | Next occurrence, fixed and after-completion, RFC 5545 | 11 | Built |
| `SchedulingTransitions` | `domain/logic/scheduling/SchedulingTransitions.kt` | The 27-row bucket/waiting transition table (ADR-0010) | 11 | Built |
| `DayPlanLayout` | `domain/dayplan/DayPlanLayout.kt` | Snap, clamp, lane assignment for overlapping blocks | 13 | Planned |
| `DeterministicIds` | `domain/id/IdGenerator.kt` | The desktop's literal default ids (`ws_default`, `area_default`) and RFC 4122 UUIDv5 for recurring occurrences | 3 | Built |
| `defaultIdMigrationStatements` | `app/data/db/migrations/Migrations.kt` | The SQL of migration 2 -> 3 (default ids), shared by both Room `migrate` overloads and the test | 4 | Built |
| `AppResult`, `AppError` | `domain/result/AppResult.kt` | Typed Result error model for all fallible operations | 4 | Built |

## Application Services (`:app`)

| Name | Location | Purpose | Phase | Status |
|---|---|---|---|---|
| `TrackedWriter` | `data/sync/TrackedWriter.kt` | Room transaction = data row + field clocks + outbox + history + hooks + cascade tombstones | 3 | Built |
| `DatabaseInitializer` | `data/db/DatabaseInitializer.kt` | Deterministic seed generator for default workspace, area, settings, modules | 3 | Built |
| `SeedGenerator` | `data/seed/SeedGenerator.kt` | Benchmark dataset generator for 1,000 and 5,000 tasks | 3 | Built |
| `ApplyRemoteWriter` | `data/sync/ApplyRemoteWriter.kt` | Remote changes through merge | S1 | Planned |
| `TaskService` | `service/task/TaskService.kt` | Task aggregate application use cases with undo tokens | 4 | Built |
| `ProjectService` | `service/project/ProjectService.kt` | Project lifecycle and section use cases | 4 | Built |
| `AreaService` | `service/area/AreaService.kt` | Area lifecycle use cases | 4 | Built |
| `TagService` | `service/tag/TagService.kt` | Tag management use cases | 4 | Built |
| `ReminderService` | `service/reminder/ReminderService.kt` | Reminder scheduling, next alarm arming, post-commit reconciliation | 11 | Built |
| `PomodoroService` | `service/pomodoro/PomodoroService.kt` | Pomodoro session tracking use cases | 4 | Built |
| `GoalService` | `service/goal/GoalService.kt` | Goals: objectives, key results, check-ins, habit ticks, linking work, Undo | 4 | Built |
| `OkrCalculator`, `OkrProgress`, `OkrStatus`, `OkrDates`, `OkrValidation` | `domain/logic/okr/` | Every goal figure (progress, health, pace, check-in due, list state); shared vectors `okr_vectors.json` | 4 | Built |
| `SettingsService` | `service/settings/SettingsService.kt` | App preferences use cases | 4 | Built |
| `SearchService` | `service/search/SearchService.kt` | FTS5 task search use cases | 4 | Built |
| `ExportService` | `service/export/ExportService.kt` | JSON/CSV export orchestration | 4 | Built |
| `TaskSchedulingService` | `service/task/TaskSchedulingService.kt` | Sole writer of scheduling fields (Rule 15), bucket moves, waiting, recurrence | 11 | Built |
| `UndoManager` | `service/undo/UndoManager.kt` | Service-level 100-entry undo stack and Snackbar bridge | 4 | Built |
| `ImportService` | `service/data/` | JSON/CSV import round trip | 17 | Planned |
| `BackupService` | `service/data/` | Daily ZIP backup | 17 | Planned |
| `NoteSanitizer` | `service/note/NoteSanitizer.kt` | Jsoup-based HTML sanitizer preserving TipTap attributes | 5 | Built |
| `TaskTreeFlattener` | `ui/features/task/TaskTreeFlattener.kt` | Tree flattener on Dispatchers.Default for LazyColumn | 5 | Built |
| `SecretStore` | `platform/security/SecretStore.kt` | Keystore-backed AES-256-GCM secret storage | 4 | Built |
| `DeferredStartupManager` | `platform/startup/DeferredStartupManager.kt` | Post-first-frame deferred background initializations | 4 | Built |
| `AlarmScheduler` | `platform/alarms/AlarmScheduler.kt` | Exact alarm manager wrapper for single next-alarm arming | 1 | Built |
| `NotificationService` | `service/notification/NotificationService.kt` | In-app notification center & platform dispatch orchestration | 9 | Built |

## Repository Methods

Record query methods here as they are written, grouped by repository, so a new query is not written when one exists.

| Repository | Method | Returns | Phase | Status |
|---|---|---|---|---|
| `TaskRepository` | `observeById(id)` | `Flow<TaskEntity?>` | 3 | Built |
| `TaskRepository` | `getById(id)` | `TaskEntity?` | 3 | Built |
| `TaskRepository` | `observeAllSlim()` | `Flow<List<SlimTask>>` | 3 | Built |
| `TaskRepository` | `observeInboxSlim()` | `Flow<List<SlimTask>>` | 3 | Built |
| `TaskRepository` | `observeByProjectSlim(projectId)` | `Flow<List<SlimTask>>` | 3 | Built |
| `TaskRepository` | `observeByAreaSlim(areaId)` | `Flow<List<SlimTask>>` | 3 | Built |
| `TaskRepository` | `observeSubtasksSlim(parentId)` | `Flow<List<SlimTask>>` | 3 | Built |
| `TaskRepository` | `observeMyDaySlim(date)` | `Flow<List<SlimTask>>` | 3 | Built |
| `TaskRepository` | `observeTasksByTagSlim(tagId)` | `Flow<List<SlimTask>>` | 9 | Built |
| `TaskRepository` | `observeBucketSlim(bucket)` | `Flow<List<SlimTask>>` | 11 | Built |
| `TaskRepository` | `observeWaitingSlim()` | `Flow<List<SlimTask>>` | 11 | Built |
| `TaskRepository` | `getWaitingTasks()` | `List<TaskEntity>` | 11 | Built |
| `TaskRepository` | `getTasksByBucket(bucket)` | `List<TaskEntity>` | 11 | Built |
| `TaskRepository` | `observeTrashSlim()` | `Flow<List<SlimTask>>` | 3 | Built |
| `TaskRepository` | `observeActiveTaskCount()` | `Flow<Int>` | 3 | Built |
| `TaskRepository` | `saveTask(task)` | `TaskEntity` | 3 | Built |
| `TaskRepository` | `trashTask(id)` | `Unit` | 3 | Built |
| `TaskRepository` | `restoreTask(id)` | `Unit` | 3 | Built |
| `TaskRepository` | `deletePermanently(id)` | `Unit` | 3 | Built |
| `WorkspaceRepository` | `observeAll()`, `getById(id)`, `save(workspace)` | Workspace queries | 3 | Built |
| `AreaRepository` | `observeAll()`, `getById(id)`, `save(area)`, `delete(id)` | Area queries | 3 | Built |
| `ProjectRepository` | `observeAll()`, `observeByArea(areaId)`, `getById(id)`, `save(project)`, `delete(id)` | Project queries | 3 | Built |
| `SectionRepository` | `observeByProject(projectId)`, `getByProject(projectId)`, `getById(id)`, `save(section)`, `delete(id)` | Section queries | 10 | Built |
| `TagRepository` | `observeAll()`, `getById(id)`, `getByName(name)`, `observeTagsForTask(taskId)`, `getTagsForTasks(taskIds)`, `observeTagsForTasks(taskIds)`, `observeChildTags(parentId)`, `getChildren(parentId)`, `getTaskCountForTag(tagId)`, `getTasksForTag(tagId)`, `save(tag)`, `delete(id)`, `addTagToTask(taskId, tagId)`, `removeTagFromTask(taskId, tagId)`, `repointTasks(fromTagId, toTagId)`, `repointChildTags(oldParentId, newParentId)` | Tag queries, hierarchy & batch loading | 9 | Built |
| `DependencyRepository` | `getDependenciesForTask(taskId)`, `getAllDependencyPairs()`, `observeAllDependencyPairs()`, `addDependency(...)`, `removeDependency(...)` | Dependency queries & cycles | 10 | Built |
| `MilestoneRepository` | `observeByProject(projectId)`, `getByProject(projectId)`, `getById(id)`, `save(milestone)`, `delete(id)` | Milestone queries | 10 | Built |
| `ReminderRepository` | `observeByTask(taskId)`, `getById(id)`, `getPendingReminders(nowIso)`, `getDeviceState(reminderId)`, `markTriggered(id, atIso)`, `snoozeReminder(id, newIso)`, `save(reminder)`, `delete(id)` | Reminder queries & device state | 11 | Built |
| `AttachmentRepository` | `observeByTask(taskId)`, `getById(id)`, `save(attachment)`, `delete(id)` | Attachment queries | 3 | Built |
| `CommentRepository` | `observeByTask(taskId)`, `save(comment)` | Comment queries | 3 | Built |
| `PomodoroRepository` | `observeAll()`, `observeByTask(taskId)`, `save(session)` | Pomodoro queries | 3 | Built |
| `OkrRepository` | observe objectives, key results, check-ins, ticks, work; save, snapshot, delete, restore | Goal storage (device-local, no sync outbox) | 4 | Built |
| `SettingsRepository` | `observeAll()`, `getByKey(key)`, `set(key, value)`, `delete(key)` | Setting queries | 3 | Built |
| `ModuleRepository` | `observeAll()`, `observeEnabled()`, `setModuleEnabled(id, enabled)` | Module queries | 3 | Built |
| `NotificationRepository`| `observeRecent()`, `observeUnreadCount()`, `markAsRead(id)`, `markAllAsRead()`, `clearAll()`, `recordNotification(history)` | In-app notification center queries & mutation | 9 | Built |
| `HistoryRepository` | `observeByTask(taskId)`, `purgeOlderThan(cutoffIso)` | Task history queries | 3 | Built |
| `SearchRepository` | `searchTasks(query, limit)` | FTS5 ranked tasks | 3 | Built |
| `CountsRepository` | `observeBrowseCounts(today)` | Single-query browse badge counts | 3 | Built |
| `DashboardRepository` | `observeOverviewStats()`, `observePriorityDistribution()`, `observeDailyCompletions()` | Aggregate analytics queries | 14 | Built |

## Shared Composables (`ui/components/`)

| Name | Purpose | Phase | Status |
|---|---|---|---|
| `OSButton`, `OSIconButton` | Pill buttons with 48dp hit area, no outline; Primary, Secondary (chip surface), Danger, Ghost | 2, restyled 4B D4 | Built |
| `OSCheckbox` | Circle, 24dp visual, 48dp target; the tick draws itself, spring fill, one ring pulse; reduced motion shows the end state | 2, restyled 4B D4 | Built |
| `OSTextField`, `OSSearchField` | Text input | 2 | Built |
| `OSSheet` | Modal bottom sheet container | 2 | Built |
| `OSGlassMenu` | Translucent menu surface | 2 | Built |
| `OSChip`, `OSTagChip`, `OSTagDot`, `OSPriorityBar` | Pill chips; a tag as its shape plus its name; the priority bar is kept for Day Plan, board cards and the picker | 2, restyled 4B D4 | Built |
| `osPriorityMark`, `osPriorityMarkColor` | The `!`, `!!`, `!!!` mark in front of a task title (medium, high, critical; low shows none) | 4B D4 | Built (`OSPriorityBar.kt`, tested by `PriorityMarkTest`) |
| `OSProjectGlyph` | A project's progress as a rounded square that fills from the bottom (never a circle, so it cannot be mistaken for a task) | 4B D4 | Built; used on Browse (D5) |
| `OSIcons` | The boards' outline icons (sun, tray, calendar, bullets, search, person, plus, star, layers, archive, clock, grid, check circle, chevron), 24dp, 1.8 stroke, tint with `Icon(tint)` | 4B D5 | Built |
| `WeekDayStrip`, `DayMarker` | The week as seven day columns (short weekday, day circle, up to three marks); the board's Planned strip. The older `WeekStrip` (month header and arrows) is still used by the Project calendar view | 4B D5 | Built; Planned |
| `QuickAddSheet` (Add Task panel), `AddTaskChipBar`, `PreviewPills`, `TokenHighlight`, `QuickAddFormat` | The keyboard-docked Add Task panel: coloured parsed words, pills for what was found, one bar of @ / # / date / priority / mic chips | 4B D5/D6 | Built; `QuickAddFormat` tested |
| `OSBackBar`, `OSMoreButton` | The strip above a pushed screen's card: a back chevron on the left and a "more" button on the right | 4B D5 | Built; Project |
| `ProjectHeaderCard`, `ProjectCompactTitle`, `ProjectActionsMenu` | The Project screen's area-tinted card with progress, its slim title for the other views, and the menu with the views and actions | 4B D5 | Built |
| `OSScreenActions`, `OSLargeTitle` | The strip above a screen's title (search and profile, optional back chevron and extra control) and the large title with one quiet line under it, as on the boards | 4B D5 | Built; My Day, Inbox, Planned |
| `OSActionButton`, new `OSIcons` (Bell, Palette, Database, Lock, Info, Tag, Battery, Trash, Edit, Check, Target, Gear, Link, Reset, Skip, Pause, Play, ArrowRight), `GoalHeader`, `highlighted` | A round header button, the extra outline icons, the top of the goal page, and the Search match highlight | 4B D5 | Built; `highlighted` tested |
| `FreshStartSheet`, `FreshStartActions` | The midnight prompt about yesterday's open tasks: sun and date, large title, the tasks, three buttons | 4B D5 | Built; text in `MyDayFormat` tested |
| `GoalCard`, `goalsSubtitle`, `goalMeta`, `stateTone` | One goal on the Goals list: area-colour ring with percent, state pill, a bar per key result, Check in button; the text helpers under it | 4B D5 | Built; helpers tested |
| `OSListHeader`, `countText` | `OSScreenActions` plus `OSLargeTitle` in one call for a list screen that is not a tab (Someday, Important, All Tasks, Completed, area, tag, Trash); `countText` makes "No tasks", "1 task", "12 tasks" | 4B D5 | Built; `countText` tested |
| `InboxTriageCard`, `InboxRouting`, `InboxFormat` | The Inbox's top task on a card with four routing chips, and the "Captured 2h ago" / "n to sort" text | 4B D5 | Built; tested by `InboxFormatTest` |
| `OSInlineAddRow` | The quiet add row at the end of a list: a plus in the ring's place, then a field; Done on the keyboard adds | 4B D5 | Built; My Day and task-sheet subtasks |
| `doneDescription`, `selectDescription` | What a check circle says to a screen reader: "Mark <task> done" / "not done", "Select <task>" / "Deselect <task>". Pass it as `OSCheckbox(contentDescription = ...)` | 4B D7 | Built; used on every task check circle |
| `NavHostController.openTab` | The bottom-bar tap: keeps a tab's place from a tab list, and from a screen that is not a tab list first drops back to My Day so the tab shows its list | 4B D7 | Built; `ShellTabNavigationTest` runs it on a real nav controller |
| `TaskDetailFormat`, `SheetBreadcrumb` | Pure text helpers for the task sheet: "Today / Tomorrow / Mon 16 Nov" with time, goal label split, area and project line | 4B D5 | Built, tested by `TaskDetailFormatTest` |
| `OSTagShape` | Color-blind safe geometric shape silhouette mapping | 9 | Built |
| `OSPriorityPicker`, `OSPriorityPickerSheet` | Priority picker inline row and bottom sheet with critical pulse | 9 | Built |
| `TagPickerSheet` | Nested tag search, selection, and inline tag creation sheet | 9 | Built |
| `OSSnackbarHost`, `OSSnackbar` | Snackbar with Undo | 2 | Built |
| `OSEmptyState` | Empty state | 2 | Built |
| `OSProgressRing`, `OSProgressBar` | Progress indicators via Canvas | 2 | Built |
| `OSDatePickerSheet`, `OSTimeList` | Date and time selection | 2 | Built |
| `OSSwitch`, `OSSegmented` | Settings and view controls; `OSSegmented` stacks its options one under another at a system text size of 1.5x or more | 2 | Built |
| `OS11AppShell` | Edge-to-edge shell, top bar, bottom bar, FAB | 2 | Built |
| `ComponentGalleryScreen` | Visual component audit harness | 2 | Built |
| `TaskRow` | The one task row | 5 | Built |
| `TaskList` | LazyColumn with stable keys and content types | 5 | Built |
| `TaskDetailSheet` | Progressive disclosure task detail modal | 5 | Built |
| `TaskActionsSheet` | Long-press action set | 5 | Built |
| `TaskSortFilterSheet` | Task sort and filter bottom sheet | 5 | Built |
| `NoteEditor` | Rich text markdown/HTML note editor | 5 | Built |
| `ReorderableTaskList` | Shared reorder behavior with drag-drop and fractional indexing | 8 | Built |
| `TaskBulkActionBar` | Floating bottom action bar for multi-select bulk operations | 8 | Built |
| `ParsePreviewChips` | Quick Add parse preview chips (dates, priority, area, project, tags, recurrence, pomodoros) | 7 | Built |
| `QuickAddSheet` | Quick Add modal sheet with live NLP, autocomplete, voice input, enter retention | 7 | Built |
| `SearchScreen` | FTS5 prefix search screen with grouped actions, tasks, snippets, and recents | 7 | Built |
| `NlpParser` | Offline deterministic NLP parser for dates, times, priority, tags, recurrence, pomodoros | 7 | Built (in `:domain`) |
| `ProjectListView` | Collapsible, reorderable sections, section actions, tasks in sections | 10 | Built |
| `ProjectBoardView` | Column pager of sections, cross-column move, horizontal tabs | 10 | Built |
| `ProjectTimelineView` | Read-only scrollable timeline with zoom toggle (2 or 4 weeks), milestones & dependencies | 10 | Built |
| `ProjectCalendarView` | Project calendar reusing WeekStrip component | 10 | Built |
| `ProjectSectionDialogs` | Add and rename section dialogs | 10 | Built |
| `ProjectMilestonesSheet` | Milestone management modal sheet | 10 | Built |
| `ProjectDependenciesSheet` | Task dependencies manager with circular dependency cycle error card | 10 | Built |
| `ProjectService` | Project lifecycle, section CRUD, milestone CRUD, dependency cycle detection, CSV export | 10 | Built |
| `BucketTasksScreen` | Dedicated smart list screen for Anytime, Someday, and Waiting For lists | 11 | Built |
| `BatteryOptimizationGuidanceScreen` | Vendor battery-optimization guidance and system settings deep links | 11 | Built |
| `PomodoroScreen` | Pomodoro screen with ring gauge, linked task card, session dots, settings & task pickers | 12 | Built |
| `PomodoroPill` | In-app persistent pill bar indicating active Pomodoro status & remaining time | 12 | Built |
| `PomodoroService` | Exact alarm & timestamp-derived Pomodoro timer service with persistence & history | 12 | Built |
| `DayPlanScreen` | Vertical timeline (80dp/hr), side-by-side lanes, unscheduled pool sheet, thumb quick-adjust sheet | 13 | Built |
| `DayPlanLaneCalculator` | Interval graph coloring algorithm assigning overlapping day plan blocks to concurrent lanes | 13 | Built |
| `GoalsScreen`, `GoalDetailScreen` | Goals list with check-in and options, goal detail with key result cards, create/edit/check-in/link sheets | 4 | Built |
| `migration()` helper | Builds a Room migration that drops the partial indexes first and supports add-column-if-missing | 4 | Built |
| `DashboardScreen` | Analytics dashboard with stat cards, Canvas priority distribution, Canvas daily trend, Canvas activity heatmap | 14 | Built |
| `DashboardService` | Aggregate metric flows, date range normalization, 12-week heatmap grid generator, RFC 4180 CSV export | 14 | Built |
| `AttachmentStrip` | Horizontal scrolling attachment strip with Coil thumbnails, link sheet, and remove action | 15 | Built |
| `AttachmentService` | Attachment file copy, link attachment, metadata tracking, disk cleanup, and blob state updates | 15 | Built |
| `AttachmentStorageManager` | App-private storage manager, WebP thumbnail generation on IO, shareable URI generation, file removal | 15 | Built |
| `SettingsScreen` | Hub screen with navigation to Appearance, Notifications, Modules, Data, Privacy, and About | 16 | Built |
| `SettingsService` | Reactive settings flow, device-local module toggles, profile presets, appearance/security preferences | 16 | Built |
| `AppLockScreen` | Glass overlay lock screen for BiometricPrompt or PIN authentication | 16 | Built |

## Modifiers and Compose Helpers

| Name | Purpose | Phase | Status |
|---|---|---|---|
| `Modifier.os11MainPaneBackground` | Main pane surface (flat; draws a glow only if a palette sets one) | 2 | Built (compiled in `Tokens.kt`) |
| `os11Colors(dark, accent)`, `os11LightColors`, `os11DarkColors` | The two palettes, same token names | 4B D2 | Built (`Tokens.kt`) |
| `OS11ThemeMode` | Light / Dark / System, stored as `appearance_mode` | 4B D2 | Built (`Tokens.kt`) |
| `InterFontFamily`, `DisplayFontFamily` | Inter for all text, Bricolage Grotesque for screen titles and big numbers (both variable, bundled, sans-serif only) | 4B D3 | Built (`ui/theme/Fonts.kt`) |
| `contrastRatio(fg, bg)`, `os11ReadableOn(bg)`, `os11ResolveAccent(accent, dark)` | WCAG contrast, white-or-ink text on a fill, default-accent resolution | 4B D2 | Built (`Tokens.kt`; guarded by `ThemeContrastTest`) |
| `rememberReducedMotion()` | Reads the system animation scale | 2 | Built (in `ui/util/MotionUtil.kt`) |
| `OS11AnimationSpecs` | The 4 permitted animation sites and shared specs | 2 | Built (in `ui/theme/Motion.kt`) |

## Platform Helpers (`platform/`)

| Name | Purpose | Phase | Status |
|---|---|---|---|
| `TrashPurgeWorker` | Daily 30-day trash purge background worker | 5 | Built |
| `AlarmScheduler` | Wraps `AlarmManager` for single next-alarm arming with fallback | 11 | Built |
| `ReminderActionReceiver` | Broadcast receiver for notification actions (Complete, Snooze) | 11 | Built |
| `BootReceiver` | Re-arms alarms on device boot or time changes | 11 | Built |
| `AlarmReceiver` | Dispatches reminder notifications when AlarmManager alarms fire | 11 | Built |
| `PomodoroReceiver` | Handles Pomodoro completion alarms & notification actions (pause, resume, stop, next) | 12 | Built |
| `OS11NotificationChannels` | Channel definitions and initialization | 9 | Built |
| `NotificationPlatformDispatcher` | Platform system notification dispatcher with permission checks | 9 | Built |
| `HapticsGateway` | Wraps `Vibrator`/`VibratorManager` respecting device-local `haptics_enabled` setting | 16 | Built |
| `AppLockManager` | App lock lifecycle state, background timeout check, and BiometricPrompt invocation | 16 | Built |
| `AppShortcutManager` | Dynamic launcher shortcut manager synchronizing with enabled modules | 16 | Built |
| `FilePicker` | SAF OpenDocument activity result launcher | 15 | Built |

---

## Added 2026-11-10

| Name | Location | Purpose | Phase | Status |
|---|---|---|---|---|
| `DebouncedDraft`, `rememberDebouncedDraft` | `ui/components/DebouncedDraft.kt` | Save typed text once, 400 ms after typing stops, and flush immediately when the editor leaves composition. Use for any text field that writes to the database | - | Built |
| `PerfDataSeeder` | `platform/startup/PerfDataSeeder.kt` | Seeds about 2,000 realistic tasks through `TrackedWriter` on first launch of the `perf` build only (`BuildConfig.PERF_SEED`) | - | Built |
| `TaskInteractionHost`, `TaskInteractions`, `rememberTaskInteractions`, `TaskInteractionContent` | `ui/features/task/TaskInteractionHost.kt` | One place that draws the task detail sheet, the long-press actions sheet and the single-task date picker, and forwards their actions to `TaskViewModel` (ADR-A14). A screen creates `rememberTaskInteractions(viewModel)`, calls `openDetail` / `openActions` / `openDatePicker` from its rows, and draws `TaskInteractionHost(...)` once. `TaskInteractionContent` is the stateless half (previews and tests). All eleven task screens use it (Inbox, My Day, Planned, Project, Area, Important, All Tasks, Completed, Bucket, Tag detail, Search). Pass `onSkipOccurrence` to offer "Skip this occurrence"; `supportsSelection = true` only on a screen with a multi-select bar; `visibleTasks` is the on-screen order, which Indent uses to find the row above | P2.1 | Done |
| `ReminderChoice`, `ReminderPresets`, `ReminderItem.toUiModel` | `ui/features/task/ReminderChoice.kt` | Turns "in 1 hour", "tomorrow 9 AM" or a picked date and time into the stored UTC instant (pure: caller passes now and the zone; refuses past times) and formats a stored instant for display | P2.2 | Done |
| `RecurrenceRules`, `RecurrenceUnit`, `RecurrencePickerSheet` | `ui/features/task/RecurrenceRules.kt`, `RecurrencePickerSheet.kt` | Builds and reads the simple repeat rules (`FREQ=...;INTERVAL=n`) and shows plain-word labels; the sheet picks a preset or a custom "every N units" | P2.3 | Done |
| `MoveTarget`, `MoveTargets`, `MoveToSheet` | `ui/features/task/MoveTarget.kt`, `MoveToSheet.kt` | The "Move to" list (Inbox, areas, their projects, search) and its bottom sheet; opened by `TaskInteractions.openMovePicker(ids)` | P2.4 | Done |
| `WaitingOnSheet` | `ui/features/task/WaitingOnSheet.kt` | Asks who a task is waiting on and when to follow up | P2.5 | Done |
| `LocalNavigateToRoute` | `ui/navigation/LocalNavigation.kt` | Lets a shared component open a screen without every screen passing a callback; provided by `OS11NavHost` | P2.6 | Done |
| `OSEditEntityDialog`, `OSConfirmDialog`, `OS_ENTITY_COLORS` | `ui/components/OSEntityDialogs.kt` | Name, icon and color editor for an area or project; a confirm dialog for deletes | P2.8 | Done |
| `OSMicIcon` | `ui/components/OSMicIcon.kt` | A microphone icon drawn in code (the core icon set has none; the extended set is a large dependency) | P2.7 | Done |
| `NewTaskDialog` | `ui/features/project/ProjectSectionDialogs.kt` | Asks for the name of a new task | P2.7 | Done |

**`PerfDataSeeder` is not a second `SeedGenerator`.** `SeedGenerator` (`data/seed/`) bulk-inserts through the DAOs for
tests and benchmarks: it creates no sync clocks or outbox rows and uses fixed October dates. `PerfDataSeeder` goes through
`TrackedWriter` on purpose (realistic write cost, sync metadata) and uses today-relative dates so My Day is populated.
Use `SeedGenerator` in tests, `PerfDataSeeder` for on-device measurement.

---

## Rules for this file

1. Add the entry in the same commit as the code.
2. Entries describe what exists, not what is hoped for. Planned items stay marked Planned.
3. When something is renamed or moved, fix its row in the same commit.
4. If two entries do nearly the same thing, merge them and update every caller. That is a refactor session.
