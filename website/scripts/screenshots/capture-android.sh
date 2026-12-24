#!/usr/bin/env bash
# Android screenshots for the website, from an emulator (or a USB device).
#
#   bash scripts/screenshots/capture-android.sh                 # uses the running emulator/device
#   AVD=Pixel_9 bash scripts/screenshots/capture-android.sh     # starts this AVD first
#   SKIP_BUILD=1 bash scripts/screenshots/capture-android.sh
#
# What it does: installs the debug build (its data is reset first), turns on
# System UI demo mode (full battery, no notifications), launches the app and
# forwards a host port to the app's port 47823 so demo_peer.py can join as
# "MacBook Pro" and "iPhone 17" over the real protocol. The script checks the
# codes itself, then saves, each in light and dark,
#   public/screenshots/android/01-clips.png, 02-devices.png, 03-pair.png
#
# DESK_CLIP changes the newest clip. PYTHON picks the Python to use.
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
"${PYTHON:-python3}" -c "import websockets, cryptography" 2>/dev/null || { echo "Run: pip3 install websockets cryptography" >&2; exit 1; }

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
adb shell pm clear "$PKG" >/dev/null
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb shell pm grant "$PKG" android.permission.ACCESS_LOCAL_NETWORK 2>/dev/null || true

TMP="$HERE/.tmp/android"
rm -rf "$TMP" && mkdir -p "$TMP"
PY="${PYTHON:-python3}"
DESK_CLIP="${DESK_CLIP:-Meet at Level 3, room Orchid. Bring the HDMI adapter.}"

# The clock shows the real time, so it agrees with the times on the clips.
demo() {
  adb shell settings put global sysui_demo_allowed 1
  adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm "$(date +%I%M)" >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e fully true >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
}

shoot() { # $1 = name; saves the current screen in light and dark
  local mode
  for mode in no yes; do
    adb shell cmd uimode night "$mode" >/dev/null
    sleep 2
    demo
    sleep 1
    adb exec-out screencap -p > "$OUT/$1$([[ $mode == yes ]] && echo -dark || true).png"
  done
  adb shell cmd uimode night no >/dev/null
  sleep 1
  echo "  wrote $1"
}

tap() { # $1 = the text to tap; waits up to 15 s for it
  local xy
  for _ in $(seq 15); do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    xy="$(adb shell cat /sdcard/ui.xml | "$PY" -c '
import re, sys
m = re.findall(r"text=\"%s\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"" % re.escape(sys.argv[1]), sys.stdin.read())
if m: a = list(map(int, m[-1])); print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)' "$1")"
    if [[ -n "$xy" ]]; then adb shell input tap $xy; return; fi
    sleep 1
  done
  echo "Didn't find \"$1\" on screen." >&2; exit 1
}

peer() { # $1 = name, $2 = platform, $3 = seconds to stay, the rest = clips
  local name="$1" platform="$2" hold="$3"; shift 3
  local clips=(); for c in "$@"; do clips+=(--clip "$c"); done
  "$PY" "$HERE/demo_peer.py" 127.0.0.1 --port "$HOST_PORT" --identity "$TMP/$platform.json" \
    --name "$name" --platform "$platform" --hold "$hold" --follow "$TMP/$platform.clips" "${clips[@]}" &
}

adb shell cmd uimode night no >/dev/null
adb shell am start -n "$PKG/$ACTIVITY" >/dev/null
sleep 4
adb forward "tcp:$HOST_PORT" tcp:47823 >/dev/null

echo "› Capturing"
peer "iPhone 17" ios 75 "Order #48213 ships Thursday" "INV-2026-0412"
tap "Codes match"
sleep 4
peer "MacBook Pro" macos 50 "git checkout -b landing-page" "https://clipward.app/support"
sleep 3
shoot 03-pair
tap "Codes match"
sleep 12 # Android's own "copied" bubble shows for a few seconds after a clip arrives
shoot 02-devices
tap "Clips"
sleep 1
[[ -z "${BEFORE:-}" ]] || shoot "$BEFORE"
echo "$DESK_CLIP" >> "$TMP/macos.clips"
sleep 10
shoot 01-clips
wait || true

adb shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null
adb forward --remove "tcp:$HOST_PORT" || true
echo "Done. Rebuild the site to pick them up."
