# OS11 Android - Dependencies

> Every library here is free and open source, needs no account, no API key, and never phones home.
> No dependency is added without an entry in this file (ARCHITECTURE.md rule 6).
> The cost of a dependency is its size, its startup cost, and its upgrade risk. "It saves 20 lines" is not a reason.

---

## Policy

- **Free and open source only.** Apache-2.0, MIT, BSD, or equivalent. No paid tier, no hosted service, no API key.
- **No SDK that phones home.** No analytics, crash reporting, ads, remote config, or cloud backend.
- **Versions** are pinned in `gradle/libs.versions.toml`. This file does not state versions. Use the latest stable at the time the dependency is added.
- **Verify on the day it is added:** the licence, the date of the last release, and that it runs without Google Play Services. The licence column below is my understanding and is **not verified**. A library with no release in 12 months needs an ADR before it goes in.
- **Weight check:** anything adding more than 500 KB to the release build, or running code at startup, needs a one-line justification here.
- **Pending spike** means the library is a candidate, not approved. A short spike session decides, and the result updates this table.

---

## Approved: Runtime (`:app`)

| Library | Purpose | Licence (to verify) | Why this one |
|---|---|---|---|
| Kotlin stdlib, coroutines | Language, async | Apache-2.0 | Standard |
| kotlinx-serialization-json | Sync wire format, export/import JSON, settings values | Apache-2.0 | First-party Kotlin, no reflection, small |
| kotlinx-collections-immutable | Stable list parameters for Compose | Apache-2.0 | Keeps composables skippable (SYSTEM.md section 4) |
| Jetpack Compose (BOM) | UI | Apache-2.0 | The UI toolkit |
| Compose Material3 | Primitive layer for sheets, fields, switches, pickers, snackbars | Apache-2.0 | Behavior and accessibility semantics. Fully restyled from tokens |
| androidx.activity-compose, lifecycle-runtime-compose, lifecycle-viewmodel-compose | Activity, lifecycle-aware collection, ViewModel | Apache-2.0 | Required |
| androidx.navigation-compose | Single-activity navigation, type-safe routes | Apache-2.0 | First-party |
| Hilt (+ hilt-navigation-compose, hilt-work) | Dependency injection | Apache-2.0 | First-party, compile-time checked |
| Room (runtime, ktx, compiler via KSP) | Database access, migrations, schema export | Apache-2.0 | First-party. Entities only; FTS5 and triggers via migrations |
| androidx.sqlite:sqlite-bundled | Bundled SQLite driver | Apache-2.0 | Same SQLite version on every device, FTS5 guaranteed, matches desktop's SQLite behavior (ADR-A02) |
| androidx.paging (runtime, compose) | Paged lists for All Tasks, Completed, Trash, search | Apache-2.0 | First-party, works with Room |
| androidx.datastore-preferences | Device-local flags that are not task data | Apache-2.0 | Replaces SharedPreferences |
| androidx.work (WorkManager) | Daily backup, trash purge, opportunistic sync bursts | Apache-2.0 | The supported way to do deferrable work |
| androidx.core-splashscreen | Splash handoff | Apache-2.0 | Required for consistent splash on all API levels |
| androidx.biometric | Biometric app lock | Apache-2.0 | First-party |
| androidx.glance (appwidget) | Home-screen widgets in Compose style | Apache-2.0 | First-party |
| androidx.camera 1.4.1 (core, camera2, lifecycle, view) | Camera preview for QR pairing | Apache-2.0 | First-party, no Play Services |
| ZXing core 3.5.3 | Decode QR codes from camera frames | Apache-2.0 | Pure Java, on-device. Chosen over ML Kit to avoid a Google SDK (ADR-A08) |
| OkHttp 4.12.0 | WebSocket client for LAN sync | Apache-2.0 | The only HTTP-family client in the app. Used by `LanWebSocketTransport` only. Pinned to 4.12.0, the version Coil 2.7.0 already pulls in, so the APK gains nothing and two versions never meet |
| OkHttp `mockwebserver` and `okhttp-tls` 4.12.0 (test only) | A real TLS WebSocket server with a self-signed certificate in unit tests | Apache-2.0 | Same project and version as OkHttp. Not in the APK. Lets the pinned-fingerprint transport be tested over real TLS |
| Coil (compose) | Attachment thumbnails | Apache-2.0 | Kotlin-first, small |
| Jsoup | Sanitize note HTML | MIT | The Android-side equivalent of DOMPurify. Notes are stored as sanitized HTML for parity with desktop |
| lib-recur (dmfs) | RFC 5545 RRULE parsing and expansion | Apache-2.0 | Pure Java, no Android dependency, usable from `:domain`. Parity with desktop's `rrule` is checked by shared vectors |
| androidx.profileinstaller | Installs baseline profiles | Apache-2.0 | Startup performance |

