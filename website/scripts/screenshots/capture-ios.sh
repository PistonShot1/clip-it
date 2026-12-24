#!/usr/bin/env bash
# iPhone and iPad screenshots for the website, from the iOS Simulator (run on a Mac with Xcode).
#
#   bash scripts/screenshots/capture-ios.sh                    # default: "iPhone 17"
#   DEVICE="iPad Pro 13-inch (M5)" SET=ipad bash scripts/screenshots/capture-ios.sh
#   APP=/path/to/ClipIt.app bash scripts/screenshots/capture-ios.sh   # use a finished simulator build
#
# What it does: builds ios-clipit for the simulator, boots the device, fills the
# status bar (full bars, the real time so it agrees with the clips), resets the
# app and has demo_peer.py join as "Pixel 9" and "MacBook Pro" over the real
# protocol, then saves, each in light and dark,
#   public/screenshots/<SET>/01-clips.png, 02-devices.png, 03-pair.png
#
# The script stops twice for you to tap Pair in the Simulator.
# Quit the desktop app on this Mac first: the simulator shares the Mac's
# network, so both would want port 47823. Clipward devices on your own Wi-Fi
# show up under Other Devices, so close the app on them too.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
SITE="$(cd "$HERE/../.." && pwd)"
REPO="$(cd "$SITE/.." && pwd)"
DEVICE="${DEVICE:-iPhone 17}"
BUNDLE_ID="${BUNDLE_ID:-co.quantyr.clipit}"
SCHEME="${SCHEME:-ClipIt}"
SET="${SET:-ios}" # ios or ipad
OUT="$SITE/public/screenshots/$SET"
TMP="$HERE/.tmp/$SET"
PY="${PYTHON:-python3}"
DESK_CLIP="${DESK_CLIP:-Meet at Level 3, room Orchid. Bring the HDMI adapter.}"
mkdir -p "$OUT" "$TMP"
SHOT="$(mktemp -d)/shot.png"

need() { command -v "$1" >/dev/null || { echo "Missing $1. $2" >&2; exit 1; }; }
need xcrun "Install Xcode."
"$PY" -c "import websockets, cryptography" 2>/dev/null || { echo "Run: pip3 install websockets cryptography" >&2; exit 1; }

if [[ -z "${APP:-}" ]]; then
  need xcodegen "brew install xcodegen"
  echo "› Building $SCHEME for the simulator"
  (cd "$REPO/ios-clipit" && xcodegen >/dev/null)
  xcodebuild -project "$REPO/ios-clipit/$SCHEME.xcodeproj" -scheme "$SCHEME" \
    -destination "platform=iOS Simulator,name=$DEVICE" -configuration Debug \
    -derivedDataPath "$TMP/build" SYMROOT="$TMP/products" CODE_SIGNING_ALLOWED=NO build -quiet
  APP="$TMP/products/Debug-iphonesimulator/$SCHEME.app"
fi
[[ -d "$APP" ]] || { echo "No app at $APP." >&2; exit 1; }

echo "› Booting $DEVICE"
xcrun simctl boot "$DEVICE" 2>/dev/null || true
xcrun simctl bootstatus "$DEVICE" -b >/dev/null
open -a Simulator || true
xcrun simctl uninstall "$DEVICE" "$BUNDLE_ID" 2>/dev/null || true
xcrun simctl install "$DEVICE" "$APP"
xcrun simctl status_bar "$DEVICE" override --time "$(date +%-I:%M)" --dataNetwork wifi --wifiMode active --wifiBars 3 \
  --cellularMode active --cellularBars 4 --batteryState charged --batteryLevel 100

shoot() { # $1 = name; saves the current screen in light and dark
  xcrun simctl status_bar "$DEVICE" override --time "$(date +%-I:%M)"
  local mode
  for mode in light dark; do
    xcrun simctl ui "$DEVICE" appearance "$mode"
    sleep 2
    # Via a temp folder: the simulator service may not write to an external drive.
    xcrun simctl io "$DEVICE" screenshot --type=png "$SHOT" >/dev/null 2>&1
    mv "$SHOT" "$OUT/$1$([[ $mode == dark ]] && echo -dark || true).png"
  done
  xcrun simctl ui "$DEVICE" appearance light
  sleep 1
  echo "  wrote $1"
}

launch() {
  xcrun simctl terminate "$DEVICE" "$BUNDLE_ID" 2>/dev/null || true
  # Send When Clipward Opens is off here, so the app never asks to read this Mac's clipboard.
  xcrun simctl launch "$DEVICE" "$BUNDLE_ID" -autoSendOnOpen "<false/>" >/dev/null
  sleep 4
}

peer() { # $1 = name, $2 = platform, $3 = seconds to stay, the rest = clips
  local name="$1" platform="$2" hold="$3"; shift 3
  local clips=(); for c in "$@"; do clips+=(--clip "$c"); done
  "$PY" -u "$HERE/demo_peer.py" 127.0.0.1 --identity "$TMP/$platform.json" --name "$name" \
    --platform "$platform" --hold "$hold" --follow "$TMP/$platform.clips" ${clips[@]+"${clips[@]}"} > "$TMP/$platform.log" 2>&1 &
}

paired() { # $1 = platform; waits up to 2 minutes for your tap
  echo "› Tap Pair in the Simulator"
  for _ in $(seq 120); do grep -q "demo_peer: paired" "$TMP/$1.log" && return; sleep 1; done
  echo "Nobody tapped Pair in time." >&2; exit 1
}

echo "› Capturing"
rm -f "$TMP"/*.json "$TMP"/*.clips "$TMP"/*.log 2>/dev/null || true
trap 'kill $(jobs -p) 2>/dev/null || true' EXIT
xcrun simctl ui "$DEVICE" appearance light
launch
peer "Pixel 9" android 600
paired android
sleep 2
peer "MacBook Pro" macos 600
sleep 3
shoot 03-pair
paired macos
sleep 3
shoot 02-devices

# A fresh start opens on Clips; the devices are trusted now, so no more taps.
kill $(jobs -p) 2>/dev/null || true
wait 2>/dev/null || true
launch
peer "Pixel 9" android 60 "Order #48213 ships Thursday" "INV-2026-0412"
sleep 4
peer "MacBook Pro" macos 60 "git checkout -b landing-page" "https://clipward.app/support"
sleep 6
[[ -z "${BEFORE:-}" ]] || shoot "$BEFORE"
echo "$DESK_CLIP" >> "$TMP/macos.clips"
sleep 3
shoot 01-clips

xcrun simctl status_bar "$DEVICE" clear
echo "Done. Rebuild the site to pick them up."
