#!/usr/bin/env bash
# Checks an APK against the product limits: under the size budget and no network permission.
# Usage: verify-apk.sh <apk> [budget-bytes]
set -euo pipefail
apk=$1
budget=${2:-15000000}
aapt2=$(ls -d "$ANDROID_HOME"/build-tools/*/aapt2 | sort -V | tail -1)

size=$(stat -c %s "$apk")
echo "$apk is $size bytes (budget $budget)"
test "$size" -lt "$budget" || { echo "APK is over the size budget" >&2; exit 1; }

permissions=$("$aapt2" dump permissions "$apk")
echo "$permissions"
if grep -q "android.permission.INTERNET" <<< "$permissions"; then
  echo "APK asks for network access" >&2
  exit 1
fi