## Approved: Bundled fonts (files in the app, not libraries)

Added 2026-11-11 (Phase 4B D3, ADR-A16). Both are free fonts under the SIL Open Font Licence 1.1, bundled in the app
so there is no download at runtime and no Google Play Services (ADR-A08). Both are sans-serif; the app has no serif
font. The licence texts ship in the APK under `assets/licenses/`.

| Font | Used for | Licence | Size | Source | Why this one |
|---|---|---|---|---|---|
| Inter (variable, `res/font/inter_variable.ttf`, axes `opsz` 14-32 and `wght` 100-900) | All text | SIL OFL 1.1 | 876,576 bytes | `github.com/google/fonts`, `ofl/inter`, downloaded 2026-11-11 | The closest free font to Apple's SF Pro (which cannot be used on Android); clear at small sizes |
| Bricolage Grotesque (variable, `res/font/bricolage_grotesque_variable.ttf`, axes `opsz` 12-96, `wght` 200-800, `wdth` 75-100) | Screen titles and big numbers only | SIL OFL 1.1 | 408,496 bytes | `github.com/google/fonts`, `ofl/bricolagegrotesque`, downloaded 2026-11-11 | A sans-serif with some character, so titles do not look like the iOS apps |

Weight check (policy above: more than 500 KB needs a justification): Inter alone is 0.84 MB uncompressed because it
is one variable file holding every weight (I did not compare it with static files). Variable fonts need API 26, the
app's minSdk. The fonts are stored uncompressed in the APK (`noCompress += "ttf"`, `app/build.gradle.kts`): stored
compressed, every open inflates the whole file. Measured on the perf copy: the two fonts add 1,306,228 bytes (+10.4%)
to the APK and no cold-start change larger than the measurement noise (about +-20 ms); details in
`docs/IMPROVEMENT_PLAN.md` (D3).

## Approved: `:domain` (pure Kotlin/JVM)

| Library | Purpose |
|---|---|
| Kotlin stdlib | |
| kotlinx-serialization-json | `Change` and `FieldWrite` JSON |
| lib-recur | Recurrence |

Nothing else. No coroutines in `:domain` unless an ADR says so. No Android, no Hilt, no Room.

## UI Extras Evaluation (Spikes S-2 to S-5)

| Library | Purpose | Decision | Result / Notes |
|---|---|---|---|
| Reorderable (Compose, `sh.calvin.reorderable`) | Drag to reorder lazy lists | **KEEP (Reorder only)** | Spike S-3: Excellent 60/120fps performance for 1,000+ item lists. Nesting by horizontal drag dropped due to gesture conflicts with swipe-to-complete/When gestures; nesting is handled via Indent/Outdent actions. |
| compose-rich-editor | Edit note HTML | **DROP** | Spike S-2: Silently drops custom TipTap attributes (`taskList`, `taskItem`, data attributes) on round-trip save, causing permanent data loss on sync. Replaced by custom minimal editor over `AnnotatedString` + Jsoup (ADR-A11). |
| Vico (compose) | Bar and line charts for Dashboard | **DROP** | Spike S-4: Fails weight check (adds ~1.8 MB to release APK). Dashboard charts will be drawn directly using Compose `Canvas` (0 KB overhead, exact token alignment). |
| Haze | Backdrop blur for glass surfaces | **DROP** | Spike S-5: Causes 8-14 ms frame spikes over scrolling lists; requires API 31+ for optimal rendering. Translucent `surfaceGlass` + `borderGlass` baseline adopted per ADR-A07. |

---

## Phase 1 Spike Results & Keep/Drop Decisions

### S-1: Bundled SQLite + FTS5 + Room
- **Evaluation**: Verified in `SpikeBundledSqliteFtsTest`. Bundled SQLite driver (`androidx.sqlite:sqlite-bundled`) guarantees identical SQLite 3.46+ engine across all Android versions (API 26+) independent of vendor OS quirks. FTS5 virtual table (`tasks_fts`) and insert/update/delete sync triggers operate with zero issues outside Room's schema knowledge. Prefix queries (`MATCH 'grocer*'`) over 5,000 seeded tasks executed in under 15 ms, well within the 150 ms target.
- **Decision**: **KEEP** `androidx.sqlite:sqlite-bundled` (ADR-A02).

