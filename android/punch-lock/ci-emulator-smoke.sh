#!/usr/bin/env bash
# Invoked as one process by android-emulator-runner. That action runs each
# script line in a fresh shell, so the workflow must call this file, not an
# inline multi-line snippet.
set -euo pipefail

PKG=com.quill.punchlock.debug
ROOT="${GITHUB_WORKSPACE:?}/android/punch-lock"

adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP || true
adb shell wm dismiss-keyguard || true
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true

cd "$ROOT"
chmod +x gradlew

if ! ./gradlew --no-daemon connectedDebugAndroidTest --stacktrace; then
  echo "Retrying instrumented smoke after wake/unlock"
  adb shell input keyevent KEYCODE_WAKEUP || true
  adb shell wm dismiss-keyguard || true
  adb shell am force-stop "$PKG" || true
  ./gradlew --no-daemon connectedDebugAndroidTest --stacktrace
fi

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n "$PKG/com.quill.punchlock.ui.MainActivity"
sleep 3
adb shell dumpsys activity activities | grep -E "com.quill.punchlock" || true
adb shell pm path "$PKG"
echo EMULATOR_INSTALL_OK
