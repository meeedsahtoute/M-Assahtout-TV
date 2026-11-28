#!/usr/bin/env bash
set -euo pipefail

mkdir -p scenes
echo "── Emulator ABI & Display ──"
ABILIST=$(adb shell getprop ro.product.cpu.abilist | tr -d '\r')
WMSIZE=$(adb shell wm size | tr -d '\r')
echo "abilist=$ABILIST | $WMSIZE"

# Dismiss any initial setup/launcher dialog if present
adb shell input keyevent 3 || true
sleep 1

adb install -r dist/M-Assahtout-TV-x86_64.apk
adb shell pm clear com.streamtube.tv
adb shell settings put global animator_duration_scale 1.0
adb shell settings put global transition_animation_scale 1.0
adb shell settings put global window_animation_scale 1.0
adb logcat -c || true

echo "── Starting 1080p screenrecord BEFORE app launch ──"
adb shell "screenrecord --size 1920x1080 --bit-rate 8000000 --time-limit 45 /sdcard/tv_showcase.mp4" >/tmp/sr.log 2>&1 &
REC_PID=$!
sleep 0.5

if ! adb shell pidof screenrecord >/dev/null 2>&1; then
  echo "screenrecord --size 1920x1080 failed ($(cat /tmp/sr.log)); retrying native screenrecord..."
  adb shell "screenrecord --bit-rate 8000000 --time-limit 45 /sdcard/tv_showcase.mp4" >/tmp/sr.log 2>&1 &
  REC_PID=$!
  sleep 0.5
fi

echo "── Scene 1 (0s -> 4.8s): Launching MainActivity directly ──"
adb shell am start -W -n com.streamtube.tv/.MainActivity
sleep 2.0

echo "── MANDATORY PRE-FLIGHT GATE #2: Verify app running & in foreground ──"
APP_PID=$(adb shell pidof com.streamtube.tv | tr -d '\r' || true)
FOCUS_DUMP=$(adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" | tr -d '\r' || true)
echo "APP_PID=$APP_PID"
echo "$FOCUS_DUMP"

if [ -z "$APP_PID" ] || ! echo "$FOCUS_DUMP" | grep -q "com.streamtube.tv"; then
  echo "❌ PRE-FLIGHT GATE #2 FAILED: com.streamtube.tv is NOT running in the foreground!"
  adb logcat -d *:E AndroidRuntime:E || true
  adb shell "pkill -2 screenrecord || true"
  exit 1
fi

sleep 2.8
adb exec-out screencap -p > scenes/scene1_welcome.png

echo "── Scene 2 (4.8s -> 9.5s): Open Split-Screen Google OAuth 2.0 TV Device Flow ──"
adb shell input keyevent 23 # KEYCODE_DPAD_CENTER -> Sign In / Sign Up with Google
sleep 4.2
adb exec-out screencap -p > scenes/scene2_oauth_qr.png

echo "── Scene 3 (9.5s -> 15s): Continue as Guest & reveal HomeScreen header Sign In ──"
adb shell input keyevent 4 # KEYCODE_BACK -> dismiss welcome/auth into Guest mode
sleep 1.8
adb shell input keyevent 19 # KEYCODE_DPAD_UP -> highlight header Sign In pill
sleep 1.8
adb exec-out screencap -p > scenes/scene3_home.png

echo "── Scene 4 (15s -> 26s): Navigation Rail Account item -> Subscriptions -> Library ──"
adb shell input keyevent 21 # KEYCODE_DPAD_LEFT -> open CollapsibleNavigationRail
sleep 1.0
for i in 1 2 3 4 5 6; do
  adb shell input keyevent 20 # KEYCODE_DPAD_DOWN -> bottom Account / Sign In item
  sleep 0.25
done
sleep 1.4
adb exec-out screencap -p > scenes/scene4_rail.png

for i in 1 2 3 4 5; do
  adb shell input keyevent 19 # KEYCODE_DPAD_UP -> Subscriptions
  sleep 0.25
done
adb shell input keyevent 23 # KEYCODE_DPAD_CENTER -> open SubscriptionsScreen
sleep 2.4
adb exec-out screencap -p > scenes/scene5_subscriptions.png

adb shell input keyevent 21 # KEYCODE_DPAD_LEFT -> open rail
sleep 0.8
for i in 1 2 3; do
  adb shell input keyevent 20 # KEYCODE_DPAD_DOWN -> Library
  sleep 0.25
done
adb shell input keyevent 23 # KEYCODE_DPAD_CENTER -> open LibraryScreen
sleep 2.4
adb exec-out screencap -p > scenes/scene6_library.png

# Verify app remained alive through the entire walkthrough
FINAL_PID=$(adb shell pidof com.streamtube.tv | tr -d '\r' || true)
echo "FINAL_PID=$FINAL_PID"
if [ -z "$FINAL_PID" ]; then
  echo "❌ App crashed during walkthrough!"
  adb logcat -d *:E AndroidRuntime:E || true
  adb shell "pkill -2 screenrecord || true"
  exit 1
fi

echo "── Stopping screenrecord cleanly ──"
adb shell "pkill -2 screenrecord || kill -2 \$(pidof screenrecord) || true"
wait "$REC_PID" || true
sleep 3

adb pull /sdcard/tv_showcase.mp4 M-Assahtout-TV-Showcase.mp4 || true
if [ ! -s M-Assahtout-TV-Showcase.mp4 ]; then
  echo "❌ screenrecord produced empty file:"
  cat /tmp/sr.log || true
  adb logcat -d -t 80 || true
  exit 1
fi

ls -lh M-Assahtout-TV-Showcase.mp4 scenes/
if command -v ffprobe >/dev/null 2>&1; then
  ffprobe -v error -show_entries stream=width,height,codec_name,duration -of default=noprint_wrappers=1 M-Assahtout-TV-Showcase.mp4 || true
fi
