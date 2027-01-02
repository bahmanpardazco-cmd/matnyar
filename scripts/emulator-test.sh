#!/usr/bin/env bash
# Runs the tests on the emulator that is already started and collects what they saw.
set -uo pipefail
out=seen/android-$1
mkdir -p "$out"
adb install -r apps/app-release.apk && adb install -r apps/e2e-debug.apk || exit 1
adb shell mkdir -p /data/local/tmp/shots
adb logcat -c
timeout 1500 adb shell am instrument -w app.matnyar.e2e/androidx.test.runner.AndroidJUnitRunner | tee "$out/tests.txt"
adb pull /data/local/tmp/shots "$out" > /dev/null
adb pull /sdcard/Download "$out" > /dev/null
adb logcat -d > "$out/log.txt"
grep -E -A25 'FATAL EXCEPTION|ANR in|signal [0-9]+ \(SIG' "$out/log.txt" | head -150 > "$out/crashes.txt"
grep -q '^OK (' "$out/tests.txt"
