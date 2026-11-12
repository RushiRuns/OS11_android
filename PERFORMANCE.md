# OS11 Android - Performance

> Performance is a precondition, not a feature.
> These targets are rejection criteria. A change that breaks one is redesigned before it ships.

**Status of the numbers (corrected 2026-11-10).** The targets in the table below are proposals, scaled from the desktop targets (warm start, search under 150 ms, 60 fps interactions, RAM under 200 MB). They are not measurements. Earlier versions of this file, of `docs/QA_AND_SOAK_REPORT.md` and of an `androidTest` file (`MacrobenchmarkBaselines.kt`, now deleted) listed "measured" results and a fully ticked pre-ship checklist. None of that could be reproduced, so it has been removed. Only the numbers under "Measured Baselines" come from a real run, and each says how it was taken. The **reference device** is the owner's phone (model code A142, Android 16, 120 Hz screen). After a target has a real measurement it becomes a ratchet: it can tighten, never loosen.

I did not have the desktop PERFORMANCE.md, only references to it. If it states targets that conflict with these, desktop wins on shared concepts (search time) and this file wins on Android-only ones (startup, jank, battery).

---

## Targets

| Metric | Target | How measured |
|---|---|---|
| Cold start to first task visible | < 1.0 s | Macrobenchmark `StartupTimingMetric` (release-like build, reference device) |
| Warm start (process alive) to interactive | < 300 ms | Macrobenchmark |
| Scroll, 1,000-task list | No dropped frames at the device refresh rate, P90 frame time within budget | Macrobenchmark `FrameTimingMetric` |
| Tap to visible response | < 100 ms | Manual + trace |
| Single tracked write (data + clocks + outbox), P95 | < 20 ms | Instrumented timing test |
| Search, 5,000 tasks | < 150 ms keypress to results | Instrumented timing test |
| NLP parse per keystroke, P95 | < 30 ms | JVM benchmark + trace |
| Idle memory | < 150 MB | Android Studio profiler, release build |
| Memory with 5,000 tasks loaded and scrolled | < 200 MB | Profiler |
| Release install size, per-ABI split | < 25 MB | Bundletool |
| Wakeups outside alarms and WorkManager | 0 | `dumpsys batterystats`, 24 h idle |
| Sync: apply 1,000 incoming changes | < 2 s | Instrumented test |
| Sync: first full sync, 5,000 tasks over LAN | < 15 s | Real device test |

Performance is judged on a **release-like build** (R8 on, baseline profile installed). A debug build of a Compose app is slow by design and is never used to judge speed.

---

## Measured Baselines

### On the reference phone (real measurements)

Taken on the owner's phone (A142, Android 16, 120 Hz) with the **perf copy** (`com.os11.app.perf`: release settings, R8 on, about 2,000 seeded tasks). The protocol is section 3 of `docs/IMPROVEMENT_PLAN.md` and the script is `tools/perf/measure.sh`, so anyone can repeat it. A number only compares with another from the same phone, build type and data size.

| Metric | Value | Runs | Date |
|---|---|---|---|
| Cold start, `am start -W` TotalTime, median | about 500 ms (before the Phase 1 quick wins about 660 ms) | 10 | 2026-11-10, Phase 1 |
| Cold start, median | **247 ms** (range 226 to 270) | 7, first discarded | 2026-11-10, end of Phase 2 |
| Warm scroll, My Day, 90th percentile frame time | 11 to 13 ms before, **8 to 9 ms** after Phase 2 | 3 | 2026-11-10 |
| Warm scroll, Inbox, 90th percentile | 12 ms before, **9 and 12 ms** after | 2 | 2026-11-10 |
| First scroll right after a cold start, 90th percentile | 24 to 29 ms before, **9 ms** after | 3 | 2026-11-10 |
| Frames drawn while idle for 10 s | 0 | 1 | 2026-11-10 |
| Frames drawn in 3 s after a bottom-tab switch | about 200 (cause under investigation, see P3.2) | 4 tabs | 2026-11-10 |
| Writes to the database while typing in a task title | 1 per pause (was 1 per keystroke) | counted by test | 2026-11-10 |

**After Phase 4B, look and feel (2026-11-12, D7).** Same phone, the perf copy compiled to `speed-profile` after one launch, about 2,000 seeded tasks plus test leftovers (goals, Day Plan blocks), final accessibility build (`tools/perf/measure.sh`, then alternating installs on the same phone in the same session):

