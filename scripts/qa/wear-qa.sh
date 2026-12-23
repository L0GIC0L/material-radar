#!/usr/bin/env bash
# Drives Material Radar for Wear OS on a running emulator with adb, on real weather: finds places, reads the forecast,
# works the radar with finger and crown, and puts the tiles beside the watch face and the complications on it.
# Usage: wear-qa.sh <apk> <output dir> [watch]. Exits 1 if any step failed, or the app crashed or hung.
set -u
APK=$1
OUT=$2
PHONE=${3:-wearos_large_round}
PKG=io.github.l0gic0l.materialradar.wear
CODE=com.l0gic0l.materialradar.wear
APP=$PKG/$CODE.MainActivity
. "$(dirname "$0")/lib.sh"

# Opens the app on the weather or, with true, on the radar, just as its tiles do.
open_at() { adb shell am start -a android.intent.action.VIEW -f 0x14000000 -n "$APP" --ez radar "${1:-false}" >/dev/null; sleep 3; }
to_top() { for _ in $(seq 1 "${1:-6}"); do adb shell input swipe $((W / 2)) $((H * 3 / 10)) $((W / 2)) $((H * 9 / 10)) 150; done; sleep 1.5; }
# Turns the crown by $1 notches, down for less than 0.
crown() {
  CROWN=${CROWN:-$(adb shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/ { at = $NF } /name:.*[Rr]otary/ { print at; exit }')}
  [ -n "$CROWN" ] || { fail "this watch has no crown to turn"; return 1; }
  local way=1
  [ "$1" -lt 0 ] && way=-1
  for _ in $(seq 1 "${1#-}"); do adb shell "sendevent $CROWN 2 8 $way; sendevent $CROWN 0 0 0"; done
  log "turned the crown by $1"
  sleep 2
}
# Asks Wear OS for something to be tried out: $1 is SURFACE or SYSUI, then the operation and what it needs.
wear() {
  local of=$1 what=$2
  shift 2
  ANSWER=$(adb shell am broadcast -a "com.google.android.wearable.app.DEBUG_$of" --es operation "$what" "$@" | tr -d '\r' | grep "result=")
  log "$what: $ANSWER"
  case $ANSWER in *result=1*) return 0 ;; *) return 1 ;; esac
}

begin
# A watch that is left alone shows its face again after a few seconds.
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP
shot 00-face
adb shell dumpsys wallpaper >"$OUT/wallpaper.txt"
adb shell pm list packages >"$OUT/packages.txt"

# ---- First start -------------------------------------------------------------------------------------------
adb shell am start -W -n "$APP" >/dev/null
expect "Where are you?" && shot 01-welcome
# The emulator is in Baton Rouge. Only a position that arrives while the app looks for one counts.
(for _ in $(seq 1 60); do adb emu geo fix -91.1874 30.4515; sleep 1; done) >/dev/null 2>&1 &
tap "Use my location" && sleep 2 && shot 02-permission
tap "While using" --contains
expect "Feels like" --contains && sleep 4
shot 03-weather
for n in 1 2 3 4 5 6; do scroll_down; shot "04-more-$n"; done
to_top
scroll_to "Next hours" && tap "Next hours" && sleep 2 && shot 05-hours
back
scroll_to "Next days" && tap "Next days" && sleep 2 && shot 06-days
back

# ---- Places ------------------------------------------------------------------------------------------------
scroll_to "Places" && tap "Places" && shot 07-places
scroll_to "Add a place" && tap "Add a place" && sleep 4 && shot 08-writing
# Some watches ask first how one would like to write.
dump; xy=$(find_node "Keyboard" --contains) && adb shell input tap $xy && sleep 3 && shot 08-writing-keys
adb shell input text "Pittsburgh"; sleep 2; shot 08-written
adb shell input keyevent KEYCODE_ENTER; sleep 3
dump; for done in "Send" "Done"; do xy=$(find_node "$done") && adb shell input tap $xy && sleep 3 && break; done
expect "Pennsylvania" --contains && shot 09-found
# The page is headed Pittsburgh as well; the state is only on the button.
tap "Pennsylvania" --contains && expect "Feels like" --contains && sleep 3 && shot 10-second-place

