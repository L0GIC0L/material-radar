#!/usr/bin/env bash
# Drives Material Radar on a running emulator with adb, on real weather: finds places, reads the forecast,
# works the radar, sends a notification, puts both widgets on the home screen, and folds the phone if it folds.
# Usage: emulator-qa.sh <apk> <output dir> <phone> [gadgetbridge.apk]. A pixel_6 goes through everything, a pixel_fold
# is folded, and a pixel_2 with an old Android opens every page. With the APK of Gadgetbridge, the pixel_6 sends it the
# weather too. Exits 1 if any step failed, or the app crashed or hung.
set -u
APK=$1
OUT=$2
PHONE=${3:-pixel_6}
WATCH=${4:-}
PKG=io.github.l0gic0l.materialradar
CODE=com.l0gic0l.materialradar
GB=nodomain.freeyourgadget.gadgetbridge
HERE=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$OUT"
FAILS=0

log() { echo "[qa] $*" | tee -a "$OUT/steps.txt"; }
fail() { log "FAIL: $*"; FAILS=$((FAILS + 1)); }
# Nothing after this could succeed, and every step would wait its full time for it.
alive() { adb get-state >/dev/null 2>&1 || { log "FAIL: the emulator is gone"; exit 1; }; }
# A failed dump (common while something moves) still exits 0 and leaves the last file behind, so both
# copies are removed first and success is read from what uiautomator prints.
dump() {
  rm -f "$OUT/ui.xml"
  adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
  adb shell uiautomator dump /sdcard/ui.xml 2>&1 | grep -q "dumped to" && adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
}
find_node() { python3 "$HERE/ui.py" find "$OUT/ui.xml" "$@"; }

# Only the picture: for what never stands still long enough to be read. A folding phone has two screens, and
# wants to be told which to take: the one inside, then the one on its cover.
picture() {
  alive
  if [ "$PHONE" = pixel_fold ]; then
    local id part=""
    for id in $(adb shell dumpsys SurfaceFlinger --display-id | grep -oE "^Display [0-9]+" | grep -oE "[0-9]+"); do
      adb exec-out screencap -p -d "$id" >"$OUT/$1$part.png"
      part="-cover"
    done
  else
    adb exec-out screencap -p >"$OUT/$1.png"
  fi
  log "picture $1.png"
}

shot() {
  sleep 1
  picture "$1"
  for _ in 1 2 3; do dump && break; sleep 1; done
  if [ -f "$OUT/ui.xml" ]; then python3 "$HERE/ui.py" summary "$OUT/ui.xml" >"$OUT/$1.txt"; else fail "no UI dump for $1"; fi
}

# Taps the node whose text or description is $1 (pass --contains to match part of it).
tap() {
  for _ in $(seq 1 15); do
    alive
    dump
    if xy=$(find_node "$@"); then
      adb shell input tap $xy
      log "tap '$1' at $xy"
      sleep 1.5
      return 0
    fi
    sleep 0.5
  done
  picture "fail-$FAILS"
  fail "'$1' not found to tap"
  return 1
}

# Waits until $1 is on screen.
expect() {
  for _ in $(seq 1 25); do
    alive
    dump
    if find_node "$@" >/dev/null; then
      log "ok: '$1' is shown"
      return 0
    fi
    sleep 1
  done
  picture "fail-$FAILS"
  fail "'$1' never appeared"
  return 1
}

size() {
  SIZE=$(adb shell wm size | tail -n 1 | sed 's/.*: //' | tr -d '\r')
  W=${SIZE%x*}
  H=${SIZE#*x}
  log "screen ${W}x${H}"
}
scroll_down() { adb shell input swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 3 / 10)) 400; sleep 1.5; }
back() { adb shell input keyevent 4; sleep 1.5; }

# Scrolls down until $1 is on screen.
scroll_to() {
  for _ in $(seq 1 12); do
    dump
    find_node "$@" >/dev/null && return 0
    scroll_down
  done
}

# Opens the app at one of its screens, weather, radar or search, just as its widgets and notifications do. Without
# the flags (a new task, cleared down to this page) Android drops the request while a share sheet is still on top.
open_at() { adb shell am start -a android.intent.action.VIEW -f 0x14000000 -n "$PKG/$CODE.MainActivity" --es screen "$1" >/dev/null; sleep 2; }
# The settings open where they were left, and touched again at their first page.
settings() { tap "Settings"; tap "Settings"; }

