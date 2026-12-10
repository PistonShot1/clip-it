#!/usr/bin/env bash
# Mac App Store build: sandboxed universal .app signed with "Apple Distribution",
# wrapped in a .pkg signed with "Mac Installer Distribution" — ready for
# Transporter, `xcrun altool`, or UPLOAD=1 to send it straight to App Store Connect.
#
#   APPLE_TEAM_ID=ABCDE12345 ./scripts/macos/build-appstore.sh [version]
#
# Env:
#   APPLE_TEAM_ID          required — your Team ID (App ID prefix)
#   APPSTORE_PROFILE       Mac App Store provisioning profile (default: src-tauri/appstore.provisionprofile)
#   BUILD_NUMBER           CFBundleVersion, must increase per upload (default: yyyymmddHHMM)
#   APP_IDENTITY           optional; auto: "Apple Distribution: …" or "3rd Party Mac Developer Application: …"
#   INSTALLER_IDENTITY     optional; auto: "3rd Party Mac Developer Installer: …" or "Mac Installer Distribution: …"
#   UPLOAD=1               upload with altool (needs APPLE_API_KEY, APPLE_API_ISSUER, APPLE_API_KEY_PATH)
source "$(dirname "$0")/common.sh"

VERSION="${1:-$(config_value version)}"
BUILD_NUMBER="${BUILD_NUMBER:-$(date +%Y%m%d%H%M)}"
APP_NAME="$(config_value productName)"
IDENTIFIER="$(config_value identifier)"
: "${APPLE_TEAM_ID:?Set APPLE_TEAM_ID (developer.apple.com → Membership → Team ID)}"
PROFILE="$(cd "$(dirname "${APPSTORE_PROFILE:-$TAURI_DIR/appstore.provisionprofile}")" && pwd)/$(basename "${APPSTORE_PROFILE:-appstore.provisionprofile}")"
[[ -f "$PROFILE" ]] || die "Provisioning profile not found: $PROFILE (download a 'Mac App Store Connect' profile for $IDENTIFIER)"

: "${APP_IDENTITY:=$(find_identity codesigning '"(Apple Distribution|3rd Party Mac Developer Application)')}"
: "${INSTALLER_IDENTITY:=$(find_identity basic '"(3rd Party Mac Developer Installer|Mac Installer Distribution)')}"
[[ -n "$APP_IDENTITY" ]] || die "No 'Apple Distribution' signing identity in your keychain."
[[ -n "$INSTALLER_IDENTITY" ]] || die "No 'Mac Installer Distribution' identity in your keychain."
log "App identity:       $APP_IDENTITY"
log "Installer identity: $INSTALLER_IDENTITY"

# Keep the API key for the optional upload, but don't let Tauri try to notarize this build.
UPLOAD_KEY="${APPLE_API_KEY:-}"; UPLOAD_ISSUER="${APPLE_API_ISSUER:-}"; UPLOAD_KEY_PATH="${APPLE_API_KEY_PATH:-}"
unset APPLE_API_KEY APPLE_API_ISSUER APPLE_API_KEY_PATH APPLE_CERTIFICATE 2>/dev/null || true
export APPLE_SIGNING_IDENTITY="$APP_IDENTITY"

WORK="$TAURI_DIR/target/appstore"; mkdir -p "$WORK" "$OUT_DIR"
sed -e "s/__TEAM_ID__/$APPLE_TEAM_ID/g" -e "s/__IDENTIFIER__/$IDENTIFIER/g" \
  "$TAURI_DIR/Entitlements.appstore.plist.template" > "$WORK/Entitlements.plist"
cat > "$WORK/tauri.appstore.conf.json" <<JSON
{
  "version": "$VERSION",
  "bundle": {
    "macOS": {
      "entitlements": "$WORK/Entitlements.plist",
      "bundleVersion": "$BUILD_NUMBER",
      "files": { "embedded.provisionprofile": "$PROFILE" }
    }
  }
}
JSON

ensure_targets
log "Building $APP_NAME $VERSION ($BUILD_NUMBER) for the Mac App Store…"
cd "$TAURI_DIR" || exit 1
$TAURI_CMD build --target "$TARGET" --bundles app --config "$WORK/tauri.appstore.conf.json"

APP="$BUNDLE_DIR/macos/$APP_NAME.app"
[[ -d "$APP" ]] || die "App bundle not found: $APP"
log "Entitlements in the signed app:"
codesign -d --entitlements - "$APP" 2>/dev/null | grep -E "app-sandbox|application-identifier" || die "Entitlements missing from the signed app"

PKG="$OUT_DIR/Clip-It_${VERSION}_${BUILD_NUMBER}_MacAppStore.pkg"
log "Creating signed installer package…"
xcrun productbuild --sign "$INSTALLER_IDENTITY" --component "$APP" /Applications "$PKG"
pkgutil --check-signature "$PKG" | head -3

if [[ "${UPLOAD:-0}" == "1" ]]; then
  [[ -n "$UPLOAD_KEY" && -n "$UPLOAD_ISSUER" && -f "$UPLOAD_KEY_PATH" ]] || die "UPLOAD=1 needs APPLE_API_KEY, APPLE_API_ISSUER, APPLE_API_KEY_PATH"
  # altool looks for AuthKey_<KEYID>.p8 in ~/.appstoreconnect/private_keys
  mkdir -p ~/.appstoreconnect/private_keys
  cp "$UPLOAD_KEY_PATH" ~/.appstoreconnect/private_keys/"AuthKey_${UPLOAD_KEY}.p8" 2>/dev/null || true
  log "Uploading to App Store Connect…"
  xcrun altool --upload-app --type macos --file "$PKG" --apiKey "$UPLOAD_KEY" --apiIssuer "$UPLOAD_ISSUER"
  log "Uploaded. It shows up in App Store Connect → TestFlight after processing (~10–30 min)."
fi
log "Done → $PKG"
echo "Upload it with Transporter (Mac App Store app) or:  xcrun altool --upload-app --type macos --file \"$PKG\" --apiKey <KEY_ID> --apiIssuer <ISSUER_ID>"
