# Clip It

Clipboard sync across **macOS, Windows, Linux, Android and iOS**, over your local
Wi-Fi only. There's no account, no cloud and no server. Devices find each other with
mDNS/Bonjour, pair once with a 6-digit code, and exchange end-to-end encrypted clips
over WebSockets.

| Folder | Platform | Stack | How to run |
|---|---|---|---|
| [`desktop-clipit/`](desktop-clipit/README.md) | macOS · Windows · Linux | Tauri v2 + Rust | `cd desktop-clipit/src-tauri && cargo tauri dev` |
| [`android-clipit/`](android-clipit/README.md) | Android 8+ | Kotlin, Compose | Open in Android Studio → Run |
| [`ios-clipit/`](ios-clipit/README.md) | iOS 16+ | Swift, SwiftUI, Network.framework | `cd ios-clipit && xcodegen && open ClipIt.xcodeproj` |
| [`tools/`](tools/) | — | Python | `fake_peer.py` (debug peer), `test_vectors.py` (crypto reference) |

The wire protocol all three share is in [`PROTOCOL.md`](PROTOCOL.md).

Each device's private key is kept in the platform's secure store: the macOS Keychain,
Windows Credential Manager or Linux Secret Service on desktop (falling back to the app's
data file when no Secret Service is running), an Android Keystore-wrapped key on Android,
and the iOS Keychain. Keys stored in plaintext by earlier versions are moved on first launch.

## How each platform syncs

| | Receive (other → this) | Send (this → other) |
|---|---|---|
| **Desktop** | automatic | automatic (clipboard watcher), or the "Send now" button |
| **Android** | automatic, even in the background (foreground service) | one tap: Quick Settings tile, notification action, Share → Clip It, or the in-app button |
| **iOS** | automatic while the app is open, and for about 30 s after you leave it | automatic when the app opens, or Back Tap / Shortcuts |

The extra tap on Android and iOS comes from OS privacy rules (no background clipboard
reads), not from the app.

## Quick start

1. Start the desktop app: `cd desktop-clipit/src-tauri && cargo tauri dev`
2. Install the Android or iOS app on a phone on the **same Wi-Fi**.
3. Both screens show the same 6-digit code. Tap **Accept** on both.
4. Copy on the desktop and paste on the phone.

## Verifying the crypto

All three apps check their crypto against the same fixed vectors, produced by an
independent Python implementation:

```bash
pip install cryptography
python tools/test_vectors.py                          # prints the reference values
(cd desktop-clipit/src-tauri && cargo test)           # Rust
(cd android-clipit && ./gradlew testDebugUnitTest)    # Kotlin
# iOS: ⌘U in Xcode
```

## Releases (GitHub Actions)

Push a tag named `r<major>.<minor>.<patch>` and `.github/workflows/release.yml` builds
everything and attaches it to a GitHub Release for that tag:

```bash
git tag r1.0.0
git push origin r1.0.0
```

| Artifact | File |
|---|---|
| macOS (Apple Silicon + Intel) | `Clip-It_1.0.0_macOS_universal.dmg` (signed + notarized), `Clip-It_1.0.0_<build>_MacAppStore.pkg` |
| Windows | `Clip.It_1.0.0_x64-setup.exe`, `Clip.It_1.0.0_x64_en-US.msi` |
| Linux | `.deb`, `.AppImage` |
| Android | `clip-it-r1.0.0-android.apk` (debug-signed, installs directly) |

The version is taken from the tag (`r1.0.0` → `1.0.0`). iOS isn't built in CI yet; ship it from Xcode (Product → Archive → Distribute).

macOS signing, notarization and App Store packaging use the secrets described in
[`desktop-clipit/MACOS_RELEASE.md`](desktop-clipit/MACOS_RELEASE.md). Without them the
DMG is unsigned. Windows/Linux builds are unsigned (Windows: *More info → Run anyway*).

## Roadmap ideas

- Images and files
- Grow the beta Android keyboard (autocorrect, layouts)
- iOS Share Extension and Shortcuts action
- Optional encrypted relay for "sync anywhere" (different networks)