# Types $1 into the search for places until it finds $2. While the keyboard starts for the first time, a slow
# emulator can be held up for so long that Android throws the keys away; then it is cleared and typed again.
search_for() {
  tap "City or ZIP code" --contains
  for _ in 1 2 3; do
    adb shell input text "$1"
    for _ in $(seq 1 10); do
      sleep 1
      dump
      find_node "$2" >/dev/null && log "ok: '$2' is found" && return 0
    done
    alive
    log "'$1' has to be typed again"
    xy=$(find_node "Clear search") && adb shell input tap $xy && sleep 2
  done
  picture "fail-$FAILS"
  fail "'$2' was not found"
  return 1
}

# Finds the place $2 by typing $1, and opens its weather.
add_place() {
  open_at search
  search_for "$1" "$2"
  tap "$2"
  expect "Feels like" --contains
}

app_log() {
  PID=$(adb shell pidof -s "$PKG" | tr -d '\r')
  [ -n "$PID" ] && adb logcat -d --pid "$PID" >>"$OUT/logcat-app.txt"
}

adb logcat -c
# Written as it comes, so that a run which is cut off leaves its log too.
adb logcat >"$OUT/logcat.txt" 2>&1 &
trap "kill $!" EXIT
# An app that hangs puts a question over this one, which takes its taps. Pixel Launcher does so now and then
# while an emulator starts. Whether this app hung is read from the log at the end.
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
adb shell settings put system time_12_24 12
adb install -r "$APK" >"$OUT/install.txt" 2>&1
cat "$OUT/install.txt" >>"$OUT/steps.txt"
if ! grep -q Success "$OUT/install.txt"; then fail "install failed"; exit 1; fi
adb shell pm clear "$PKG" >/dev/null
size

# ---- First start -------------------------------------------------------------------------------------------
adb shell am start -W -n "$PKG/$CODE.MainActivity" >/dev/null
expect "Where should the weather be?" && shot 01-welcome
tap "Search for a place"
search_for "Baton" "Baton Rouge" && shot 02-search
tap "Baton Rouge"
expect "Feels like" --contains
sleep 4
shot 03-weather
scroll_to "Two weeks" && shot 04-two-weeks
scroll_down; shot 05-more
scroll_down; shot 06-more
scroll_down; shot 07-more

# ---- Radar -------------------------------------------------------------------------------------------------
# The loop plays by itself, so its first picture is taken without reading the screen.
open_at radar
sleep 12
picture 08-radar-first
sleep 1; picture 08-radar-later

if [ "$PHONE" = pixel_fold ]; then
  adb shell cmd device_state print-states | tee "$OUT/states.txt"
  state() { grep -oE "identifier=[0-9]+, name='$1'" "$OUT/states.txt" | grep -oE "[0-9]+" | head -n 1; }
  # Folding must keep the place, the page and the map.
  for name in CLOSED HALF_OPENED OPENED; do
    id=$(state "$name")
    if [ -z "$id" ]; then fail "this phone has no state $name"; continue; fi
    adb shell cmd device_state state "$id"; sleep 4
    [ "$name" = CLOSED ] && adb shell input keyevent KEYCODE_WAKEUP && adb shell wm dismiss-keyguard && sleep 2
    size
    open_at radar; sleep 5; picture "20-radar-$name"
    open_at weather; sleep 3; picture "21-weather-$name"
    # Turned, the hinge lies across the screen: the phone stands like a laptop.
    if [ "$name" != CLOSED ]; then
      adb shell settings put system accelerometer_rotation 0
      adb shell settings put system user_rotation 1; sleep 3
      open_at radar; sleep 4; picture "22-radar-$name-turned"
      open_at weather; sleep 3; picture "23-weather-$name-turned"
      adb shell settings put system user_rotation 0; sleep 2
    fi
  done
  adb shell cmd device_state state reset; sleep 3
  open_at weather
  expect "Baton Rouge" --contains
