#!/usr/bin/env bash
set -euo pipefail

echo "── Emulator ABI & Display ──"
ABILIST=$(adb shell getprop ro.product.cpu.abilist | tr -d '\r')
WMSIZE=$(adb shell wm size | tr -d '\r')
echo "abilist=$ABILIST | $WMSIZE"

APK_TO_INSTALL="M-Assahtout-TV.apk"
if ! adb install -r "$APK_TO_INSTALL"; then
  echo "Direct install failed on x86 emulator; injecting x86 libstreamtube_core.so into release APK..."
  rustup target add i686-linux-android || true
  if ! command -v cargo-ndk >/dev/null 2>&1; then
    cargo install cargo-ndk --locked
  fi
  SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/usr/local/lib/android/sdk}}"
  NDK_DIR=$(ls -d "${SDK_ROOT}"/ndk/* 2>/dev/null | sort -V | tail -n 1)
  export ANDROID_NDK_HOME="$NDK_DIR"
  export ANDROID_NDK_ROOT="$NDK_DIR"
  mkdir -p patch_apk/lib/x86
  cargo ndk -t x86 --platform 26 -o patch_apk/lib build -p streamtube-android --release
  rm -f M-Assahtout-TV-patched.apk
  cp "$APK_TO_INSTALL" M-Assahtout-TV-patched.apk
  (cd patch_apk && zip -0 ../M-Assahtout-TV-patched.apk lib/x86/libstreamtube_core.so)
  BUILD_TOOLS_DIR=$(ls -d "${SDK_ROOT}"/build-tools/* | sort -V | tail -n 1)
  "${BUILD_TOOLS_DIR}/zipalign" -f 4 M-Assahtout-TV-patched.apk M-Assahtout-TV-aligned.apk
  keytool -genkeypair -v -keystore debug_tv.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 1000 \
    -dname "CN=Android Debug,O=Android,C=US"
  "${BUILD_TOOLS_DIR}/apksigner" sign --ks debug_tv.keystore \
    --ks-pass pass:android --key-pass pass:android \
    --out M-Assahtout-TV-x86.apk M-Assahtout-TV-aligned.apk
  APK_TO_INSTALL="M-Assahtout-TV-x86.apk"
  adb install -r "$APK_TO_INSTALL"
fi

adb shell pm clear com.streamtube.tv
adb shell settings put global animator_duration_scale 1.0
adb shell settings put global transition_animation_scale 1.0
adb shell settings put global window_animation_scale 1.0
adb logcat -c || true

echo "── Starting 1080p screenrecord ──"
adb shell "screenrecord --size 1920x1080 --bit-rate 8000000 --time-limit 45 /sdcard/tv_showcase.mp4" >/tmp/sr.log 2>&1 &
REC_PID=$!
sleep 1.2

if ! adb shell pidof screenrecord >/dev/null 2>&1; then
  echo "1920x1080 screenrecord exited early (log: $(cat /tmp/sr.log)); retrying native screenrecord..."
  adb shell "screenrecord --bit-rate 8000000 --time-limit 45 /sdcard/tv_showcase.mp4" >/tmp/sr.log 2>&1 &
  REC_PID=$!
  sleep 1.2
fi

echo "── Scene 1 (0s -> 4.5s): Launch app, capture 60fps cinema intro & first-run Welcome ──"
adb shell monkey -p com.streamtube.tv -c android.intent.category.LEANBACK_LAUNCHER 1
sleep 4.8

echo "── Scene 2 (4.5s -> 9s): Open Split-Screen Google OAuth 2.0 TV Device Flow ──"
adb shell input keyevent 66 # KEYCODE_ENTER
sleep 4.5

echo "── Scene 3 (9s -> 14s): Dismiss to Guest & reveal HomeScreen header Sign In ──"
adb shell input keyevent 4 # KEYCODE_BACK (triggers Continue as Guest on welcome gate)
sleep 2.0
adb shell input keyevent 19 # KEYCODE_DPAD_UP (focus header Sign In pill)
sleep 2.5

echo "── Scene 4 (14s -> 26s): Navigation Rail Account item -> Subscriptions -> Library ──"
adb shell input keyevent 21 # KEYCODE_DPAD_LEFT (open CollapsibleNavigationRail)
sleep 1.2
for i in 1 2 3 4 5 6; do
  adb shell input keyevent 20 # KEYCODE_DPAD_DOWN -> Account / Sign In at bottom of rail
  sleep 0.25
done
sleep 1.8

for i in 1 2 3 4 5; do
  adb shell input keyevent 19 # KEYCODE_DPAD_UP -> Subscriptions
  sleep 0.25
done
adb shell input keyevent 66 # KEYCODE_ENTER (open Subscriptions)
sleep 3.0

adb shell input keyevent 21 # KEYCODE_DPAD_LEFT (open rail)
sleep 0.8
for i in 1 2 3; do
  adb shell input keyevent 20 # KEYCODE_DPAD_DOWN -> Library
  sleep 0.25
done
adb shell input keyevent 66 # KEYCODE_ENTER (open Library)
sleep 3.0

echo "── Stopping screenrecord cleanly ──"
adb shell "pkill -2 screenrecord || kill -2 \$(pidof screenrecord) || true"
wait "$REC_PID" || true
sleep 3

adb pull /sdcard/tv_showcase.mp4 M-Assahtout-TV-Showcase.mp4 || true
if [ ! -s M-Assahtout-TV-Showcase.mp4 ]; then
  echo "screenrecord failed or produced empty file:"
  cat /tmp/sr.log || true
  adb logcat -d -t 80 || true
  exit 1
fi

ls -lh M-Assahtout-TV-Showcase.mp4
if command -v ffprobe >/dev/null 2>&1; then
  ffprobe -v error -show_entries stream=width,height,codec_name,duration -of default=noprint_wrappers=1 M-Assahtout-TV-Showcase.mp4 || true
fi
