# Clip It — Android (Kotlin, native)

Syncs clipboard text with your other Clip It devices on the **same Wi-Fi**. No server:
discovery uses mDNS (`NsdManager`), and data goes over an end-to-end encrypted WebSocket
(see `../PROTOCOL.md`).

```
android-clipit/
├── app/src/main/java/com/nandaprian/clipit/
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
```

On macOS, if `./gradlew` says permission denied: `chmod +x gradlew`.

## Using it

1. Open the app and allow notifications. A persistent **"Clip It is syncing"**
   notification means the foreground service is running.
2. Open Clip It on your desktop (same Wi-Fi). Both apps show a **6-digit code**.
   Check it matches, then tap **Accept** on both.
3. **Desktop → phone:** automatic. Copy on the desktop and it's on the phone's
   clipboard, even with the app in the background.
4. **Phone → desktop:** Android 10+ doesn't let background apps read the clipboard,
   so sending takes one tap. Pick whichever suits you:
   - **Quick Settings tile:** pull down the shade → edit (✏️) → drag
     **Send clipboard** in. Copy something, then tap the tile.
   - **Notification action:** tap **Send clipboard** on the Clip It notification.
   - **Share sheet:** select text in any app → **Share → Clip It**.
   - **In the app:** the big **Send clipboard** button.

   The tile and notification briefly open an invisible activity. That gives the app
   window focus, which is when Android allows the clipboard read; it sends and closes
   straight away.

## Troubleshooting

| Problem | Fix |
|---|---|
| Desktop doesn't show up under "Nearby" | Same Wi-Fi band/network? Guest and office Wi-Fi often block multicast. Some routers have "AP/client isolation", so turn it off. |
| Connection drops when the phone is idle | Settings → Apps → Clip It → Battery → **Unrestricted** (Samsung/Xiaomi/Oppo are aggressive here). |
| Tile says "No paired device connected" | Open the app and check the connection shows **Connected**. |
| Want to see logs | `adb logcat -s ClipIt ClipIt/Discovery` |
| Debug without a desktop | Run `python ../tools/fake_peer.py <phone-ip> --send hi` from a computer on the same Wi-Fi. |

## Notes / next steps

- **Fully automatic phone → desktop** needs a custom keyboard (IME), because the
  default keyboard is allowed to read the clipboard. That's how SwiftKey syncs with
  Windows. A good v2 feature.
- The private key is in SharedPreferences (app-private). Hardening option: wrap it
  with a key from the Android Keystore.
- Text only for now.