elif [ "$PHONE" = pixel_2 ]; then
  open_at weather
  tap "Places" && shot 30-places
  tap "Settings" && shot 31-settings
  for page in "Look" "Motion" "Weather page" "Radar" "Units" "Updates and alerts" "Backup and reset" "About"; do
    scroll_to "$page"
    # The bar at the bottom has a Radar of its own, further down.
    tap "$page" && expect "Back" && shot "32-${page%% *}"
    back
  done
  tap "Updates and alerts"
  for kind in "Forecast widget" "Radar widget"; do
    scroll_to "$kind"
    tap "$kind" && sleep 2 && picture "33-pin-${kind%% *}"
    tap "Add automatically" --contains
  done
  adb shell input keyevent 3; sleep 25; picture 34-home
  adb shell input swipe $((W * 9 / 10)) $((H / 2)) $((W / 10)) $((H / 2)) 250; sleep 3; picture 35-home-next
else
  # From here on the loop stands still, so that the screen can be read.
  open_at weather
  settings
  tap "Radar"
  scroll_to "Play by itself"
  tap "Play by itself" && shot 09-settings-radar
  open_at radar
  expect "Play" && shot 10-radar
  tap "Layers" && shot 11-radar-layers
  tap "Map" && shot 12-radar-map-styles
  tap "Satellite" && sleep 10 && shot 13-radar-satellite
  tap "Terrain" && sleep 10 && picture 13-radar-terrain
  tap "Dark"
  tap "Close"
  tap "Radar stations" && shot 14-radar-stations
  dump; xy=$(python3 "$HERE/ui.py" find "$OUT/ui.xml" " mi " --contains) && adb shell input tap $xy && sleep 6
  tap "Close" && shot 15-radar-one-station
  tap "Back to now, all radars"
  tap "Past storms" && shot 16-radar-past
  scroll_to "Moore tornado" --contains
  tap "Moore" --contains && sleep 8 && picture 17-radar-moore
  tap "Back to now, all radars"
  # The map stays that close, where the nearest station adds its detail.
  expect "NOAA K" --contains && sleep 10 && shot 18-radar-close
  tap "Play" && sleep 3 && picture 18-radar-plays
  tap "Share this picture" --contains
  sleep 4; picture 19-share
  back

  # ---- Places ----------------------------------------------------------------------------------------------
  add_place "Pittsbur" "Pittsburgh"
  shot 30-second-place
  tap "Places"
  tap "Edit" && shot 31-places-edit
  tap "Rename Pittsburgh"
  expect "Save" && tap "Pittsburgh" && adb shell input keyevent KEYCODE_MOVE_END && adb shell input text "%shome"
  tap "Save"
  expect "Pittsburgh home" && shot 32-renamed
  tap "Done"; shot 33-places

  # ---- Notifications and widgets ---------------------------------------------------------------------------
  settings; shot 34-settings
  tap "Updates and alerts"
  scroll_to "Send a sample"
  tap "Send a sample"
  tap "Allow"
  sleep 2
  adb shell cmd statusbar expand-notifications; sleep 2; picture 35-notification
  adb shell cmd statusbar collapse; sleep 1
  adb shell dumpsys notification --noredact | grep -q "pkg=$PKG" && log "ok: a notification is there" || fail "no notification"
  scroll_up() { adb shell input swipe $((W / 2)) $((H * 4 / 10)) $((W / 2)) $((H * 7 / 10)) 400; sleep 1.5; }
  for kind in "Forecast widget" "Radar widget"; do
    for _ in 1 2 3 4; do dump; find_node "$kind" >/dev/null && break; scroll_up; done
    tap "$kind" && sleep 2 && picture "36-pin-${kind%% *}"
    tap "Add to home screen" --contains
  done
  adb shell input keyevent 3; sleep 25
  picture 37-home
  adb shell input swipe $((W * 9 / 10)) $((H / 2)) $((W / 10)) $((H / 2)) 250; sleep 3
  picture 38-home-next
  adb shell dumpsys appwidget >"$OUT/appwidget.txt"
  IDS=$(grep -A1 -E "^ *\[[0-9]+\] id=[0-9]+" "$OUT/appwidget.txt" | grep -oE "id=[0-9]+" | grep -oE "[0-9]+" | sort -un)
  log "widgets on the phone: $(echo $IDS)"
  # The set-up screen of each, with its preview.
  for id in $IDS; do
    adb shell am start -a android.appwidget.action.APPWIDGET_CONFIGURE -n "$PKG/$CODE.widget.WidgetSetupActivity" --ei appWidgetId "$id" >/dev/null 2>&1
    sleep 8; picture "39-setup-$id"
    dump && find_node "Wide" >/dev/null && tap "Wide" && sleep 5 && picture "39-setup-$id-wide"
    dump && find_node "Plain" >/dev/null && tap "Plain" && sleep 2 && picture "39-setup-$id-plain"
    dump && find_node "Done" >/dev/null && tap "Done"
  done
  adb shell input keyevent 3; sleep 12; picture 40-home-changed
  adb shell input swipe $((W * 9 / 10)) $((H / 2)) $((W / 10)) $((H / 2)) 250; sleep 3
  picture 41-home-changed-next

  # ---- A watch, through Gadgetbridge -------------------------------------------------------------------------
  if [ -s "$WATCH" ]; then
    adb install -r -g "$WATCH" | tail -n 1 | grep -q Success || fail "Gadgetbridge could not be installed"
    # Android delivers nothing to an app that was never opened.
    adb shell am start -W -n "$GB/.activities.ControlCenterv2" >/dev/null; sleep 6; picture 42-gadgetbridge
    open_at weather
    settings
    tap "Updates and alerts"
    scroll_to "Send to Gadgetbridge"
    tap "Send to Gadgetbridge"
    scroll_to "Send now"
    tap "Send now" && expect "Sent to Gadgetbridge" && shot 43-sent-to-watch
  else
    log "without Gadgetbridge: sending it the weather was left out"
  fi

  # ---- Another look, and a second start ----------------------------------------------------------------------
  open_at weather
  settings
  tap "Look" && tap "Sunrise" && shot 44-look
  adb shell cmd uimode night yes; sleep 2
  open_at weather; sleep 2; shot 45-weather-dark
  adb shell cmd uimode night no
