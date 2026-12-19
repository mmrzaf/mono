#!/usr/bin/env bash
# Installs the debug APK on the running emulator, opens it, and fails if the app crashes.
set -euo pipefail
apk=app/build/outputs/apk/debug/app-debug.apk
out=smoke
mkdir -p "$out"
adb logcat -c
adb install -r "$apk"
adb shell am start -W -n dev.mono.offline/dev.mono.ui.MainActivity
sleep 8
adb exec-out screencap -p > "$out/launch.png"
adb logcat -d > "$out/logcat.txt"
if grep -q "FATAL EXCEPTION" "$out/logcat.txt"; then
  grep -A12 "FATAL EXCEPTION" "$out/logcat.txt" | head -40
  exit 1
fi
adb shell pidof dev.mono.offline > /dev/null
