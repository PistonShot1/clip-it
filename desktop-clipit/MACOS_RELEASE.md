# Shipping Clip It for macOS

> **Since 2026-12-12 macOS ships through the Mac App Store only.** The release workflow no longer
> builds the Developer ID / notarized DMG; the DMG sections below are kept for a manual build
> with `scripts/macos/build-developer-id.sh`.

Bundle ID: **`co.quantyr.clipit`**. There are two distribution paths, and they can run
side by side:

| | Direct download (DMG) | Mac App Store (PKG) |
|---|---|---|
| Certificate | **Developer ID Application** | **Apple Distribution** + **Mac Installer Distribution** |
| Sandbox | no | yes (`Entitlements.appstore.plist.template`) |
| Apple review | notarization only (automatic, minutes) | full App Review |
| Script | `scripts/macos/build-developer-id.sh` | `scripts/macos/build-appstore.sh` |
| Output | `dist/Clip-It_<v>_macOS_universal.dmg` | `dist/Clip-It_<v>_<build>_MacAppStore.pkg` |
| Ship via | GitHub release / your website | Transporter, `xcrun altool`, or CI auto-upload |

Both builds are **universal** (Apple Silicon + Intel).

> **About Xcode:** Tauri builds the `.app` itself, so there's no Xcode project for
> macOS and Xcode's Organizer can't upload it. Use **Transporter** (free on the Mac
> App Store) or `xcrun altool`, both Apple's own tools, to upload the `.pkg`. The
> iOS app (`ios-clipit/`) *is* an Xcode project and ships through Organizer as usual.

---

## 1. One-time Apple setup

On **developer.apple.com → Certificates, IDs & Profiles**:

1. **Identifiers → +** → App IDs → App → Bundle ID (explicit) `co.quantyr.clipit`,
   platform macOS. No extra capabilities needed.
2. **Certificates → +** and create:
   - **Developer ID Application** (for the DMG)
   - **Apple Distribution** (signs the App Store app)
   - **Mac Installer Distribution** (signs the App Store `.pkg`)

   Easiest: Xcode → Settings → Accounts → your team → *Manage Certificates…* → **+**.
   That creates them and puts them in your login keychain.
3. **Profiles → +** → *Mac App Store Connect* → App ID `co.quantyr.clipit` → select your
   Apple Distribution certificate → download it, e.g. `ClipIt_AppStore.provisionprofile`.

On **appstoreconnect.apple.com**:

4. **Apps → + → New App** → platform macOS, bundle ID `co.quantyr.clipit`.
5. **Users and Access → Integrations → App Store Connect API → Team Keys → +**,
   with access **Developer** (or App Manager). Note the **Key ID** and **Issuer ID**, then
   download `AuthKey_<KEYID>.p8`. It can only be downloaded once.

Your **Team ID** is shown on developer.apple.com → Membership details.

## 2. Build locally

```bash
cd desktop-clipit

# Direct download: signed + notarized + stapled DMG
export APPLE_API_KEY=<KEY_ID>
export APPLE_API_ISSUER=<ISSUER_ID>
export APPLE_API_KEY_PATH=~/keys/AuthKey_<KEY_ID>.p8
./scripts/macos/build-developer-id.sh 1.0.0

# Mac App Store: signed .pkg for Transporter
APPLE_TEAM_ID=<TEAM_ID> APPSTORE_PROFILE=~/Downloads/ClipIt_AppStore.provisionprofile \
  ./scripts/macos/build-appstore.sh 1.0.0
# add UPLOAD=1 (with the three APPLE_API_* vars) to upload straight to App Store Connect
```

The scripts find the signing identities in your keychain automatically. Override them
with `APPLE_SIGNING_IDENTITY`, `APP_IDENTITY` or `INSTALLER_IDENTITY` if you have several.

### Notarizing a DMG yourself

If a DMG was built with the Developer ID cert but no API key (for example, a CI run
without the key secrets), it's signed but not notarized. To notarize it:

```bash
APPLE_API_KEY=<KEY_ID> APPLE_API_ISSUER=<ISSUER_ID> APPLE_API_KEY_PATH=~/keys/AuthKey_<KEY_ID>.p8 \
  ./scripts/macos/notarize.sh ~/Downloads/Clip-It_1.0.0_macOS_universal.dmg
```

Or save credentials once with `xcrun notarytool store-credentials clipit` and run
`NOTARY_PROFILE=clipit ./scripts/macos/notarize.sh <dmg>`.

### Uploading the PKG with Transporter

Open **Transporter**, sign in with your Apple ID, drag in
`Clip-It_<v>_<build>_MacAppStore.pkg`, and click **Deliver**. After processing
(around 10–30 minutes) the build shows up under the app's **TestFlight** tab, ready to
submit for review.

## 3. GitHub Actions secrets

**Repo → Settings → Secrets and variables → Actions → New repository secret.**
With the GitHub CLI, from the folder holding the files:

```bash
# Export each certificate from Keychain Access: right-click the identity →
# Export… → .p12 → choose a password.

# Direct download (DMG)
gh secret set APPLE_DEVELOPER_ID_P12          < <(base64 -i developer-id.p12)
gh secret set APPLE_DEVELOPER_ID_P12_PASSWORD --body '<p12 password>'

# Notarization + App Store upload (the API key)
gh secret set APPLE_API_KEY_ID  --body '<KEY_ID>'
gh secret set APPLE_API_ISSUER  --body '<ISSUER_ID>'
gh secret set APPLE_API_KEY_P8  < AuthKey_<KEY_ID>.p8

# Mac App Store (PKG)
gh secret set APPLE_TEAM_ID                     --body '<TEAM_ID>'
gh secret set APPLE_DISTRIBUTION_P12            < <(base64 -i apple-distribution.p12)
gh secret set APPLE_DISTRIBUTION_P12_PASSWORD   --body '<p12 password>'
gh secret set APPLE_INSTALLER_P12               < <(base64 -i mac-installer.p12)
gh secret set APPLE_INSTALLER_P12_PASSWORD      --body '<p12 password>'
gh secret set APPLE_APPSTORE_PROFILE            < <(base64 -i ClipIt_AppStore.provisionprofile)

# iOS (TestFlight) — reuses APPLE_TEAM_ID, APPLE_DISTRIBUTION_P12(+_PASSWORD) and the API key
gh secret set APPLE_IOS_APPSTORE_PROFILE        < <(base64 -i ClipIt_iOS_AppStore.mobileprovision)
# The iOS app embeds a Control Center extension with its own bundle id
# (co.quantyr.clipit.controls), so it needs its own App Store profile too.
gh secret set APPLE_IOS_CONTROLS_APPSTORE_PROFILE < <(base64 -i ClipIt_iOS_Controls_AppStore.mobileprovision)

# Optional: also upload every tagged build to App Store Connect / TestFlight
gh variable set APP_STORE_UPLOAD --body true
```

What each set of secrets enables in `.github/workflows/release.yml`:

| Secrets present | macOS result on `git push origin rX.Y.Z` |
|---|---|
| none | unsigned DMG (works, but Gatekeeper warns) |
| Developer ID only | signed DMG. Notarize it locally with `notarize.sh` |
| Developer ID + API key | **signed, notarized, stapled DMG** |
| + App Store set | also a signed `.pkg` attached to the release |
| + `APP_STORE_UPLOAD=true` | `.pkg` also uploaded to App Store Connect |
| + APPLE_IOS_APPSTORE_PROFILE and APPLE_IOS_CONTROLS_APPSTORE_PROFILE | iOS .ipa built; uploaded to TestFlight when APP_STORE_UPLOAD=true |

The build number (`CFBundleVersion`) is the GitHub run number, so it always increases.
App Store Connect needs that. Locally it defaults to a timestamp.

## 4. Before you submit for App Review

- **Export compliance:** the Mac `Info.plist` deliberately has no `ITSAppUsesNonExemptEncryption`
  key. Clips are encrypted with standard AES-GCM / P-256 ECDH from Rust crates (not Apple's
  CryptoKit), so the iOS-style "exempt" answer doesn't apply, and `true` without an
  `ITSEncryptionExportComplianceCode` fails the upload with ITMS-90592. After each upload,
  App Store Connect shows the build as "Missing Compliance": answer the questions there
  (standard algorithms, not proprietary; France availability). If Apple later issues you an
  export compliance code, add `ITSAppUsesNonExemptEncryption = true` plus
  `ITSEncryptionExportComplianceCode = <code>` here and the questions stop.
- **Local Network permission:** `Info.plist` includes `NSLocalNetworkUsageDescription`
  and `NSBonjourServices`, so macOS shows a proper prompt.
- **Sandbox:** the App Store build only has `network.client` + `network.server`. Test the
  `.pkg` build (install it with `sudo installer -pkg <pkg> -target /`) on a second device
  before submitting, since sandbox issues only show up in that build.
- **Clipboard privacy:** newer macOS versions are adding prompts for apps that read the
  pasteboard programmatically. The auto-send watcher may trigger them. Mention it in your
  review notes, and keep the manual "Send clipboard now" path working.
- Paired devices and keys are stored per bundle ID and per sandbox, so the App Store build
  and the DMG build each need pairing once.

## Files

| File | Purpose |
|---|---|
| `src-tauri/tauri.conf.json` | identifier `co.quantyr.clipit`, category, hardened runtime |
| `src-tauri/Info.plist` | merged into the app: Local Network usage text, Bonjour type, encryption flag |
| `src-tauri/Entitlements.appstore.plist.template` | sandbox entitlements (Team ID filled in at build time) |
| `scripts/macos/common.sh` | shared helpers (identity lookup, notarize + staple) |
| `scripts/macos/build-developer-id.sh` | DMG build |
| `scripts/macos/build-appstore.sh` | App Store PKG build (+ optional upload) |
| `scripts/macos/notarize.sh` | notarize/staple an existing DMG |

Never commit `.p12`, `.p8` or `.provisionprofile` files. `.gitignore` excludes them.
