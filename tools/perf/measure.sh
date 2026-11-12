#!/usr/bin/env bash
# Repeatable start-up and scroll measurements for the OS11 perf copy (com.os11.app.perf).
# The protocol is section 3 of docs/IMPROVEMENT_PLAN.md. Run it from Git Bash on Windows (or any bash with adb):
#
#   bash tools/perf/measure.sh                 # full run, prints a Markdown table
#   COLD_RUNS=10 SCROLL_RUNS=5 bash tools/perf/measure.sh
#   PKG=com.os11.app.perf bash tools/perf/measure.sh
#
# Before you run it:
#   - The phone is connected, UNLOCKED and kept awake (Developer options, Stay awake), `adb devices` says "device".
#   - The perf copy is installed and its onboarding is done (it seeds about 2,000 tasks on first launch).
#   - Never point it at the real app: the scroll steps swipe on whatever screen is open, and the perf copy is the
#     only build that is safe to use this way.
#
# Screen coordinates are for the 1084 x 2412 phone used for the baselines. Override for another phone:
#   TAB_Y=2305 TAB_MYDAY_X=136 TAB_INBOX_X=408 TAB_PLANNED_X=680 TAB_BROWSE_X=952
#   SWIPE_X=300 SWIPE_FROM=1800 SWIPE_TO=800
#
# Numbers are only comparable with numbers from the same phone, the same build type and a similar amount of data.

set -u
export MSYS_NO_PATHCONV=1

PKG="${PKG:-com.os11.app.perf}"
COLD_RUNS="${COLD_RUNS:-8}"          # the first run is thrown away (first run after install is slower)
SCROLL_RUNS="${SCROLL_RUNS:-3}"
IDLE_SECONDS="${IDLE_SECONDS:-10}"
TAB_Y="${TAB_Y:-2305}"
TAB_MYDAY_X="${TAB_MYDAY_X:-136}"
TAB_INBOX_X="${TAB_INBOX_X:-408}"
TAB_PLANNED_X="${TAB_PLANNED_X:-680}"
TAB_BROWSE_X="${TAB_BROWSE_X:-952}"
SWIPE_X="${SWIPE_X:-300}"
SWIPE_FROM="${SWIPE_FROM:-1800}"
# The screen header is 4 dp taller since Phase 4B (D7), so a swipe that starts at y=500 can land on it and scroll nothing;
# 800 is below the header on every list (the swipe is 300 px shorter than the Phase 3 one at 500).
SWIPE_TO="${SWIPE_TO:-800}"

ADB="${ADB:-adb}"
if ! command -v "$ADB" >/dev/null 2>&1 && [ -x "${LOCALAPPDATA:-}/Android/Sdk/platform-tools/adb.exe" ]; then
  ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
fi

die() { echo "measure.sh: $*" >&2; exit 1; }

"$ADB" get-state >/dev/null 2>&1 || die "no phone on adb (run 'adb devices')"
case "$PKG" in
  com.os11.app) die "refusing to run against the real app (com.os11.app). Use the perf copy." ;;
esac
"$ADB" shell pm list packages "$PKG" | grep -q "$PKG" || die "$PKG is not installed"
if "$ADB" shell dumpsys window | grep -q "isKeyguardShowing=true"; then die "the phone is locked"; fi

MAIN="$PKG/com.os11.app.MainActivity"

# The phone must stay awake and unlocked for the whole run, or the numbers are meaningless (a sleeping screen draws 0
# frames). A tap on the top-left corner counts as user activity and does nothing in the app.
poke() { "$ADB" shell input tap 2 2; }
require_awake() {
  if "$ADB" shell dumpsys power | grep -q "mWakefulness=Asleep\|mWakefulness=Dozing"; then
    die "the phone's screen turned off during the run. Turn on Developer options > Stay awake (or raise the screen timeout), unlock it and run again."
  fi
  if "$ADB" shell dumpsys window | grep -q "isKeyguardShowing=true"; then
    die "the phone locked itself during the run. Unlock it, keep it awake (Developer options > Stay awake) and run again."
  fi
}

launch() { require_awake; "$ADB" shell am start -n "$MAIN" >/dev/null; }
fresh_start() { poke; require_awake; "$ADB" shell am force-stop "$PKG"; sleep 2; }
tap_tab() { "$ADB" shell input tap "$1" "$TAB_Y"; }
reset_stats() { "$ADB" shell dumpsys gfxinfo "$PKG" reset >/dev/null; }
frames() { "$ADB" shell dumpsys gfxinfo "$PKG" | grep -m1 "Total frames rendered" | tr -dc '0-9'; }