fi

app_log
adb shell am force-stop "$PKG"
adb shell am start -W -n "$PKG/$CODE.MainActivity" >/dev/null
expect "Feels like" --contains && shot 50-second-start
# Without a connection, what was loaded stays.
adb shell svc wifi disable; adb shell svc data disable; sleep 2
adb shell am force-stop "$PKG"
adb shell am start -W -n "$PKG/$CODE.MainActivity" >/dev/null
expect "Feels like" --contains && shot 51-offline
open_at radar; sleep 4; picture 52-offline-radar
adb shell svc wifi enable; adb shell svc data enable

# Evidence: crashes, hangs and whether the app is still running.
adb logcat -b crash -d >"$OUT/crash.txt"
if app_log; then log "app still running (pid $PID)"; else fail "app is not running at the end"; fi
if grep -q "$PKG" "$OUT/crash.txt"; then fail "crash in the crash buffer"; fi
if grep -q "ANR in $PKG" "$OUT/logcat.txt"; then fail "the app stopped responding"; fi
if grep -q "Error in Glance App Widget" "$OUT/logcat.txt"; then fail "a widget could not be shown"; fi
adb shell dumpsys gfxinfo "$PKG" | head -n 40 >"$OUT/gfxinfo.txt"

# What Gadgetbridge made of the weather is in its cache, which only root may read.
if [ -s "$WATCH" ]; then
  adb root >/dev/null; sleep 3; adb wait-for-device
  adb exec-out cat "/data/data/$GB/cache/weatherCache.bin" >"$OUT/gadgetbridge.json"
  python3 "$HERE/gadget.py" "$OUT/gadgetbridge.json" "Baton Rouge" "Pittsburgh home" | tee -a "$OUT/steps.txt"
  [ "${PIPESTATUS[0]}" -eq 0 ] || fail "Gadgetbridge did not get the weather right"
  # Its own page about it, for the eye.
  adb shell am start -n "$GB/.activities.debug.DebugActivityV2" >/dev/null 2>&1; sleep 3
  for step in "Weather" "Baton Rouge" "Show details"; do dump; xy=$(find_node "$step") && adb shell input tap $xy && sleep 2; done
  picture 60-gadgetbridge-weather
fi
log "$FAILS failure(s)"
[ "$FAILS" -eq 0 ]
