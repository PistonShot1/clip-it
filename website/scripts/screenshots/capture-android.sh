#!/usr/bin/env bash
# Android screenshots for the website, from an emulator (or a USB device).
#
#   bash scripts/screenshots/capture-android.sh                 # uses the running emulator/device
#   AVD=Pixel_9 bash scripts/screenshots/capture-android.sh     # starts this AVD first
#   SKIP_BUILD=1 bash scripts/screenshots/capture-android.sh
#
# What it does: installs the debug build, turns on System UI demo mode (9:41,
# full battery, no notifications), launches the app, forwards a host port to
# the app's port 47823 so demo_peer.py can connect as "MacBook Pro" and send
# three clips, then saves
#   public/screenshots/android/01-main.png and 01-main-dark.png
#
# First run only: the app shows a pairing code; tap Accept on the device.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
SITE="$(cd "$HERE/../.." && pwd)"
REPO="$(cd "$SITE/.." && pwd)"
PKG="${PKG:-co.quantyr.clipit}"
ACTIVITY="${ACTIVITY:-.ui.MainActivity}"
HOST_PORT="${HOST_PORT:-47900}"
OUT="$SITE/public/screenshots/android"
mkdir -p "$OUT"

command -v adb >/dev/null || { echo "adb not found. Add \$ANDROID_HOME/platform-tools to PATH." >&2; exit 1; }
python3 -c "import websockets, cryptography" 2>/dev/null || { echo "Run: pip3 install websockets cryptography" >&2; exit 1; }

if [[ -n "${AVD:-}" ]] && ! adb get-state >/dev/null 2>&1; then
  echo "› Starting emulator $AVD"
  "${ANDROID_HOME:-$HOME/Library/Android/sdk}/emulator/emulator" -avd "$AVD" -no-snapshot-save -no-boot-anim >/dev/null 2>&1 &
fi
adb wait-for-device
until [[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == "1" ]]; do sleep 2; done

if [[ -z "${SKIP_BUILD:-}" ]]; then
  echo "› Installing the debug build"
  (cd "$REPO/android-clipit" && ./gradlew -q installDebug)
fi
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb shell pm grant "$PKG" android.permission.ACCESS_LOCAL_NETWORK 2>/dev/null || true

demo() {
  adb shell settings put global sysui_demo_allowed 1
  adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0941 >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
}

shoot() { # $1 = no|yes (night mode), $2 = output file
  adb shell cmd uimode night "$1" >/dev/null
  adb shell am force-stop "$PKG"
  adb shell am start -n "$PKG/$ACTIVITY" >/dev/null
  sleep 3
  adb forward "tcp:$HOST_PORT" tcp:47823 >/dev/null
  python3 "$HERE/demo_peer.py" 127.0.0.1 --port "$HOST_PORT" --name "MacBook Pro" --platform macos --hold 6 &
  local peer=$!
  sleep "${WAIT:-6}"
  demo
  adb exec-out screencap -p > "$2"
  echo "  wrote ${2#$SITE/}"
  wait "$peer" || true
}

echo "› Capturing (tap Accept on the device if a code appears)"
shoot no "$OUT/01-main.png"
shoot yes "$OUT/01-main-dark.png"

adb shell cmd uimode night no >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null
adb forward --remove "tcp:$HOST_PORT" || true
echo "Done. Rebuild the site to pick them up."