# One warm-scroll pass: 6 swipes down and 6 back, then the frame-time summary on one line.
scroll_once() {
  reset_stats
  for _ in 1 2 3 4 5 6; do
    "$ADB" shell input swipe "$SWIPE_X" "$SWIPE_FROM" "$SWIPE_X" "$SWIPE_TO" 180; sleep 0.9
    "$ADB" shell input swipe "$SWIPE_X" "$SWIPE_TO" "$SWIPE_X" "$SWIPE_FROM" 180; sleep 0.9
  done
  require_awake
  "$ADB" shell dumpsys gfxinfo "$PKG" | tr -d '\r' | awk '
    /Total frames rendered/ {t=$4}
    /Janky frames:/ {j=$3; jp=$4}
    /^ *50th percentile:/ {p50=$3}
    /^ *90th percentile:/ {p90=$3}
    /^ *95th percentile:/ {p95=$3}
    /^ *99th percentile:/ {p99=$3}
    END {printf "frames=%s janky=%s%s p50=%s p90=%s p95=%s p99=%s", t, j, jp, p50, p90, p95, p99}'
  echo
}

median() { sort -n | awk '{a[NR]=$1} END {if (NR%2) print a[(NR+1)/2]; else print (a[NR/2]+a[NR/2+1])/2}'; }

echo "# OS11 perf measurement"
echo
echo "- date: $(date '+%Y-%m-%d %H:%M')"
echo "- phone: $("$ADB" shell getprop ro.product.model | tr -d '\r'), Android $("$ADB" shell getprop ro.build.version.release | tr -d '\r')"
echo "- package: $PKG"
# The compile level changes the numbers a lot (see PERFORMANCE.md, "Compile level and the baseline profile"):
# verify (no precompiled code) is about 25 % slower to start than speed-profile. Compare like with like.
echo "- compile level: $("$ADB" shell dumpsys package "$PKG" | tr -d '\r' | grep -m1 'arm64: \[status' | sed 's/^ *//')"
echo "  (for the numbers in PERFORMANCE.md: install, launch once, then run: adb shell cmd package compile -m speed-profile -f $PKG)"
echo

# --- cold start ---
echo "## Cold start (am start -W TotalTime, ms)"
times=()
for i in $(seq 1 "$COLD_RUNS"); do
  fresh_start
  t=$("$ADB" shell am start -W -n "$MAIN" | tr -d '\r' | awk '/TotalTime/ {print $2}')
  times+=("$t")
done
kept=("${times[@]:1}")
echo "- runs (first discarded): ${kept[*]}"
echo "- median: $(printf '%s\n' "${kept[@]}" | median) ms, min $(printf '%s\n' "${kept[@]}" | sort -n | head -1), max $(printf '%s\n' "${kept[@]}" | sort -n | tail -1)"
echo

# --- first scroll right after launch ---
echo "## First scroll right after a cold start (4 s after launch)"
for i in $(seq 1 "$SCROLL_RUNS"); do
  fresh_start; launch; sleep 4
  echo "- run $i: $(scroll_once)"
done
echo

# --- warm scroll, My Day and Inbox ---
echo "## Warm scroll"
fresh_start; launch; sleep 5
for i in $(seq 1 "$SCROLL_RUNS"); do echo "- My Day, run $i: $(scroll_once)"; done
tap_tab "$TAB_INBOX_X"; sleep 3
for i in $(seq 1 "$SCROLL_RUNS"); do echo "- Inbox, run $i: $(scroll_once)"; done
echo

# --- idle ---
echo "## Idle drawing"
reset_stats; sleep "$IDLE_SECONDS"
echo "- frames drawn in ${IDLE_SECONDS} s with nothing touched: $(frames)"
echo

# --- tab switch ---
echo "## Frames drawn in 3 s after one tab switch"
for pair in "My Day:$TAB_MYDAY_X" "Planned:$TAB_PLANNED_X" "Browse:$TAB_BROWSE_X" "Inbox:$TAB_INBOX_X"; do
  name="${pair%%:*}"; x="${pair##*:}"
  reset_stats; tap_tab "$x"; sleep 3
  echo "- to $name: $(frames)"
done
echo

# --- crashes ---
echo "## Crashes during the run"
echo "- FATAL EXCEPTION or ANR lines in logcat: $("$ADB" logcat -d 2>/dev/null | grep -cE "FATAL EXCEPTION|ANR in")"
