#!/usr/bin/env bash
# Downloads the Firebase config files for local builds. They aren't committed (public repo);
# CI writes them from secrets instead (see .github/workflows/release.yml and ANALYTICS.md).
#
#   firebase login            # once
#   scripts/firebase-config.sh
set -euo pipefail
cd "$(dirname "$0")/.."

PROJECT=clipward-app
IOS_APP=1:649885924816:ios:d8e38f97b5a8cc7fa48dd5
ANDROID_APP=1:649885924816:android:ef6dd1977ee3dfe7a48dd5

firebase apps:sdkconfig IOS "$IOS_APP" --project "$PROJECT" -o ios-clipit/ClipIt/GoogleService-Info.plist
firebase apps:sdkconfig ANDROID "$ANDROID_APP" --project "$PROJECT" -o android-clipit/app/google-services.json

cat <<MSG

Wrote ios-clipit/ClipIt/GoogleService-Info.plist and android-clipit/app/google-services.json.
Re-run xcodegen in ios-clipit/ so the plist is added to the Xcode project.

Desktop builds only report analytics when built with both of these set:
  export CLIPWARD_GA_MEASUREMENT_ID=G-XXXXXXX   # GA → Admin → Data streams → Clipward macOS
  export CLIPWARD_GA_API_SECRET=...             # same stream → Measurement Protocol API secrets
MSG
