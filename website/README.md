# Clipward website

The landing page, support page, Privacy Policy and Terms for **Clipward**, served at
https://clipward.app. Next.js 15 (App Router) + Tailwind, the same setup as the Nota site,
styled with the Clipward app's own colours (`desktop-clipit/ui/style.css`). Light/dark
follows the visitor's OS, like the app.

```bash
cd website
npm install
npm run dev        # http://localhost:3000
npm run build      # production build; `npm start` serves it
```

Deploys anywhere that runs Next.js (Vercel: set the root directory to `website/`).

## Pages

| URL | File | Also reachable at |
| --- | --- | --- |
| `/` | `app/page.tsx` | |
| `/support` | `app/support/page.tsx` | `/help`, `/contact` |
| `/privacy` | `app/privacy/page.tsx` | `/policy`, `/privacy-policy` |
| `/terms` | `app/terms/page.tsx` | `/tos`, `/tnc`, `/terms-of-service`, `/terms-and-conditions` |

Store listings and the apps should link `https://clipward.app/support`, `/privacy` and `/terms`.

## Facts the pages quote: `app/_lib/site.ts`

Domain, support email (`support@clipward.app`), minimum OS versions and the legal "last updated"
date live there.

## Download links: environment variables

Every download tile reads its link from an environment variable (listed in `.env.example`), so a
link changes without a code change: in Vercel, edit it under **Settings → Environment Variables**
and **Redeploy**. Locally, copy `.env.example` to `.env.local`. An empty link shows its tile as
"coming soon" with no link.

| Variable | Tile | Default |
| --- | --- | --- |
| `NEXT_PUBLIC_PLAY_STORE_URL` | Android | the `co.quantyr.clipit` Play listing |
| `NEXT_PUBLIC_APP_STORE_URL` | iPhone & iPad | empty (coming soon) |
| `NEXT_PUBLIC_MAC_APP_STORE_URL` | macOS | empty (coming soon) |
| `NEXT_PUBLIC_WINDOWS_DOWNLOAD_URL` | Windows | GitHub releases page |
| `NEXT_PUBLIC_LINUX_DOWNLOAD_URL` | Linux | empty (coming soon; Snap Store later) |
| `NEXT_PUBLIC_RELEASES_URL` | FAQ and support links | GitHub releases page |

Owner TODOs: set the App Store links once the listings are live; if the repository goes private,
point Windows, Linux and releases at a public host. Set up the `support@clipward.app` mailbox.

## Screenshots

The pages read `public/screenshots/<platform>/NN-name.png` (plus an optional `NN-name-dark.png`)
at build time, for `macos`, `windows`, `ios` and `android`. The first image of a platform goes
into the hero frame; all of them appear in a Screenshots section. With no images, the page
shows a drawn illustration of the app instead, so it never shows a broken image.

After a redesign, refresh them and rebuild:

| Platform | How | Where it runs |
| --- | --- | --- |
| macOS, Windows | `npm run screenshots:desktop` | Any machine with Node; or the **Screenshots** GitHub workflow (Actions → Run workflow), which renders on real macOS and Windows runners and uploads the PNGs |
| iPhone | `npm run screenshots:ios` | A Mac with Xcode and xcodegen |
| Android | `npm run screenshots:android` | Any machine with the Android SDK and an emulator or USB device |

The GitHub workflow ships as `scripts/screenshots/screenshots.workflow.yml`. Move it into place
once: `mv website/scripts/screenshots/screenshots.workflow.yml .github/workflows/screenshots.yml`.

**Desktop** (`scripts/screenshots/capture-desktop.mjs`) needs no build of the app. The desktop UI
only talks to Rust through `window.__TAURI__`, so the script opens `desktop-clipit/ui/index.html`
in headless Chromium, answers `get_state` with each demo state in
`scripts/screenshots/fixtures/desktop/*.json`, and saves a light and a dark PNG per fixture at
the app's window size (440×680, @2x). If the redesign moves the frontend, pass
`--ui <folder>`; if the state shape changes, update the fixtures. Options: `--os macos|windows`,
`--width`, `--height`, `--scale`, `--fixtures`. Set `CHROME_PATH` to use an installed Chrome.

**iPhone and Android** (`capture-ios.sh`, `capture-android.sh`) build and install the app on a
simulator/emulator, pin the status bar to 9:41, and run `scripts/screenshots/demo_peer.py`,
which joins as "MacBook Pro" over the real protocol and sends three demo clips so the screen
shows a connected device and a populated list. Needs `pip3 install websockets cryptography`.

- The first run shows a pairing code on the device: tap **Accept** once. After that the demo
  peer is trusted and runs are hands-off, as long as the simulator/emulator keeps the app's data.
- iPhone: quit the desktop app on the Mac first (the simulator shares port 47823 with it).
  Pick another device with `DEVICE="iPhone 17 Pro Max"`.
- Android: start a specific AVD with `AVD=Pixel_9`. `SKIP_BUILD=1` reuses the installed build.

To change what the demo shows, edit the desktop fixtures, or pass `--clip` to `demo_peer.py`.