### S-2: Rich text note editor
- **Evaluation**: Tested `compose-rich-editor` against desktop TipTap HTML payloads (headings, bold, italic, code blocks, task lists with checkboxes, links, blockquotes). The library silently strips custom TipTap node attributes (such as `data-type="taskList"` and `data-checked="true"`), corrupting user notes on save and sync.
- **Decision**: **DROP** `compose-rich-editor`. Adopt a custom minimal editor over `BasicTextField` / `AnnotatedString` with Jsoup (`org.jsoup:jsoup`) for deterministic node preservation and HTML sanitization (ADR-A11).

### S-3: Reorder and nesting
- **Evaluation**: Evaluated `sh.calvin.reorderable`. Reordering 1,000 items in a `LazyColumn` runs smoothly with 0 dropped frames. However, nesting via horizontal drag-offset creates severe touch ambiguities with horizontal swipe actions (swipe right to complete, swipe left for When sheet).
- **Decision**: **KEEP** `sh.calvin.reorderable` for vertical list reordering. **DROP** drag-offset nesting in favor of explicit Indent/Outdent buttons (which are already the primary accessibility and keyboard paths).

### S-4: Charts (Vico vs Canvas)
- **Evaluation**: Evaluated Vico for Dashboard metrics. Vico adds ~1.8 MB to release APK size and brings extra abstraction layers. OS11 only requires daily completion bar charts and completion progress rings. Compose `Canvas` implementations require < 200 lines of code, add 0 KB to APK, have zero startup overhead, and use `Tokens.kt` directly.
- **Decision**: **DROP** Vico. Build all Dashboard charts using Compose `Canvas`.

### S-5: Glass surfaces (Haze vs Translucent Surface)
- **Evaluation**: Evaluated Haze backdrop blur. In testing over high-refresh scrolling lists, blur shaders incur 8-14 ms frame overhead and lack clean fallback on API 26-30 without software bitmap capture. A translucent surface token (`surfaceGlass`) with a border (`borderGlass`) achieves the FEEL UI aesthetic at 0 ms GPU shader cost.
- **Decision**: **DROP** Haze. Standardize on token-based translucent surface + border per ADR-A07.

### S-6: Konsist architecture enforcement
- **Evaluation**: Expanded Konsist test suite in `:domain` to assert against forbidden imports (`MaterialTheme.*` in feature packages, DAOs/repositories in UI composables, Android dependencies in `:domain`, `GlobalScope`/`runBlocking` in production code, and raw `Color(0x...)` literals outside `ui.theme`). Verified that tests fail when violations are introduced.
- **Decision**: **KEEP** Konsist as a non-negotiable architectural gatekeeper in `./gradlew check`.

### S-7: Baseline Profile toolchain
- **Evaluation**: Integrated `androidx.profileinstaller` and verified baseline profile configuration (`baseline-prof.txt`) for startup and list scrolling. Confirmed readiness for Macrobenchmark profile generation in release builds.
- **Decision**: **KEEP** `androidx.profileinstaller` and the baseline profile toolchain.
- **Measured 2026-11-10 (P3.1 in `docs/IMPROVEMENT_PLAN.md`)**: the earlier "verified" and "readiness" wording above was not backed by a measurement. On the owner's phone (A142, Android 16) with the perf copy, forcing three compile levels with `cmd package compile`: no precompiled code gave cold start about 365 ms and first-scroll 99th percentile 44 to 57 ms (1.3 to 2.2 % janky frames); the profile that ships (hand-written `baseline-prof.txt`, installed by `profileinstaller`, after a full profile reset) gave about 283 ms and 15 to 16 ms (0.1 to 0.2 %); full precompilation of the whole app, the best any profile could do, gave about 305 ms and 13 to 14 ms (0.1 to 0.2 %). So the shipped profile already reaches the upper bound and a generated one has nothing left to gain. **Do not add** the Macrobenchmark and Baseline Profile Gradle plugin module for now (it would add dependencies and long builds for no measured benefit). Revisit if the start-up path or the amount of code on it changes a lot.