| Metric | Value | Runs |
|---|---|---|
| Cold start, `am start -W` TotalTime, median | **319 ms** (range 306 to 335) | 7, first discarded |
| First scroll right after a cold start, 90th / 99th percentile | 9 to 10 ms / 13 to 14 ms, 1 janky frame of about 3,500 | 3 |
| Warm scroll, My Day and Inbox, 90th / 99th percentile | 10 to 11 ms / 14 to 17 ms, 0 to 1 janky frames of about 3,350 | 12 passes (6 My Day, 6 Inbox, from the A/B below) |
| Frames drawn while idle for 10 s | 0 | 1 |
| Frames drawn in 3 s after a bottom-tab switch | 202 to 204 (the same Android ripple response as in Phase 3) | 4 tabs |
| Crashes or ANRs in the log during the run | 0 | |
| Perf APK size | 13,906,193 bytes (12,550,813 before the two fonts, +10.8 %; the fonts are stored uncompressed on purpose, see D3) | |

Is it slower than before? The absolute numbers cannot be compared with Phase 2 and 3 (247 ms cold start, 8 to 9 ms warm 90th percentile): the same D2 build that measured 268 ms on 2026-11-11 measures 326 to 331 ms on this phone today, and 11 to 12 ms (not 8 to 9) in warm scroll, so the phone is about 60 ms and 2 ms slower today whatever the app does. The fair comparison is the one made in the same session, alternating installs on the phone, the first run of each install thrown away:

| Build | Cold start median (11 runs) | Warm scroll 90th / 99th percentile (My Day and Inbox, 6 runs) |
|---|---|---|
| Before the visual work (the D2 build, old screens, new colours) | 331 ms, then 326 ms | 10 to 12 ms / 14 to 17 ms |
| Now (D7 build) | 311 ms, then 341 ms | 10 to 11 ms / 14 to 17 ms |

Within noise: nothing got slower. The D3 fonts and D5 screens add nothing measurable to start-up or scrolling.

One thing about the method changed: the screens' header strip is 4 dp taller (48 dp buttons), so the scroll test's swipe that started at y=500 began inside the header on Inbox and scrolled nothing in half of the passes (frame counts fell from about 3,350 to about 770 while the percentiles stayed the same). `tools/perf/measure.sh` now starts the swipe at y=800; the numbers above for warm scroll are from that.

**Compile level and the baseline profile** (same phone and perf copy, 2026-11-10, forced with `cmd package compile`; cold start median of 8 runs after discarding the first; first scroll 3 runs):

| Compile level | Cold start | First scroll, 90th / 99th percentile | Janky frames |
|---|---|---|---|
| No precompiled code (what no profile gives) | 365 ms | 11 to 16 ms / 44 to 57 ms | 1.3 to 2.2 % |
| The shipped hand-written `baseline-prof.txt` only (after a full profile reset) | 283 ms | 9 to 10 ms / 14 to 16 ms | 0.1 to 0.2 % |
| Everything precompiled (the ceiling for any profile) | 305 ms | 9 ms / 13 to 14 ms | 0.1 to 0.2 % |

So the profile that ships already reaches the ceiling and a generated one would add nothing measurable. A sideloaded APK stays at the "no precompiled code" numbers until Android's background compile has run.

**Database** (a temporary instrumented build, not committed): both the writer and the reader connection run with `synchronous=NORMAL`, `foreign_keys=ON` and WAL; the start-up seed inserts take 4.6 ms; a tracked write (40 star toggles) has median 6.2 ms, 90th percentile 17.8 ms, 95th percentile 19.0 ms, maximum 143 ms; the reminder reconcile after each write takes a median 2 ms (0 pending reminders).

**What the 200 frames after a tap are:** Android's normal response to a tap on a ripple button on this 120 Hz phone, also seen in Google's Clock app (204 frames, same test), about 3 ms of work per frame and no jank; not an OS11 problem (see P3.2 in the plan).

Not measured on a device yet (so no claim is made): warm start, search time on 5,000 tasks, memory, APK size per ABI, battery and wake-ups over 24 hours, sync speed. `Search5000BenchmarkTest` and `TrackedWriteBenchmarkTest` are timing tests that run on a computer with Robolectric; they guard against regressions there but are not phone numbers.

### Computer-only timing harness

`StartupTimingTest.kt` checks Architecture Rule 16 (nothing heavy on the start-up path) in Robolectric with an in-memory database. It runs on a computer, so its timings say nothing about the phone; its value is that the assertions fail if someone puts I/O on the start-up path.

---

## Mitigation Strategies

### Startup

**1. Startup path purity.** `Application.onCreate` initializes Hilt and nothing else. Sync, alarms, widgets, backup, trash purge, and attachment work start after the first frame. (ARCHITECTURE.md rule 16.)

**2. Splash handoff.** AndroidX SplashScreen holds until My Day has its first emission, with a hard cap, so the user never sees an empty list flash.

**3. Baseline Profile and Startup Profile** generated for the launch to My Day path and for scrolling the main list. Regenerated whenever the launch path changes. Without it, first run after install is noticeably slower.

**4. R8 full mode and resource shrinking** in release. No unused icons, no unused font weights.

