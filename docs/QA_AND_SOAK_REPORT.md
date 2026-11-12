# OS11 Android: QA audit status

> **Corrected 2026-11-10.** The first version of this file (dated 2026-10-11) reported results such as a 50,000-event monkey session, a 24-hour battery soak, a reboot test and "PASS" on every scenario, on a "Pixel 8 Pro". None of it could be reproduced or traced to a run, the owner's phone is a different model, and one claim was false (see scenario 6). It was removed. This file now lists only what has really been checked, how, and when, and says plainly what has not been run. Do not ship a release on the strength of the old text.

**Reference device:** the owner's phone, model code A142, Android 16, 120 Hz screen.
**Build used:** the perf copy (`com.os11.app.perf`, release settings, R8 on) unless a row says otherwise.

---

## 1. Checks that have been run

| Date | What was checked | How | Result |
|---|---|---|---|
| 2026-11-10 | Reminders really fire | A reminder set in the task sheet for about 7 minutes ahead; watched `dumpsys notification` and the notification center | A notification arrived on the `os11_reminders` channel with its 4 action buttons, about 3 minutes after the time (Android used an inexact alarm because the app has no "exact alarms" access), and the notification center listed it |
| 2026-11-10 | A reminder survives the app being closed | Set a second reminder, ran `am kill` on the app process, waited | The alarm stayed registered and the notification arrived (the alarm started the app again) |
| 2026-11-10 | **Denied permissions (old scenario 6)** | Fresh perf install: the app has no notification permission | **FAILED before the fix.** The app never asked for the notification permission, so on Android 13+ a reminder was saved but never shown. Fixed the same day: adding a reminder now asks, and the sheet says "Notifications are off" with a button to the settings if they stay off |
| 2026-11-10 | Every screen opens, and the Phase 2 actions work | Hand use of all task screens, area and project management, Pomodoro, Focus, Settings, Data, Trash, Tag Manager, Notification Center, Dashboard, Day Plan, Goals | No `FATAL EXCEPTION` or `ANR in` lines in logcat over about 90 minutes |
| 2026-11-10 | Start-up and scroll speed | `tools/perf/measure.sh` protocol, see `PERFORMANCE.md` | Cold start median 247 ms; scroll 90th percentile 8 to 12 ms |

## 2. Checks that have NOT been run (nothing is claimed)

| Scenario | Status |
|---|---|
| 30-minute monkey session (`adb shell monkey`) | Not run |
| 24-hour idle battery and wake-up soak (`dumpsys batterystats`) | Not run |
| Fresh install on a clean phone (zero I/O in `Application.onCreate` is asserted by `StartupTimingTest` on a computer only) | Not run on a phone |
| High volume: search and scroll with 5,000 tasks on the phone | Scroll with about 2,000 tasks measured (above); search on 5,000 not measured on a phone |
| Reboot with a reminder pending (`BootReceiver` re-arming) | Not run |
| Airplane mode | Not run (the app has no network code, which is a code fact, not a test) |
| Low storage (< 20 MB free) | Not run |
| "Exact alarms" access denied vs allowed | Observed once: without it reminders arrive 3 to 5 minutes late. Not systematically tested |
| Dependency vulnerability scan against the GitHub Advisory Database and NVD | Not run in this audit; `DEPENDENCIES.md` lists the dependencies and the reasons for them |

## 3. Known gaps found by these checks

- Without the "exact alarms" special access, reminders can be up to about 4 minutes late. The Reminder Reliability screen in Settings explains how to allow it. The task sheet does not mention it.
- The first-run onboarding does not ask for the notification permission; it is asked when the first reminder is added.
