#!/usr/bin/env bash
# Installs the debug APK on the running emulator, opens it twice (fresh and after a kill), and
# fails if the app crashes, stops responding or leaves the foreground.
set -euo pipefail
apk=app/build/outputs/apk/debug/app-debug.apk
package=dev.mono.offline
activity=$package/dev.mono.ui.MainActivity
out=smoke
mkdir -p "$out"

launch() {
  adb shell am start -W -n "$activity" > "$out/start-$1.txt"
  sleep 8
  adb exec-out screencap -p > "$out/$1.png"
  adb shell dumpsys activity activities > "$out/activities-$1.txt"
  grep -Eq "(topResumedActivity|mResumedActivity).*$package" "$out/activities-$1.txt" \
    || { echo "$package is not in the foreground ($1)"; exit 1; }
}

adb logcat -c
adb install -r "$apk"
launch first
adb shell am force-stop "$package"
launch relaunch

adb logcat -d > "$out/logcat.txt"
if grep -qE "FATAL EXCEPTION|ANR in $package" "$out/logcat.txt"; then
  grep -E -A12 "FATAL EXCEPTION|ANR in $package" "$out/logcat.txt" | head -60
  exit 1
fi
adb shell pidof "$package" > /dev/null
