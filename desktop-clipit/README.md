# Clipward — Desktop (Tauri v2: macOS, Windows, Linux)

Watches your clipboard and syncs text with your other Clipward devices on the **same
Wi-Fi/LAN**. There's no server: devices find each other with mDNS and talk directly
over an end-to-end encrypted WebSocket (see `../PROTOCOL.md`).

```
desktop-clipit/
├── ui/                    # plain HTML/CSS/JS frontend (no npm/build step)
└── src-tauri/
    ├── tauri.conf.json
    ├── capabilities/      # Tauri v2 permissions
    ├── icons/
    └── src/
        ├── main.rs        # Tauri setup + commands called by the UI
        ├── engine.rs      # WebSocket server/clients, mDNS, pairing, clip routing
        ├── clipboard.rs   # clipboard watcher thread (polls every 500 ms)
        ├── crypto.rs      # P-256 ECDH, HKDF, AES-256-GCM, pairing code (+ tests)
        ├── protocol.rs    # JSON message types
        └── store.rs       # identity + paired devices (JSON in the app data dir)
```

## Prerequisites

1. **Rust** (stable): <https://rustup.rs>
2. **Tauri CLI v2**:
   ```bash
   cargo install tauri-cli --version "^2" --locked
   ```
3. Platform extras:
   - **macOS**: Xcode Command Line Tools: `xcode-select --install`
   - **Windows**: Microsoft C++ Build Tools ("Desktop development with C++") and
     WebView2 (already installed on Windows 10/11)
   - **Linux (Debian/Ubuntu)**:
     ```bash
     sudo apt install libwebkit2gtk-4.1-dev libgtk-3-dev librsvg2-dev \
       libayatana-appindicator3-dev libxdo-dev libssl-dev build-essential
     ```

## Run (dev)

```bash
cd desktop-clipit/src-tauri
cargo tauri dev
```

The first build takes a few minutes. On **macOS** you'll get a *"Clipward would like to
find devices on your local network"* prompt. Click **Allow**, or discovery won't work.
On **Windows** allow it through the firewall on **Private** networks.

## Build an installer

```bash
cd desktop-clipit/src-tauri
cargo tauri build
```

Output goes to `src-tauri/target/release/bundle/` (`.dmg`/`.app` on macOS,
`.msi`/`.exe` on Windows, `.deb`/`.AppImage` on Linux).

## Shipping on macOS (Developer ID DMG / Mac App Store)

See **[MACOS_RELEASE.md](MACOS_RELEASE.md)**: signing, notarization, the App Store `.pkg`
for Transporter, and the GitHub secrets the release workflow uses. Bundle ID:
`co.quantyr.clipit`.

## Shipping on Windows (Microsoft Store)

See **[WINDOWS_STORE.md](WINDOWS_STORE.md)**.

## Tests

```bash
cd desktop-clipit/src-tauri
cargo test
```

Includes the cross-platform crypto test vectors from `../tools/test_vectors.py`
(the Android and iOS apps check the same vectors).

## Using it

1. Open Clipward on two devices on the same Wi-Fi.
2. They connect automatically and show a **6-digit code**. Check it matches on both,
   then click **Accept** on both.
3. Copy text on one device and it appears on the other's clipboard within a second.
   Turn off **Auto-send** if you'd rather send manually with **Send clipboard now**.

Pairing is remembered (stored in the app data dir, e.g.
`~/Library/Application Support/co.quantyr.clipit/clipit.json` on macOS,
`%APPDATA%\co.quantyr.clipit\clipit.json` on Windows). **Forget** removes a device.

## Troubleshooting

| Problem | Fix |
|---|---|
| Nothing under "Nearby" | Same Wi-Fi? Guest/hotel/office networks often block mDNS ("client isolation"). On macOS check *System Settings → Privacy & Security → Local Network*. |
| "Server failed to start on port 47823" | Another Clipward instance is already running. Quit it. |
| Devices are listed but never connect | Firewall is blocking TCP 47823. Allow the app on private networks. |
| Debug without a second device | `python ../tools/fake_peer.py 127.0.0.1 --send "hi"` (see the script header). |

## Notes / next steps

- The private key is stored in a plain JSON file. Moving it to the OS keychain
  (`keyring` crate) is a good hardening step.
- Text only for now. Images would use `arboard`'s `get_image`/`set_image`.
- A tray icon with "start at login" would make it feel native (`tauri-plugin-autostart`).
