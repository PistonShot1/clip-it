# Clipward — Android (Kotlin, native)

Syncs clipboard text with your other Clipward devices on the **same Wi-Fi**. No server:
discovery uses mDNS (`NsdManager`), and data goes over an end-to-end encrypted WebSocket
(see `../PROTOCOL.md`).

```
android-clipit/
├── app/src/main/java/co/quantyr/clipit/
│   ├── core/
│   │   ├── Crypto.kt          # P-256 ECDH, HKDF, AES-256-GCM, pairing code
│   │   ├── Protocol.kt        # JSON messages
│   │   ├── Store.kt           # identity + paired devices (SharedPreferences)
│   │   ├── Discovery.kt       # mDNS advertise + browse (NsdManager)
│   │   └── SyncEngine.kt      # WebSocket server/clients, pairing, clip routing
│   ├── service/
│   │   ├── SyncService.kt            # foreground service (keeps sync alive)
│   │   ├── SendClipboardActivity.kt  # invisible: reads clipboard + sends
│   │   └── ClipTileService.kt        # Quick Settings "Send clipboard" tile
│   └── ui/MainActivity.kt     # Jetpack Compose screen
└── app/src/test/…/CryptoVectorsTest.kt   # cross-platform crypto vectors
```

## Requirements

- **Android Studio** Ladybug (2024.2) or newer, which bundles JDK 17+
- A phone or emulator running **Android 8.0 (API 26)+**
- For real syncing, a **physical phone on the same Wi-Fi** as your Mac/PC. The
  emulator sits behind its own NAT, so mDNS from your LAN won't reach it.

## Run

### Android Studio (easiest)

1. **File → Open…** → select the `android-clipit` folder.
2. Let Gradle sync (the first time it downloads Gradle 8.10.2, AGP and dependencies).
3. Plug in your phone with USB debugging on → press **Run ▶**.

### Command line

```bash
cd android-clipit
# needs ANDROID_HOME set, or a local.properties with sdk.dir=/path/to/Android/sdk
./gradlew installDebug        # build + install on the connected phone
./gradlew testDebugUnitTest   # run the crypto/protocol unit tests
cd /Volumes/ExternalSamsungPro/development/side-projects/clip-it/android-clipit
./gradlew installDebug && adb shell am start -n co.quantyr.clipit/.ui.MainActivity
```

On macOS, if `./gradlew` says permission denied: `chmod +x gradlew`.

## Using it

1. Open the app and allow notifications. A persistent **"Clipward is syncing"**
   notification means the foreground service is running.
2. Open Clipward on your desktop (same Wi-Fi). Both apps show a **6-digit code**.
   Check it matches, then tap **Codes match** here and accept on the desktop.
3. **Desktop → phone:** automatic. Copy on the desktop and it's on the phone's
   clipboard, even with the app in the background.
4. **Phone → desktop:** Android 10+ doesn't let background apps read the clipboard,
   so sending takes one tap. Pick whichever suits you:
   - **Quick Settings tile:** pull down the shade → edit (✏️) → drag
     **Send clipboard** in. Copy something, then tap the tile.
   - **Notification action:** tap **Send clipboard** on the Clipward notification.
   - **Share sheet:** select text in any app → **Share → Clipward**.
   - **In the app:** type or paste into the box on the **Clips** tab, then tap send.

   The tile and notification briefly open an invisible activity. That gives the app
   window focus, which is when Android allows the clipboard read; it sends and closes
   straight away.

## Troubleshooting

| Problem | Fix |
|---|---|
| Desktop doesn't show up under "Nearby" | Same Wi-Fi band/network? Guest and office Wi-Fi often block multicast. Some routers have "AP/client isolation", so turn it off. |
| Connection drops when the phone is idle | Settings → Apps → Clipward → Battery → **Unrestricted** (Samsung/Xiaomi/Oppo are aggressive here). |
| Tile says "No paired device connected" | Open the app and check the connection shows **Connected**. |
| Want to see logs | `adb logcat -s ClipIt ClipIt/Discovery` |
| Debug without a desktop | Run `python ../tools/fake_peer.py <phone-ip> --send hi` from a computer on the same Wi-Fi. |

## Notes / next steps

- **Clipward Keyboard (beta, opt-in):** Android lets the default keyboard read the
  clipboard, so while Clipward Keyboard is selected every copy is sent automatically
  (`service/ClipKeyboardService.kt`, rules in `core/AutoSendPolicy.kt`). It's a basic
  keyboard for now. Turn it on from **Settings → Clipward keyboard**. It never stores or sends
  typed text, and skips clips marked sensitive.
- The private key is in SharedPreferences (app-private). Hardening option: wrap it
  with a key from the Android Keystore.
- Text only for now.
