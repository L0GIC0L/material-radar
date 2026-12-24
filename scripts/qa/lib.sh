# What the scripts here have in common: they read this once they have set APK, OUT, PHONE and PKG.
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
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
  for _ in 1 2 3 4 5 6; do dump && break; sleep 1; done
  if [ -f "$OUT/ui.xml" ]; then python3 "$HERE/ui.py" summary "$OUT/ui.xml" >"$OUT/$1.txt"; else fail "no UI dump for $1"; fi
}

# A film of $2 seconds, since pictures do not tell whether something moves smoothly. Not every emulator can make one.
film() {
  adb shell screenrecord --time-limit "$2" --bit-rate 16000000 /sdcard/film.mp4 >/dev/null 2>&1
  adb pull /sdcard/film.mp4 "$OUT/$1.mp4" >/dev/null 2>&1 && log "film $1.mp4"
  adb shell rm -f /sdcard/film.mp4 >/dev/null 2>&1
}

# How many frames the app draws in $1 seconds. An emulator has no graphics chip, so a real device should get more.
frames() {
  adb shell dumpsys gfxinfo "$PKG" reset >/dev/null; sleep "$1"
  log "in $1 s: $(adb shell dumpsys gfxinfo "$PKG" | tr -d '\r' | grep -m 1 "Total frames rendered")"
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

# Waits for the weather, of which $1 is a part. The weather service counts requests by address, and this machine shares
# its own with many others. When they have asked too much within a minute, the app offers to try again.
weather() {
  local tries=0
  for _ in $(seq 1 60); do
    alive
    if dump; then
      if find_node "$1" --contains >/dev/null; then log "ok: '$1' is shown"; return 0; fi
      if find_node "Try again" >/dev/null; then
        tries=$((tries + 1))
        [ "$tries" -gt 6 ] && break
        log "no weather yet: $(grep -oE 'No connection|The service [^"]*' "$OUT/ui.xml" | head -n 1)"
        sleep 25
        # The app looks again by itself, too.
        if dump && xy=$(find_node "Try again"); then adb shell input tap $xy; log "tap 'Try again' at $xy"; sleep 3; fi
      fi
    fi
    sleep 1
  done
  picture "fail-$FAILS"
  # Nothing after this could succeed.
  log "FAIL: there is no weather to be had; to this machine the service says: $(curl -sS --max-time 20 "https://api.open-meteo.com/v1/forecast?latitude=40.44&longitude=-80&current=temperature_2m" 2>&1 | cut -c 1-300)"
  exit 1
}

# Waits for the emulator's network. When the device unlocks while the settings of its SIM card are still being loaded,
# Android 14 tells nobody that they are there, and never turns to mobile data. Off and on again, the radio loads them anew.
online() {
  local i net
  for i in $(seq 1 40); do
    alive
    net=$(adb shell dumpsys connectivity 2>/dev/null | tr -d '\r' | sed -n 's/^ *Active default network: \([0-9][0-9]*\).*/\1/p' | head -n 1)
    [ -n "$net" ] && { log "the emulator's network is $net"; return 0; }
    if [ $((i % 10)) = 0 ]; then
      log "no network yet, so the radio goes off and on"
      adb shell cmd connectivity airplane-mode enable; sleep 3; adb shell cmd connectivity airplane-mode disable
    fi
    sleep 2
  done
  log "the emulator seems to have no network"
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

app_log() {
  PID=$(adb shell pidof -s "$PKG" | tr -d '\r')
  [ -n "$PID" ] && adb logcat -d --pid "$PID" >>"$OUT/logcat-app.txt"
}

# Starts the log and installs the app, as if it had never been there.
begin() {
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
  online
}

# Evidence: crashes, hangs and whether the app is still running.
check_log() {
  adb logcat -b crash -d >"$OUT/crash.txt"
  if app_log; then log "app still running (pid $PID)"; else fail "app is not running at the end"; fi
  if grep -q "$PKG" "$OUT/crash.txt"; then fail "crash in the crash buffer"; fi
  if grep -q "ANR in $PKG" "$OUT/logcat.txt"; then fail "the app stopped responding"; fi
  adb shell dumpsys gfxinfo "$PKG" | head -n 40 >"$OUT/gfxinfo.txt"
}

finish() {
  log "$FAILS failure(s)"
  [ "$FAILS" -eq 0 ]
}
