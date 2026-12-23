# Clipward — iOS (Swift, SwiftUI)

Syncs clipboard text with your other Clipward devices on the **same Wi-Fi**. No server:
Bonjour (`NWListener` + `NWBrowser`) finds devices, and data goes over an end-to-end
encrypted WebSocket built on Network.framework and CryptoKit (see `../PROTOCOL.md`).
No third-party dependencies.

```
ios-clipit/
├── project.yml              # XcodeGen spec → generates ClipIt.xcodeproj
├── ClipIt/
│   ├── ClipItApp.swift      # app entry; starts/stops sync with the app lifecycle
│   ├── ContentView.swift    # SwiftUI screen (PasteButton, pairing, devices, activity)
│   ├── SyncEngine.swift     # listener, browser, connections, pairing, clip routing
│   ├── ClipboardSender.swift # auto-send on open, PasteButton, Send Clipboard intent
│   ├── AppIntents.swift     # Send Text intent (background) + Siri/Action Button shortcuts
│   ├── Crypto.swift         # P-256 ECDH, HKDF, AES-256-GCM, pairing code
│   ├── Protocol.swift       # JSON messages
│   └── Store.swift          # identity + paired devices (UserDefaults)
├── Shared/SendClipboardIntent.swift  # in both the app and the extension
├── Controls/                # Control Center control (iOS 18+ widget extension)
└── ClipItTests/             # crypto vectors + clipboard send rules
```

## Requirements

- macOS with **Xcode 15+**
- **XcodeGen**, which generates the `.xcodeproj` (a hand-written project file breaks easily):
  ```bash
  brew install xcodegen
  ```
- An iPhone/iPad on **iOS 16+**. The Simulator works for the UI and for talking to a Mac
  on the same machine. For real syncing, use a physical device on the same Wi-Fi.

## Run

```bash
cd ios-clipit
xcodegen            # creates ClipIt.xcodeproj (+ ClipIt/Info.plist)
open ClipIt.xcodeproj
```

In Xcode:

1. Select the **ClipIt** target → **Signing & Capabilities** → pick your **Team**.
   A free Apple ID works for running on your own device. If the bundle id is taken,
   change `co.quantyr.clipit` to something unique.
2. Choose your iPhone as the run destination → **Run ▶**.
3. On first launch iOS asks: *"Clipward would like to find and connect to devices on your
   local network"*. Tap **Allow**. If you tapped Don't Allow, turn it back on in
   *Settings → Privacy & Security → Local Network*.

Run the tests with **⌘U**, or:

```bash
xcodebuild test -project ClipIt.xcodeproj -scheme ClipIt \
  -destination 'platform=iOS Simulator,name=iPhone 15'
```

Re-run `xcodegen` whenever you add or remove source files.

## Using it

1. Open Clipward on your desktop or Android phone on the same Wi-Fi.
2. The devices connect and show a **6-digit code**. Check it matches on both screens,
   then tap **Pair** on both.
3. **Other device → iPhone:** while Clipward is open, received clips go straight onto the
   iPhone clipboard.
4. **iPhone → other devices:** open Clipward. If the clipboard changed since last time,
   it goes out as soon as a paired device connects (turn this off with *Send
   When Clipward Opens* in Settings). iOS asks "Allow Paste?" each time unless you set
   *Settings → Clipward → Paste from Other Apps → Allow*. The **Paste** button
   (Apple's `PasteButton`, no prompt) still works as a fallback.
5. **One tap:** the **Send Clipboard** action is on the Action Button, Control Center
   (iOS 18+), Siri ("Send clipboard with Clipward") and Shortcuts. It opens Clipward,
   which sends and shows the result.
6. **Without opening the app:** in Shortcuts, make *Get Clipboard → Send Text (Clipward)*.
   Assign it to **Back Tap** (Settings → Accessibility → Touch → Back Tap → Double Tap)
   to send by double-tapping the back of the phone.
   Clipward runs in the background, connects, sends and disconnects. Turn on *Show in
   Share Sheet* (input: Text) to share selected text from any app.

## iOS limitations (by design, not bugs)

- **Mostly foreground.** iOS suspends apps in the background and closes their sockets.
  After you leave Clipward it keeps syncing for the extra time iOS grants (usually about
  30 seconds), then pauses and reconnects (in about a second) when you come back.
  Paired devices are remembered.
- **No background clipboard reads.** iOS only lets an app read the clipboard while
  it's in the foreground (background reads return nil), which is why **Send Clipboard**
  opens the app. Only Shortcuts' own *Get Clipboard* can read it in the background, so
  *Get Clipboard → Send Text* is the way to send without opening Clipward.
- **Paste prompt.** Reading the clipboard shows "Allow Paste?" unless the user picks
  *Allow* under *Paste from Other Apps*. Clipward only reads when `changeCount` says the
  clipboard changed and at least one device is paired.

## Troubleshooting

| Problem | Fix |
|---|---|
| Nothing under "Nearby" | Check Local Network permission (Settings → Privacy & Security → Local Network → Clipward). Same Wi-Fi? Guest networks often block Bonjour. |
| "Listener failed" in Activity | Another app is using port 47823, or you're on the Simulator while the desktop app is running on the same Mac. Quit one of them. |
| Stuck on "Connecting…" | Firewall on the other device is blocking TCP 47823. |
| Debug without another device | From a computer on the same Wi-Fi: `python ../tools/fake_peer.py <iphone-ip> --send hi` |

## Notes

- The private key is in `UserDefaults`. Moving it to the Keychain is the obvious
  hardening step before shipping.
- Text only for now.
