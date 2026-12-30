#!/usr/bin/env bash
# Runs on a connected device or emulator. Network off, so nothing here depends on or touches Reddit.
set -uo pipefail
OUT=${1:-device-report}; mkdir -p "$OUT/shots"
DBG=app.infinityreader.debug; REL=app.infinityreader; ACT=app.infinityreader.MainActivity
fail=0
note() { echo "$*" | tee -a "$OUT/summary.txt"; }
check() { if [ "$1" = 0 ]; then note "PASS  $2"; else note "FAIL  $2"; fail=1; fi; }
alive() { adb shell pidof "$1" >/dev/null; }

# These checks may never load Reddit. Android's own switches turn themselves back on, so probe the connection itself.
offline() {
  for host in 1.1.1.1 8.8.8.8; do
    if adb shell "echo | timeout 5 nc -w 4 $host 443" >/dev/null 2>&1; then note "FAIL  the device can reach the internet, so nothing was run. Cut its connection first."; exit 1; fi
  done
}
offline; note "PASS  the device cannot reach the internet"
adb shell cmd statusbar disable-for-setup true
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
note "Device: $(adb shell getprop ro.product.model | tr -d '\r'), Android $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r')), WebView $(adb shell dumpsys package com.google.android.webview | grep -m1 versionName | tr -d ' \r')"

# 1. Journeys through the app
adb install -r -g app/build/outputs/apk/debug/app-debug.apk >/dev/null; check $? "debug build installs"
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null
adb logcat -c
timeout 1500 adb shell am instrument -w -r "$DBG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/instrument.txt" 2>&1
grep -q "^OK (" "$OUT/instrument.txt"; check $? "journey tests: $(grep -E '^OK \(|^Tests run' "$OUT/instrument.txt" | tail -1 | tr -d '\r')"
# A phone with a narrow screen, or with large and bold text, has less room for the tab names. "density text bold"
adb shell cmd uimode night no >/dev/null
for small in "480 1.0 0" "480 1.3 300" "540 1.3 300" "540 2.0 0"; do
  set -- $small
  adb shell wm density $1; adb shell settings put system font_scale $2; adb shell settings put secure font_weight_adjustment $3; sleep 4
  timeout 300 adb shell am instrument -w -r -e class app.infinityreader.JourneyTest#tabLabelsAreNeverCut "$DBG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/tabs-$1-$2.txt" 2>&1
  grep -q "^OK (1 test)" "$OUT/tabs-$1-$2.txt"; check $? "tab names fit: density $1, text $2, extra weight $3"
done
adb shell wm density reset; adb shell settings put system font_scale 1.0; adb shell settings put secure font_weight_adjustment 0; sleep 4
# The real RedReader, from F-Droid. It cannot reach Reddit here either: this checks the hand-over, not the reading.
RR=org.quantumbadger.redreader
adb install redreader.apk >/dev/null; check $? "RedReader $(adb shell dumpsys package $RR | grep -m1 versionName | tr -d ' \r') installs"
timeout 300 adb shell am instrument -w -r -e class app.infinityreader.JourneyTest#homeOpensPlacesInRedReader "$DBG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/redreader.txt" 2>&1
grep -q "^OK (1 test)" "$OUT/redreader.txt" && ! grep -q "STATUS_CODE: -[34]" "$OUT/redreader.txt"; check $? "places chosen in the app open in RedReader, and Back returns"
adb logcat -d > "$OUT/logcat-journeys.txt"
adb pull "/sdcard/Android/data/$DBG/files/shots" "$OUT/" >/dev/null 2>&1

# 2. The release build, which is the one people install: fresh install, then an upgrade that must keep data
adb uninstall "$REL" >/dev/null 2>&1
adb install release-1/app-release.apk >/dev/null; check $? "release build 1 installs"
adb shell am start -W -n "$REL/$ACT" >/dev/null; sleep 6; alive "$REL"; check $? "release build 1 starts"
adb shell run-as "$REL" ls >/dev/null 2>&1; [ $? -ne 0 ]; check $? "release build is not debuggable"
adb shell input keyevent HOME; sleep 2
adb install -r release-2/app-release.apk >/dev/null; check $? "release build 2 installs over build 1"
adb shell dumpsys package "$REL" | grep -q "versionCode=2 "; check $? "version is now build 2"
adb logcat -c
adb shell am start -W -n "$REL/$ACT" >/dev/null; sleep 6; alive "$REL"; check $? "release build 2 starts after the upgrade"

