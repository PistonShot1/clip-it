# shellcheck shell=bash
# Shared helpers for the macOS build scripts. Sourced, not executed.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TAURI_DIR="$(cd "$SCRIPT_DIR/../../src-tauri" && pwd)"
OUT_DIR="${OUT_DIR:-$TAURI_DIR/../dist}"
# Local: "cargo tauri" (cargo install tauri-cli). CI sets TAURI_CMD=tauri (npm CLI).
TAURI_CMD="${TAURI_CMD:-cargo tauri}"
TARGET="universal-apple-darwin"
BUNDLE_DIR="$TAURI_DIR/target/$TARGET/release/bundle"

log() { printf '\n\033[1;35m▸ %s\033[0m\n' "$*"; }
die() { printf '\n\033[1;31m✗ %s\033[0m\n' "$*" >&2; exit 1; }

config_value() { # config_value <key> — top-level string from tauri.conf.json
  /usr/bin/python3 -c "import json,sys;print(json.load(open(sys.argv[1]))[sys.argv[2]])" "$TAURI_DIR/tauri.conf.json" "$1"
}

# find_identity <policy> <regex> — first matching signing identity name in the keychain search list
find_identity() {
  security find-identity -v -p "$1" 2>/dev/null | grep -E "$2" | head -1 | sed -E 's/^[^"]*"(.*)"[^"]*$/\1/' || true
}

ensure_targets() {
  if command -v rustup >/dev/null; then
    rustup target add aarch64-apple-darwin x86_64-apple-darwin >/dev/null
  fi
}

# notarize <file> — submits with the App Store Connect API key, waits, fails unless Accepted
notarize() {
  local file="$1" result status id
  log "Notarizing $(basename "$file") (usually 1–5 minutes)…"
  result="$(xcrun notarytool submit "$file" \
    --key "$APPLE_API_KEY_PATH" --key-id "$APPLE_API_KEY" --issuer "$APPLE_API_ISSUER" \
    --wait --output-format json)"
  status="$(/usr/bin/python3 -c 'import json,sys;print(json.loads(sys.stdin.read()).get("status",""))' <<<"$result")"
  id="$(/usr/bin/python3 -c 'import json,sys;print(json.loads(sys.stdin.read()).get("id",""))' <<<"$result")"
  if [[ "$status" != "Accepted" ]]; then
    echo "$result"
    [[ -n "$id" ]] && xcrun notarytool log "$id" --key "$APPLE_API_KEY_PATH" --key-id "$APPLE_API_KEY" --issuer "$APPLE_API_ISSUER" || true
    die "Notarization status: ${status:-unknown}"
  fi
  log "Stapling ticket…"
  xcrun stapler staple "$file"
}

have_api_key() {
  [[ -n "${APPLE_API_KEY:-}" && -n "${APPLE_API_ISSUER:-}" && -n "${APPLE_API_KEY_PATH:-}" && -f "${APPLE_API_KEY_PATH:-/nonexistent}" ]]
}