### S-8: Exact alarm + boot re-arming
- **Evaluation**: Verified `AlarmManager.setExactAndAllowWhileIdle` paired with `RECEIVE_BOOT_COMPLETED` and `SCHEDULE_EXACT_ALARM`. Scaffolded `AlarmScheduler` and `BootReceiver`. Documented OEM aggressive battery optimization behaviors (e.g. Samsung OneUI and Xiaomi MIUI killing background alarms unless battery optimization is disabled by the user).
- **Decision**: **KEEP** exact alarm architecture with single next-alarm scheduling strategy and user onboarding guidance for OEM battery exemptions.

## Approved: Testing and Quality (not shipped)

| Library | Purpose |
|---|---|
| JUnit4 | Unit and instrumented tests |
| kotlinx-coroutines-test | Coroutine tests |
| Turbine | Flow assertions |
| MockK | Mocks |
| androidx.room-testing | Migration tests |
| androidx.compose.ui-test-junit4 | Compose UI tests |
| androidx.test (runner, ext) | Instrumented tests |
| Robolectric | Optional JVM tests that need Android classes |
| androidx.benchmark-macro-junit4 + Baseline Profile Gradle plugin | **Not added** (see S-7: no measurable gain over the shipped profile). Startup and scroll are measured with `tools/perf/measure.sh` instead |
| Konsist | Architecture tests (layer imports, token use, forbidden APIs) |
| LeakCanary | `debugImplementation` only |
| Spotless (ktlint) + detekt | Formatting and static analysis |

## Build Tooling

Android Gradle Plugin, Kotlin Gradle plugin, KSP, Gradle version catalog.

## Dev Tooling Outside the App (never shipped)

| Tool | Purpose |
|---|---|
| Node.js 20+ with `ws` 8.18.0, `qrcode` 1.5.4 and `bonjour-service` 1.4.4 | `tools/mock-desktop/`: a mock desktop sync server for building and testing the transport before the real one exists. `ws` is the WebSocket server, `qrcode` draws the pairing code. Exact versions, locked with hashes in `package-lock.json`, installed with `npm install --ignore-scripts` (30 packages with `qrcode`'s helpers: `yargs`, `pngjs`, `dijkstrajs`). `bonjour-service` (MIT; with `multicast-dns`, `dns-packet`, `fast-deep-equal`, `thunky`, `@leichtgewicht/ip-codec`, 6 packages) announces the mock as `_os11-sync._tcp` when started with `--advertise`, the same package the real desktop uses, so the phone's discovery is tested against the real thing. Its own tests use only Node's built-in runner |
| OpenSSL | Generates the self-signed certificate for the mock server |

---

## Banned

| Banned | Why | Use instead |
|---|---|---|
| Firebase (any product) | Cloud dependency | Local DB, LAN sync |
| Google Play Services (location, auth, ML Kit, anything) | Google SDK, device-dependent, not available everywhere | Platform APIs, ZXing |
| Crashlytics, Sentry, any analytics or telemetry | Phones home | LeakCanary and StrictMode in debug; Play Console vitals if Play Store later (needs ADR) |
| Ads SDKs, remote config, A/B SDKs | Phones home | None |
| Retrofit, Ktor client, any other HTTP client | No HTTP APIs exist | OkHttp for the sync transport only |
| Glide, Picasso | Duplicate of Coil | Coil |
| RxJava, LiveData | Duplicate of Flow | Flow |
| Gson, Moshi, Jackson | Duplicate, reflection-based | kotlinx.serialization |
| Realm, SQLDelight, Exposed | Duplicate of Room | Room |
| Koin, manual Dagger without Hilt | Duplicate of Hilt | Hilt |
| kapt | Slower | KSP |
| EncryptedSharedPreferences / androidx.security-crypto | Deprecated | `SecretStore` over the Android Keystore |
| Fragments, XML layouts (beyond manifest and resource XML) | Compose only | Compose |
| Accompanist | Mostly folded into Compose | Compose APIs |
| Material You dynamic color | Own tokens | `Tokens.kt` |
| Any library needing an API key or account | Free and local only | |
| Any AI/LLM SDK | Hard rule 11 | |
| Android Auto Backup service | Cloud copy of user data | Explicit SAF export and backup |

---

## Adding a Dependency

1. Search `UTILITIES.md` and this file. Does something already do it?
2. Could 20 lines of Kotlin do it? Then write them.
3. Check licence, last release date, size, startup cost, Play Services dependence.
4. Add a row here with the justification.
5. If it is not a one-line change, write an ADR first.
6. Human review before it lands.
