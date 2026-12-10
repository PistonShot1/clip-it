#!/usr/bin/env bash
# Direct-download build: universal .app + .dmg signed with "Developer ID Application",
# notarized and stapled when an App Store Connect API key is configured.
#
#   ./scripts/macos/build-developer-id.sh [version]
#
# Env:
#   APPLE_SIGNING_IDENTITY   optional; auto-detected from the keychain ("Developer ID Application: …")
#   APPLE_API_KEY            App Store Connect Key ID        ┐ all three → notarize + staple
#   APPLE_API_ISSUER         App Store Connect Issuer ID     │ otherwise → signed only; run
#   APPLE_API_KEY_PATH       path to AuthKey_<KEYID>.p8      ┘ notarize.sh on the DMG later
#   ALLOW_UNSIGNED=1         build unsigned if no identity is found (CI without secrets)
source "$(dirname "$0")/common.sh"

VERSION="${1:-$(config_value version)}"
APP_NAME="$(config_value productName)"
mkdir -p "$OUT_DIR"

: "${APPLE_SIGNING_IDENTITY:=$(find_identity codesigning '"Developer ID Application')}"
SIGNED=true
if [[ -z "$APPLE_SIGNING_IDENTITY" ]]; then
  [[ "${ALLOW_UNSIGNED:-0}" == "1" ]] || die "No 'Developer ID Application' identity in your keychain. Install it from Xcode → Settings → Accounts → Manage Certificates, or set APPLE_SIGNING_IDENTITY."
  log "No signing identity — building UNSIGNED"
  SIGNED=false
  unset APPLE_SIGNING_IDENTITY
else
  export APPLE_SIGNING_IDENTITY
  log "Signing as: $APPLE_SIGNING_IDENTITY"
fi

NOTARIZE=false
if $SIGNED && have_api_key; then
  NOTARIZE=true # Tauri notarizes + staples the .app itself when these are exported
  export APPLE_API_KEY APPLE_API_ISSUER APPLE_API_KEY_PATH
else
  unset APPLE_API_KEY APPLE_API_ISSUER APPLE_API_KEY_PATH 2>/dev/null || true
  $SIGNED && log "No API key — app will be signed but NOT notarized (use notarize.sh later)"
fi

ensure_targets
log "Building $APP_NAME $VERSION ($TARGET)…"
cd "$TAURI_DIR" || exit 1
$TAURI_CMD build --target "$TARGET" --bundles app,dmg --config "{\"version\":\"$VERSION\"}"

DMG="$(ls -t "$BUNDLE_DIR"/dmg/*.dmg | head -1)"
[[ -f "$DMG" ]] || die "DMG not found in $BUNDLE_DIR/dmg"

if $SIGNED; then
  log "Signing DMG…"
  codesign --force --timestamp --sign "$APPLE_SIGNING_IDENTITY" "$DMG"
  $NOTARIZE && notarize "$DMG"
fi

FINAL="$OUT_DIR/Clip-It_${VERSION}_macOS_universal.dmg"
cp "$DMG" "$FINAL"

if $NOTARIZE; then
  log "Gatekeeper check:"
  spctl --assess --type open --context context:primary-signature -v "$FINAL"
  xcrun stapler validate "$FINAL"
fi
log "Done → $FINAL  (signed=$SIGNED, notarized=$NOTARIZE)"