# ---- Radar -------------------------------------------------------------------------------------------------
# The loop plays by itself, so its first pictures are taken without reading the screen.
open_at true
sleep 14
picture 11-radar-first
sleep 1; picture 11-radar-later
# A touch brings the buttons back. The one in the middle of the lower edge halts the loop, and then all can be read.
adb shell input tap $((W / 2)) $((H / 2)); sleep 1; picture 11-radar-buttons
adb shell input tap $((W / 2)) $((H * 78 / 100)); sleep 2
expect "Play" && shot 12-radar-halted
# A finger along the lower edge leafs through the pictures.
adb shell input swipe $((W * 17 / 100)) $((H * 80 / 100)) $((W * 60 / 100)) $((H * 94 / 100)) 900; sleep 1; shot 13-radar-sought
# A finger on the map moves it, and must not leave the page. One from the left edge has to.
adb shell input swipe $((W * 45 / 100)) $((H * 45 / 100)) $((W * 85 / 100)) $((H * 45 / 100)) 500; sleep 6
expect "Radar pictures" && shot 14-radar-moved
crown 6 && shot 15-radar-closer
crown -12 && sleep 4 && shot 15-radar-farther
tap "Back to" --contains && sleep 4 && shot 16-radar-back
adb shell input swipe $((W * 45 / 100)) $((H * 45 / 100)) $((W * 45 / 100)) $((H * 45 / 100)) 900; sleep 6; shot 17-radar-there
back
expect "Radar pictures" && tap "Layers" && shot 18-layers
tap "Map" && tap "Light" && shot 18-map-styles
back; back
expect "Radar pictures" && sleep 6 && shot 19-radar-light
adb shell input swipe 1 $((H / 2)) $((W * 9 / 10)) $((H / 2)) 300; sleep 1.5
expect "Feels like" --contains && shot 20-left-by-swipe

# ---- Settings ----------------------------------------------------------------------------------------------
scroll_to "Settings" && tap "Settings" && shot 21-settings
scroll_to "Accent color" && tap "Accent color" && shot 22-accent
back; back

# ---- Tiles -------------------------------------------------------------------------------------------------
# What the system asks for while the app is closed.
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell am kill "$PKG"
wear SURFACE version
for tile in WeatherTile DaysTile RadarTile; do
  if wear SURFACE add-tile --ecn component "$PKG/$CODE.glance.$tile"; then
    index=$(echo "$ANSWER" | grep -oE "Index=\[[0-9]+\]" | grep -oE "[0-9]+")
    wear SYSUI show-tile --ei index "${index:-0}"
    sleep 12
    expect "Pittsburgh" && shot "30-$tile"
  else
    fail "$tile could not be added"
  fi
done
adb shell input tap $((W / 2)) $((H / 2)); sleep 3
expect "Radar pictures" && picture 31-opened-by-tile

# ---- Complications -----------------------------------------------------------------------------------------
adb shell input keyevent KEYCODE_HOME; sleep 2
face=$(grep -oE "ComponentInfo\{[^}]+\}" "$OUT/wallpaper.txt" | head -n 1 | sed 's/.*{//; s/}//')
log "the watch face is $face"
for slot in $(seq 0 9) $(seq 100 107); do wear SURFACE set-complication --ecn component "$PKG/$CODE.glance.TemperatureSource" --ecn watchface "$face" --ei slot "$slot" --ei type 3; done
wear SYSUI show-watchface; sleep 8; shot 40-face
adb shell dumpsys activity services "$PKG" >"$OUT/services.txt"

# ---- A second start ----------------------------------------------------------------------------------------
app_log
adb shell am force-stop "$PKG"
adb shell am start -W -n "$APP" >/dev/null
expect "Feels like" --contains && shot 50-second-start
# Without a connection, what was loaded stays.
adb shell svc wifi disable; adb shell svc data disable; sleep 2
adb shell am force-stop "$PKG"
adb shell am start -W -n "$APP" >/dev/null
expect "Feels like" --contains && shot 51-offline
open_at true; sleep 5; picture 52-offline-radar
adb shell svc wifi enable; adb shell svc data enable

check_log
finish
