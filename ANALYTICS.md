# Analytics and crash reporting

Clipward sends a few anonymous usage events to Google Analytics for Firebase, so we can
see which features get used, and crash reports to Firebase Crashlytics (iOS, Android). Firebase project: **`clipward-app`**
([console](https://console.firebase.google.com/project/clipward-app/overview)).

| App | Firebase app | How it reports |
|---|---|---|
| Android `co.quantyr.clipit` | `1:649885924816:android:ef6dd1977ee3dfe7a48dd5` | Firebase Analytics SDK (`core/Analytics.kt`) |
| iOS `co.quantyr.clipit` | `1:649885924816:ios:d8e38f97b5a8cc7fa48dd5` | Firebase Analytics SDK, `FirebaseAnalyticsCore` (`ClipIt/Analytics.swift`) |
| macOS / Windows / Linux | `1:649885924816:web:901457c78f0a0886a48dd5` ("Clipward macOS" web stream) | GA4 Measurement Protocol from Rust (`src-tauri/src/analytics.rs`) |

## Why the Measurement Protocol on desktop

Firebase has no SDK for Rust/Tauri. The Firebase JS SDK's Analytics needs cookies on an
`http(s)` origin, and the Tauri webview runs on `tauri://localhost`, so it can't
persist its client id there. A plain HTTPS POST from Rust to
`https://www.google-analytics.com/mp/collect` works the same on every desktop OS, uses
the OS TLS stack (no new crypto library), and lands in the same GA4 property as the
mobile apps. The trade-off: no automatic events (we send `first_open` and `app_open`
ourselves) and no device model.

## Crash reporting

| Platform | How |
|---|---|
| Android | Firebase Crashlytics SDK + Gradle plugin (applied only when `google-services.json` exists) |
| iOS | Firebase Crashlytics SDK. Release builds use `dwarf-with-dsym` and a post-build script uploads dSYMs (skipped if the plist is missing; set `CRASHLYTICS_RUN` if your DerivedData layout is custom) |
| Desktop | No Crashlytics SDK exists for Rust/Tauri. A panic hook sends an `app_panic` GA event (file:line and whether it was the main thread; never the panic message). Native crashes (webview, segfaults) aren't caught. For full desktop crash reports with stack traces, Sentry (`tauri-plugin-sentry`, minidumps) is the realistic option. |

Verify end to end:
- Android: `adb shell am crash co.quantyr.clipit`, then reopen the app.
- iOS (Debug build, launched without the debugger): pass the `-ClipItTestCrash` launch
  argument, then reopen the app normally.
- Reports appear in [Crashlytics](https://console.firebase.google.com/project/clipward-app/crashlytics) within a few minutes.

The same in-app toggle ("Share usage stats and crash reports") controls crash reporting;
turning it off also deletes unsent reports. Crashlytics never gets custom keys or logs
from us, so no clipboard data can end up in a report.

## Events

Same names and parameters on every platform. Never clipboard text, device names, peer
ids, keys or IP addresses.

| Event | Params | When |
|---|---|---|
| `first_open`, `app_open` | | Automatic on mobile; sent by the desktop app on launch |
| `clip_sent` | `source`, `peer_count` | A clip went to at least one device. `source`: `app` (button), `auto` (desktop Auto-send, iOS send on open), `intent` (iOS Send Clipboard action), `shortcut` (iOS Send Text), `tile`, `share`, `notification` (Android) |
| `clip_received` | | A clip arrived and was put on the clipboard |
| `pair_success` | `peer_platform` | User accepted a pairing code |
| `pair_rejected` | | User rejected a pairing code |
| `device_forgotten` | | User chose Forget on a paired device |
| `auto_send_toggled` | `enabled` (`on`/`off`) | Desktop only |
| `app_panic` | `location` (`engine.rs:123`), `main_thread` | Desktop only, see Crash reporting |

Desktop events also carry `os` and `app_version`. In GA, register `source`,
`peer_platform`, `peer_count` and `os` as custom dimensions/metrics (Admin → Custom
definitions) to report on them.

## Privacy settings in code

- Opt-out toggle "Share usage stats and crash reports" on all three apps, on by default.
  Turning it off stops collection and resets the analytics id.
- Android: `AD_ID` and AdServices permissions removed, `adid`/`ssaid` collection and
  ad personalisation off (`AndroidManifest.xml`).
- iOS: `FirebaseAnalyticsCore` (no `GoogleAppMeasurementIdentitySupport`, so no IDFA),
  no AdSupport, `GOOGLE_ANALYTICS_DEFAULT_ALLOW_AD_PERSONALIZATION_SIGNALS = false`.
- Desktop: random `client_id` unrelated to the sync identity, `non_personalized_ads`.

## If Firebase can't start

Analytics must never crash the app. On every platform a missing or broken config, or an
SDK error, leaves analytics off and the app running:
- Android: `Analytics.init` catches any `Throwable` from Firebase, and every call is a
  no-op (also wrapped in try/catch) when Firebase didn't start.
- iOS: `FirebaseApp.configure()` raises an uncatchable Objective-C exception on bad
  config, so the plist is loaded with `FirebaseOptions(contentsOfFile:)` and checked
  (`Analytics.isValid`) before `configure(options:)`. Covered by `AnalyticsConfigTests`.
- Desktop: setup runs under `catch_unwind`, config values are validated, lock poisoning
  and I/O errors are tolerated, network failures are ignored. Covered by unit tests.

## Config files and secrets

The repo is public, so the config files are **not committed** (they're in `.gitignore`).
Without them every app builds and runs with analytics silently off.

Local builds: `firebase login`, then `scripts/firebase-config.sh`.

CI (`.github/workflows/release.yml`) needs:

| Name | Kind | Value |
|---|---|---|
| `GOOGLE_SERVICES_JSON` | secret | `base64 -i android-clipit/app/google-services.json` |
| `GOOGLE_SERVICE_INFO_PLIST` | secret | `base64 -i ios-clipit/ClipIt/GoogleService-Info.plist` |
| `GA_MP_API_SECRET` | secret | GA → Admin → Data streams → Clipward macOS → Measurement Protocol API secrets |
| `GA_MEASUREMENT_ID` | variable | `G-…` id of the same stream |

## Store labels to update before shipping

The privacy policy (`website/app/privacy/page.tsx`) has been updated. Store forms
still say "no data collected" and must change in the same release:

**App Store (iOS and Mac) → App Privacy.** Data collected, all *not linked to the user*,
*not used for tracking*, purpose *Analytics*:
- Usage Data → Product Interaction
- Diagnostics → Crash Data (Crashlytics), and Other Diagnostic Data
- Identifiers → Device ID (Firebase app instance id; on iOS Analytics also reads IDFV)
- Location → Coarse Location (GA derives it from the IP address)

**Google Play → Data safety.** Collected, not shared, processed ephemerally: no,
optional (user can turn it off): yes, purpose *Analytics*:
- App activity → App interactions
- App info and performance → Crash logs, Diagnostics
- Device or other IDs
- Location → Approximate location

Check these against Firebase's own guidance at release time:
[Apple](https://firebase.google.com/docs/ios/app-store-data-collection),
[Play](https://firebase.google.com/docs/android/play-data-disclosure).

Also in the GA property: set data retention (Admin → Data retention, 2 months is the
default the privacy policy states) and turn off Google signals.
