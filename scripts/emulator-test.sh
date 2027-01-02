#!/usr/bin/env bash
# Runs one share of the tests on the emulator that is already started and collects what they saw.
# Usage: emulator-test.sh API SHARE SHARES
set -uo pipefail
out=seen/android-$1
mkdir -p "$out"
if [ "$1" = 24 ]; then
  # The oldest Android also speaks Persian, like the phones of most users: that changes how numbers are written.
  adb root && adb wait-for-device
  adb shell 'setprop persist.sys.locale fa-IR; setprop sys.boot_completed 0; setprop ctl.restart zygote'
  timeout 180 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
  adb shell input keyevent 82
  adb shell getprop persist.sys.locale
fi
adb install -r apps/app-release.apk && adb install -r apps/e2e-debug.apk || exit 1
adb shell mkdir -p /data/local/tmp/shots
# A phone that has just started is busy with itself: errors of other apps must not cover ours.
adb shell settings put global hide_error_dialogs 1
adb shell am start -W -n app.matnyar/.MainActivity
sleep 20
adb shell screencap -p /data/local/tmp/shots/start-1-ready.png
adb logcat -c
timeout 1200 adb shell am instrument -w -e shardIndex "$2" -e numShards "$3" \
  app.matnyar.e2e/androidx.test.runner.AndroidJUnitRunner | tee "$out/tests-$2.txt"
adb pull /data/local/tmp/shots "$out" > /dev/null
adb pull /sdcard/Download "$out" > /dev/null
adb logcat -d > "$out/log-$2.txt"
grep -E -A25 'FATAL EXCEPTION|ANR in|signal [0-9]+ \(SIG' "$out/log-$2.txt" | head -150 > "$out/crashes-$2.txt"
grep -q '^OK (' "$out/tests-$2.txt"
