#!/usr/bin/env bash
# Notarize + staple an already-signed DMG (e.g. one downloaded from a GitHub release
# that was built with the Developer ID cert but without the API key).
#
#   APPLE_API_KEY=ABC123 APPLE_API_ISSUER=xxxxxxxx-... \
#   APPLE_API_KEY_PATH=~/keys/AuthKey_ABC123.p8 ./scripts/macos/notarize.sh Clip-It_1.0.0_macOS_universal.dmg
#
# Or with a saved keychain profile instead of the API key:
#   xcrun notarytool store-credentials clipit   # once
#   NOTARY_PROFILE=clipit ./scripts/macos/notarize.sh file.dmg
source "$(dirname "$0")/common.sh"

FILE="${1:?usage: notarize.sh <file.dmg|file.zip|file.pkg>}"
[[ -f "$FILE" ]] || die "No such file: $FILE"

log "Signature check:"
codesign --verify --verbose=2 "$FILE" || die "The DMG isn't signed — build it with build-developer-id.sh (Developer ID cert) first."

if [[ -n "${NOTARY_PROFILE:-}" ]]; then
  xcrun notarytool submit "$FILE" --keychain-profile "$NOTARY_PROFILE" --wait
  xcrun stapler staple "$FILE"
elif have_api_key; then
  notarize "$FILE"
else
  die "Set APPLE_API_KEY, APPLE_API_ISSUER and APPLE_API_KEY_PATH (or NOTARY_PROFILE)."
fi

spctl --assess --type open --context context:primary-signature -v "$FILE"
log "Notarized ✓ $FILE"