# With RedReader present, every kind of Reddit address goes to the right screen in it
goes() {
  adb shell am start -W -a android.intent.action.VIEW -d "'$1'" -n "$REL/$ACT" >/dev/null; sleep 7
  adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | tr -d '\r' > "$OUT/top.txt"
  grep -q "$RR/.*$2" "$OUT/top.txt"; check $? "in RedReader: $3"
  adb exec-out screencap -p > "$OUT/shots/redreader-$4.png"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -oE 'text="[^"]+"' | head -40 > "$OUT/redreader-$4.txt"
}
goes "https://www.reddit.com/r/popular/top/?t=week" PostListingActivity "Popular, top this week" popular
goes "https://www.reddit.com/r/space+science/new/" PostListingActivity "a custom feed" custom
goes "https://www.reddit.com/search/?q=blue+moon" PostListingActivity "a search" search
goes "https://www.reddit.com/r/space/search/?q=moon&restrict_sr=1" PostListingActivity "a search in one community" search-sub
goes "https://www.reddit.com/r/space/comments/abc123/a_title/?utm_source=share" CommentListingActivity "a post" post
adb uninstall "$RR" >/dev/null; check $? "RedReader is removed"
adb shell am start -W -n "$REL/$ACT" >/dev/null; sleep 20
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -q "Try again"; check $? "without RedReader the website is used again"

# 3. Links from other apps, and being stopped by the system
adb shell am start -W -a android.intent.action.VIEW -d "https://www.reddit.com/r/space/top/?t=week" -n "$REL/$ACT" >/dev/null; sleep 4
adb exec-out screencap -p > "$OUT/shots/release-link.png"; alive "$REL"; check $? "opens a Reddit link"
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "nothing_useful_here" -n "$REL/$ACT" >/dev/null; sleep 2; alive "$REL"; check $? "survives shared text with no link"
adb shell input keyevent HOME; sleep 3; adb shell am kill "$REL"; sleep 2
alive "$REL"; [ $? -ne 0 ]; check $? "the system stopped the app in the background"
adb shell am start -W -n "$REL/$ACT" >/dev/null; sleep 5; alive "$REL"; check $? "comes back after being stopped"
adb shell am send-trim-memory "$REL" RUNNING_CRITICAL 2>/dev/null; sleep 2; alive "$REL"; check $? "survives a low-memory warning"
for r in 1 0 3 0; do adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation $r; sleep 2; done; alive "$REL"; check $? "survives turning the phone"
adb shell wm size 1600x2200; adb shell wm density 240; sleep 4; adb exec-out screencap -p > "$OUT/shots/release-tablet.png"; alive "$REL"; check $? "survives a tablet-sized screen"
adb shell wm size reset; adb shell wm density reset; sleep 3

adb shell cmd uimode night yes; sleep 20; adb exec-out screencap -p > "$OUT/shots/release-dark.png"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -q "Try again"; check $? "the Reddit tab is still drawn after the theme changes"
adb shell cmd uimode night no; sleep 3

# 4. Random tapping
adb shell monkey -p "$REL" --pct-syskeys 0 --pct-appswitch 0 --pct-nav 0 --pct-majornav 0 --ignore-crashes --ignore-timeouts --throttle 60 -s 20270112 4000 > "$OUT/monkey.txt" 2>&1
grep -q "Events injected: 4000" "$OUT/monkey.txt"; check $? "4000 random touches"
offline

# 5. Numbers. An emulator is much slower than a phone: these are for comparing builds, not for boasting.
adb shell am force-stop "$REL"
for i in $(seq 1 12); do adb shell am force-stop "$REL"; sleep 1.5; adb shell am start -W -n "$REL/$ACT" | grep TotalTime | tr -dc '0-9\n'; sleep 2; done > "$OUT/cold.txt"
for i in $(seq 1 12); do adb shell input keyevent HOME; sleep 1; adb shell am start -W -n "$REL/$ACT" | grep TotalTime | tr -dc '0-9\n'; sleep 1; done > "$OUT/warm.txt"
med() { sort -n "$1" | awk '{a[NR]=$1} END{print (NR%2)?a[(NR+1)/2]:(a[NR/2]+a[NR/2+1])/2}'; }
note "NUMBER cold start, median of 12: $(med "$OUT/cold.txt") ms"
note "NUMBER warm start, median of 12: $(med "$OUT/warm.txt") ms"
sleep 3; adb shell dumpsys meminfo "$REL" > "$OUT/meminfo.txt"; note "NUMBER memory after start: $(grep -m1 'TOTAL PSS' "$OUT/meminfo.txt" | awk '{print $3}') kB"
note "NUMBER release file: $(stat -c %s release-2/app-release.apk) bytes"

adb logcat -d > "$OUT/logcat-release.txt"
# Only this app counts. The emulator's own home screen has been seen to crash.
grep -hE "Process: $REL|ANR in $REL|>>> $REL" -A 25 "$OUT"/logcat-*.txt > "$OUT/crashes.txt"; [ ! -s "$OUT/crashes.txt" ]; check $? "no crash or freeze in the logs"
# Android's own window tokens are not secrets, so they are left out.
grep -hiE "set-cookie|cookie: |token_v2|authorization:|bearer |password=" "$OUT"/logcat-release.txt > "$OUT/leaks.txt"; [ ! -s "$OUT/leaks.txt" ]; check $? "no cookies, tokens or passwords in the logs"
exit $fail
