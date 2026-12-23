#!/usr/bin/env bash
# Only to compare map engines: opens the radar at a place, and takes pictures of the map moving and standing still.
set -u
APK=$1; OUT=$2; PKG=io.github.l0gic0l.materialradar; ACT=$PKG/com.l0gic0l.materialradar.MainActivity
HERE=$(cd "$(dirname "$0")" && pwd); mkdir -p "$OUT"
log() { echo "[look] $*" | tee -a "$OUT/steps.txt"; }
dump() { rm -f "$OUT/ui.xml"; adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml 2>&1 | grep -q "dumped to" && adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1; }
tap() { for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do dump; if xy=$(python3 "$HERE/ui.py" find "$OUT/ui.xml" "$@"); then adb shell input tap $xy; log "tap $1"; sleep 1.5; return 0; fi; adb get-state >/dev/null 2>&1 || { log "gone"; exit 1; }; sleep 0.5; done; log "not found: $1"; }
shot() { adb exec-out screencap -p >"$OUT/$1.png"; log "picture $1"; }
adb logcat -c; adb logcat >"$OUT/logcat.txt" 2>&1 & trap "kill $!" EXIT
adb shell settings put global hide_error_dialogs 1
adb shell dumpsys SurfaceFlinger | grep -m1 GLES | tee "$OUT/gl.txt"
adb install -r "$APK" | tail -n 1
adb shell am start -W -n "$ACT" --es screen search >/dev/null; sleep 3
tap "City or ZIP code" --contains; adb shell input text "Baton"; sleep 2; tap "Baton Rouge"; sleep 6; shot 1-weather
adb shell am start -n "$ACT" --es screen radar >/dev/null; sleep 15; shot 2-radar-plays; sleep 4; shot 3-radar-plays
adb shell am start -n "$ACT" --es screen weather >/dev/null; sleep 1
tap "Settings"; tap "Radar"; for _ in 1 2 3 4 5 6; do dump; python3 "$HERE/ui.py" find "$OUT/ui.xml" "Play by itself" >/dev/null && break; adb shell input swipe 540 1700 540 800 400; sleep 1; done
tap "Play by itself"; adb shell am start -n "$ACT" --es screen radar >/dev/null; sleep 8; shot 4-radar-stands
adb shell input swipe 540 700 540 1100 400; sleep 5; shot 5-radar-moved
adb shell am force-stop $PKG; adb shell am start -W -n "$ACT" --es screen radar >/dev/null; sleep 10; shot 6-radar-again
grep -iE "Mbgl|maplibre" "$OUT/logcat.txt" | grep -v HttpRequest | cut -c1-300 | sort | uniq -c | sort -rn | head -40