**5. Lazy Hilt.** Heavy singletons (`SyncEngine`, `BackupService`, `AttachmentService`) are injected as `Lazy<T>` or `Provider<T>` where used, never eagerly in the startup graph.

### Database

**6. WAL, `synchronous = NORMAL`, sensible cache size**, set through the bundled driver's connection setup.

**7. Slim list projections.** List queries select only the columns a row shows. They never load `notes` (a potentially large HTML string). The detail sheet loads the full row.

**8. Partial indexes** that match the hot queries. The Inbox, bucket, and waiting indexes in SCHEMA.md exist so those smart lists never scan the task table.

**9. Counts are `COUNT` queries.** Badge counts never load rows. One query for all Browse badges, not one per row.

**10. No N+1.** Tags for the visible window of tasks come from one batched query (`IN` over visible IDs) or one join, not one query per row.

**11. Paging 3 for unbounded lists:** All Tasks, Completed, Trash, search results. Bounded smart lists (My Day, Inbox, Important) load directly.

**12. Tracked write overhead stays small.** Field clock upserts for one write go in one multi-row statement. The outbox payload carries only changed groups.

**13. Sync applies in batches.** One transaction per incoming batch. Room invalidation fires once per table at commit, so a 200-change batch causes one UI emission per affected table, not 200.

### UI

**14. Lazy lists done properly:** stable `key`, `contentType`, immutable UI models, no unstable `List` parameters. Subtask tree flattening runs on `Default`, not on the main thread.

**15. Read state late.** Scroll-driven and animation-driven values are read in `graphicsLayer { }`, `offset { }`, or `drawBehind { }`, not in composition. Verified with recomposition counts in Layout Inspector.

**16. Drag without database writes.** During a drag, only transient visual state changes. Exactly one tracked write happens on drop.

**17. Debounced, cancellable parsing.** Quick-add parsing is debounced (about 120 ms), runs off the main thread, and cancels the previous parse when a new keystroke arrives.

**18. FTS5 tuned for search-as-you-type:** prefix indexes on the title column, result limit of 50, snippets only for visible rows, query on `IO`.

**19. Images:** attachment thumbnails generated once on `IO`, stored small, loaded with Coil at the displayed size. No full-size bitmap in a list.

### Platform

**20. One alarm, not hundreds.** Android limits concurrent alarms per app. Reminders are scheduled by arming **only the next due reminder**. When it fires, all due reminders fire and the next one is armed. Reconciliation is one query.

**21. Widget updates are throttled** and read a slim read-only query. A burst of writes causes one widget refresh.

**22. Sync never holds the device awake.** No foreground service, no wake lock. Short sessions only (SYNC.md section 10).

**23. Timers use timestamps.** No per-second coroutine ticking a counter in the background. The UI computes remaining time from the stored start when visible; the end is an alarm.

---

## Debug-Only Tools

- **Seed generator** (debug build only): creates 1,000 or 5,000 tasks across areas, projects, tags, subtasks, and reminders, so every performance check runs against realistic data. Never in release.
- **StrictMode** (`detectAll`, `penaltyLog`) enabled in debug. Any violation is fixed in the session that caused it.
- **LeakCanary** in debug only.

---

## Pre-Ship Checklist

Run on the reference device, release-like build, before every release. A box is ticked only for a check that has really been run, with the date; the rest stay open. (The earlier version had every box ticked without evidence; they were reset on 2026-11-10.)

- [x] Cold start under target: 247 ms median against < 1.0 s (7 runs, 2026-11-10, `tools/perf/measure.sh`; the target says "first task visible", this is the time until the app reports it is displayed)
- [ ] Warm start under target (not measured)
- [x] Scroll on the seeded list: 90th percentile 8 to 12 ms on a 120 Hz screen (2026-11-10). "No regression versus a stored baseline" works from the table above
- [ ] Search under 150 ms on the 5,000-task seed (only a computer-side timing test exists)
- [ ] Tracked write P95 under 20 ms (only a computer-side timing test exists)
- [ ] Memory under target idle and with 5,000 tasks (not measured)
- [ ] Release size under target (the Phase 1 release APK was 11.84 MB; the per-ABI size was not measured)
- [ ] 24 h idle battery: no unexpected wakeups (not run)
- [ ] Baseline Profile regenerated and verified present in the release build (see P3.1 in the plan: a real profile has not been generated; the file in the repo is hand-written)
- [ ] StrictMode clean in a full manual walkthrough (not run)
- [ ] No ANR or crash in a 30 minute monkey-style session (not run; during about 90 minutes of hand use on 2026-11-10 logcat showed no `FATAL EXCEPTION` or `ANR in` lines, which is not the same test)
- [ ] Sync benchmark numbers hold (sync is not built)
- [ ] Dependency vulnerability scan clean (not run in this audit)
- [ ] Every new `Dependency` since the last release has a DEPENDENCIES.md entry (no dependency was added since Phase 1)

