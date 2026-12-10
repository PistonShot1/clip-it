#!/usr/bin/env bash
# iPhone screenshots for the website, from the iOS Simulator (run on a Mac with Xcode).
#
#   bash scripts/screenshots/capture-ios.sh                    # default: "iPhone 17"
#   DEVICE="iPhone 17 Pro Max" bash scripts/screenshots/capture-ios.sh
#   SKIP_BUILD=1 bash scripts/screenshots/capture-ios.sh       # reuse the last build
#
# What it does: builds ios-clipit for the simulator, boots the device, pins the
# status bar to 9:41 with full bars, launches the app, has demo_peer.py connect
# as "MacBook Pro" and send three clips, then saves
#   public/screenshots/ios/01-main.png and 01-main-dark.png
#
# First run only: the app shows a pairing code; click Accept in the Simulator.
# Later runs are trusted automatically while the simulator keeps the app's data.
# Quit the desktop app on this Mac first: the simulator shares the Mac's
# network, so both would want port 47823.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
SITE="$(cd "$HERE/../.." && pwd)"
REPO="$(cd "$SITE/.." && pwd)"
DEVICE="${DEVICE:-iPhone 17}"
BUNDLE_ID="${BUNDLE_ID:-co.quantyr.clipit}"
SCHEME="${SCHEME:-ClipIt}"
OUT="$SITE/public/screenshots/ios"
TMP="$HERE/.tmp/ios"
mkdir -p "$OUT" "$TMP"

need() { command -v "$1" >/dev/null || { echo "Missing $1. $2" >&2; exit 1; }; }
need xcrun "Install Xcode."
need python3 ""
python3 -c "import websockets, cryptography" 2>/dev/null || { echo "Run: pip3 install websockets cryptography" >&2; exit 1; }

if [[ -z "${SKIP_BUILD:-}" ]]; then
  need xcodegen "brew install xcodegen"
  echo "› Building $SCHEME for the simulator"
  (cd "$REPO/ios-clipit" && xcodegen >/dev/null)
  xcodebuild -project "$REPO/ios-clipit/$SCHEME.xcodeproj" -scheme "$SCHEME" \
    -destination "platform=iOS Simulator,name=$DEVICE" -configuration Debug \
    -derivedDataPath "$TMP/build" CODE_SIGNING_ALLOWED=NO build -quiet
fi
APP="$(find "$TMP/build/Build/Products" -maxdepth 2 -name '*.app' -path '*iphonesimulator*' | head -1)"
[[ -n "$APP" ]] || { echo "No built .app found; run without SKIP_BUILD." >&2; exit 1; }

echo "› Booting $DEVICE"
xcrun simctl boot "$DEVICE" 2>/dev/null || true
xcrun simctl bootstatus "$DEVICE" -b >/dev/null
open -a Simulator || true
xcrun simctl install "$DEVICE" "$APP"
xcrun simctl status_bar "$DEVICE" override --time "9:41" --dataNetwork wifi --wifiMode active --wifiBars 3 \
  --cellularMode active --cellularBars 4 --batteryState charged --batteryLevel 100

shoot() { # $1 = light|dark, $2 = output file
  xcrun simctl ui "$DEVICE" appearance "$1"
  xcrun simctl terminate "$DEVICE" "$BUNDLE_ID" 2>/dev/null || true
  xcrun simctl launch "$DEVICE" "$BUNDLE_ID" >/dev/null
  sleep 3
  python3 "$HERE/demo_peer.py" 127.0.0.1 --name "MacBook Pro" --platform macos --hold 6 &
  local peer=$!
  sleep "${WAIT:-6}"
  xcrun simctl io "$DEVICE" screenshot --type=png "$2" >/dev/null
  echo "  wrote ${2#$SITE/}"
  wait "$peer" || true
}

echo "› Capturing (click Accept in the Simulator if a code appears)"
shoot light "$OUT/01-main.png"
shoot dark "$OUT/01-main-dark.png"

xcrun simctl ui "$DEVICE" appearance light
xcrun simctl status_bar "$DEVICE" clear
echo "Done. Rebuild the site to pick them up."
