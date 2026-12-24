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

# What is on the screen, as the system calls it.
in_front() { adb shell dumpsys activity activities | tr -d '\r' | grep -m 1 "ResumedActivity" | grep -oE "[A-Za-z0-9_.]+/[A-Za-z0-9_.]+"; }
# Starts the app, and once more if something else covers it, as may happen for a while after the watch was switched on.
start() {
  for _ in $(seq 1 10); do
    adb shell am start -W -n "$APP" >/dev/null
    sleep 4
    case $(in_front) in "$PKG"/*) return 0 ;; esac
    log "in front of the app: $(in_front)"
  done
  fail "the app does not come to the front"
}
# Opens the app on the weather or, with true, on the radar, just as its tiles do.
open_at() { adb shell am start -a android.intent.action.VIEW -f 0x14000000 -n "$APP" --ez radar "${1:-false}" >/dev/null; sleep 3; }
# Slowly, so that nothing is passed by.
scroll_down() { adb shell input swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 3 / 10)) 900; sleep 1; }
# Scrolls down until $1 is well within the round screen, where a finger can reach it, or the list has come to its end.
scroll_to() {
  local at last=""
  for _ in $(seq 1 20); do
    alive
    dump
    if at=$(find_node "$@"); then
      [ "${at#* }" -le $((H * 72 / 100)) ] || [ "$at" = "$last" ] && return 0
      adb shell input swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 4 / 10)) 600; sleep 1
    else
      scroll_down
    fi
    last=$at
  done
}
to_top() { for _ in $(seq 1 "${1:-6}"); do adb shell input swipe $((W / 2)) $((H * 3 / 10)) $((W / 2)) $((H * 9 / 10)) 150; done; sleep 1.5; }
# Turns the crown by $1 notches; less than 0 is the way that lists go down and the map comes closer. Before Android 15
# there is no command for it, but there the emulator lets one act as root and write to the crown itself. That one counts
# in small steps, of which 60 do as much as a notch.
crown() {
  local way=1 said=""
  [ "$1" -lt 0 ] && way=-1
  if [ "$API" -lt 35 ]; then
    CROWN=${CROWN:-$(adb shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/ { at = $NF } /name:.*[Rr]otary/ { print at; exit }')}
    [ -n "$CROWN" ] || { fail "this watch has no crown to turn"; return 1; }
  fi
  for _ in $(seq 1 "${1#-}"); do
    if [ "$API" -lt 35 ]; then said+=$(adb shell "su 0 sendevent $CROWN 2 8 $((way * 60)); su 0 sendevent $CROWN 0 0 0" 2>&1)
    else said+=$(adb shell input rotaryencoder scroll --axis "SCROLL,$way" 2>&1); fi
  done
  [ -z "$said" ] || { fail "the crown cannot be turned: $said"; return 1; }
  log "turned the crown by $1"
  sleep 2
}
# A finger that comes from the left edge, which is how one goes back on a watch. It takes its time: this waits for the app
# after each movement, and the page behind may need a quarter of a second to appear on an emulator. A quicker swipe
# would be over by then, less than half way across, where a real finger is felt all the way.
swipe_back() { adb shell input swipe 1 $((H / 2)) $((W * 9 / 10)) $((H / 2)) 1000; sleep 2; }
# Touches the keys for $1 one after the other. They lie in the same places on every round watch, here in thousandths.
touch_keys() {
  local rows=(qwertyuiop asdfghjkl zxcvbnm) x=(85 96 180) step=(92 101 107) y=(432 581 730) taps="" i r key before
  for ((i = 0; i < ${#1}; i++)); do
    key=${1:i:1}
    for r in 0 1 2; do
      before=${rows[r]%%"${key,,}"*}
      [ "$before" = "${rows[r]}" ] || taps+="input tap $(((x[r] + ${#before} * step[r]) * W / 1000)) $((y[r] * H / 1000)); "
    done
  done
  adb shell "$taps"
}
# Writes $1 on the system's page for that and sends it with the arrow at the upper right. The keyboard cannot be read
# from outside, but where the system goes afterwards can, and what the app was given: the title of the page is that. A
# slow emulator still builds the keyboard while the first letters are touched, and loses them. Not every version takes
# what adb writes, nor the Enter key.
write() {
  local way xy
  # Otherwise it asks for this when it is opened for the first time, each version in its own way.
  adb shell pm grant com.google.android.inputmethod.latin android.permission.READ_CONTACTS
  for way in finger finger-again adb; do
    dump; xy=$(find_node "Keyboard" --contains) && adb shell input tap $xy && sleep 3
    if [ "$way" = adb ]; then adb shell input text "$1"; else touch_keys "$1"; fi
    sleep 2; picture "08-written-by-$way"
    adb shell input tap $((W * 83 / 100)) $((H * 29 / 100)); sleep 3
    case $(in_front) in *inputmethod*) log "the arrow does not send it"; adb shell input keyevent KEYCODE_ENTER; sleep 3 ;; esac
    case $(in_front) in
      "$PKG"/*)
        dump; find_node "$1" >/dev/null && { log "written by $way"; return 0; }
        log "the keyboard lost letters"; scroll_to "Another name"; tap "Another name"; sleep 3 ;;
      *) log "in front of the app: $(in_front)" ;;
    esac
  done
}
# Whether the screen looks different in two pictures.
differ() { if cmp -s "$OUT/$1.png" "$OUT/$2.png"; then fail "$3"; else log "ok: $1 and $2 differ"; fi; }
# Asks Wear OS for something to be tried out: $1 is SURFACE or SYSUI, then the operation and what it needs.
wear() {
  local of=$1 what=$2
  shift 2
  ANSWER=$(adb shell am broadcast -a "com.google.android.wearable.app.DEBUG_$of" --es operation "$what" "$@" | tr -d '\r' | grep "result=")
  log "$what: $ANSWER"
  case $ANSWER in *result=1*) return 0 ;; *) return 1 ;; esac
}

# Leaves the app for the watch face without pressing a key, after which the system would mark whatever can be tapped.
to_face() { wear SYSUI show-watchface; sleep 3; }
# On the smallest screens this is the last of the weather that can be seen without scrolling.
weather_shown() { weather "High "; }
# One that was added a moment ago is not always there yet.
show_tile() { for _ in 1 2 3 4 5; do wear SYSUI show-tile --ei index "$1" && return 0; sleep 3; done; fail "tile $1 cannot be shown"; }

API=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
# On its charger, where an emulator always is, a watch covers whatever is open with a picture of that.
adb shell dumpsys battery unplug
# Left alone, it shows its face again after a few seconds.
adb shell settings put system screen_off_timeout 1800000
begin
adb shell input keyevent KEYCODE_WAKEUP
shot 00-face
adb shell dumpsys wallpaper >"$OUT/wallpaper.txt"
adb shell pm list packages >"$OUT/packages.txt"

# ---- First start -------------------------------------------------------------------------------------------
start
expect "Where are you?" && shot 01-welcome
# The emulator is in Baton Rouge. Only a position that arrives while the app looks for one counts.
(for _ in $(seq 1 60); do adb emu geo fix -91.1874 30.4515; sleep 1; done) >/dev/null 2>&1 &
tap "Use my location" && sleep 2 && shot 02-permission
scroll_to "While using" --contains; tap "While using" --contains
sleep 3; weather_shown && sleep 4
shot 03-weather
for n in 1 2 3 4 5 6 7 8; do scroll_down; shot "04-more-$n"; done
to_top
scroll_to "Next hours" && tap "Next hours" && expect "Hours" && shot 05-hours && swipe_back
scroll_to "Next days" && tap "Next days" && expect "14 days" && shot 06-days && back

# ---- Places ------------------------------------------------------------------------------------------------
scroll_to "Places" && tap "Places" && shot 07-places
scroll_to "Add a place" && tap "Add a place" && sleep 4 && shot 08-writing
write "Pittsburgh"
expect "Pennsylvania" --contains && shot 09-found
# The page is headed Pittsburgh as well; the state is only on the button.
tap "Pennsylvania" --contains && sleep 3
weather_shown && sleep 3 && shot 10-second-place

# ---- Radar -------------------------------------------------------------------------------------------------
# The loop plays by itself, so its first pictures are taken without reading the screen.
open_at true
sleep 14
picture 11-radar-first
sleep 1; picture 11-radar-later
frames 5
film 11-radar 8
# A touch brings the buttons back. The one in the middle of the lower edge halts the loop, and then all can be read.
adb shell input tap $((W / 2)) $((H / 2)); sleep 1; picture 11-radar-buttons
adb shell input tap $((W / 2)) $((H * 78 / 100)); sleep 2
expect "Play" && shot 12-radar-halted
# A finger along the lower edge leafs through the pictures.
adb shell input swipe $((W * 17 / 100)) $((H * 80 / 100)) $((W * 60 / 100)) $((H * 94 / 100)) 900; sleep 1; shot 13-radar-sought
# A finger on the map moves it, and must not leave the page. One from the left edge has to.
adb shell input swipe $((W * 45 / 100)) $((H * 45 / 100)) $((W * 85 / 100)) $((H * 45 / 100)) 500; sleep 6
expect "Radar pictures" && shot 14-radar-moved
crown -2 && sleep 5 && shot 15-radar-closer && differ 14-radar-moved 15-radar-closer "the crown does not zoom in"
crown 5 && sleep 5 && shot 15-radar-farther && differ 15-radar-closer 15-radar-farther "the crown does not zoom out"
tap "Back to" --contains && sleep 4 && shot 16-radar-back
adb shell input swipe $((W * 45 / 100)) $((H * 45 / 100)) $((W * 45 / 100)) $((H * 45 / 100)) 900; sleep 6; shot 17-radar-there
back
expect "Radar pictures" && tap "Layers" && shot 18-layers
tap "Map" && scroll_to "Light" && tap "Light" && shot 18-map-styles
back; back
expect "Radar pictures" && sleep 6 && shot 19-radar-light
swipe_back
# The list behind is where it was left.
to_top
expect "High " --contains && shot 20-left-by-swipe

# ---- Settings ----------------------------------------------------------------------------------------------
scroll_to "Settings" && tap "Settings" && expect "Temperature" && shot 21-settings
scroll_to "Accent color" && tap "Accent color" && shot 22-accent

# ---- Tiles -------------------------------------------------------------------------------------------------
# What the system asks for while the app is closed. They are about the first place, which is where the watch is.
to_face
adb shell am kill "$PKG"
wear SURFACE version
for tile in WeatherTile DaysTile RadarTile; do
  if wear SURFACE add-tile --ecn component "$PKG/$CODE.glance.$tile"; then
    index=$(echo "$ANSWER" | grep -oE "Index=\[[0-9]+\]" | grep -oE "[0-9]+")
    show_tile "${index:-0}"; sleep 8
    picture "30-$tile"
    expect "Baton Rouge" --contains
  else
    fail "$tile could not be added"
  fi
done
# The radar's picture is made in the background, and only with it comes the name of those who drew the map.
show_tile "${index:-0}"; sleep 3
expect "OpenStreetMap" --contains && picture 30-RadarTile-made
show_tile "${index:-0}"; sleep 3
adb shell input tap $((W / 2)) $((H / 2)); sleep 6
expect "Radar pictures" && picture 31-opened-by-tile

# ---- Complications -----------------------------------------------------------------------------------------
# The face that shows while the watch starts has none, so one of Google's takes its place.
to_face
faces=com.google.android.wearable.watchface
face=$faces.rwf/$faces.numerique.NumeriqueWatchFaceService
for trial in 1 2 3; do
  wear SURFACE set-watchface --ecn component "$face" || fail "the watch face cannot be changed"
  sleep 6
  set=0
  slot=0
  for source in TemperatureSource RainSource WindSource SunSource; do
    wear SURFACE set-complication --ecn component "$PKG/$CODE.glance.$source" --ecn watchface "$face" --ei slot "$slot" --ei type 3 && set=$((set + 1))
    slot=$((slot + 1))
  done
  # Trial, not to stay: does it work again after the face was taken off?
  log "trial $trial: $set of 4 are on the face"
  [ "$trial" = 3 ] && break
  # Now and then a face says that it has no room for any, and goes on saying so until it has been taken off.
  wear SURFACE unset-watchface
  sleep 6
done
[ "$set" -gt 0 ] || fail "no complication could be put on the face"
wear SYSUI show-watchface; sleep 10; shot 40-face
adb shell dumpsys activity services "$PKG" >"$OUT/services.txt"

# ---- A second start ----------------------------------------------------------------------------------------
app_log
adb shell am force-stop "$PKG"
start
expect "High " --contains && shot 50-second-start
# Without a connection, what was loaded stays.
adb shell svc wifi disable; adb shell svc data disable; adb shell cmd connectivity airplane-mode enable; sleep 3
adb shell am force-stop "$PKG"
start
expect "High " --contains && shot 51-offline
open_at true; sleep 5; picture 52-offline-radar
adb shell cmd connectivity airplane-mode disable; adb shell svc wifi enable; adb shell svc data enable

check_log
finish
