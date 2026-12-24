#!/usr/bin/env node
/*
 * Desktop screenshots for the website, without building or running the app.
 *
 * The desktop UI (desktop-clipit/ui) is plain HTML that talks to Rust only
 * through window.__TAURI__ (invoke "get_state", listen "state"). This script
 * opens that HTML in headless Chromium, stands in for __TAURI__ with the demo
 * state in fixtures/desktop/<NN-name>.json, and saves one light and one dark
 * PNG per fixture:
 *
 *   public/screenshots/<os>/<NN-name>.png
 *   public/screenshots/<os>/<NN-name>-dark.png
 *
 * Run it on macOS for the macOS shots and on Windows for the Windows shots,
 * so the system fonts are the real ones (the "Screenshots" GitHub workflow
 * does both). After a redesign: point --ui at the new frontend if it moved,
 * and update the fixtures if the state shape changed. Fixture "ts" values may
 * be "@-<seconds>", meaning that many seconds before now. "view" is the tab
 * to show (clips, devices or settings).
 *
 *   node scripts/screenshots/capture-desktop.mjs                 # os from this machine
 *   node scripts/screenshots/capture-desktop.mjs --os windows
 *   node scripts/screenshots/capture-desktop.mjs --ui ../desktop-clipit/dist --width 400 --height 600
 */
import { existsSync, mkdirSync, readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { chromium } from "playwright";

const here = path.dirname(fileURLToPath(import.meta.url));
const site = path.resolve(here, "../..");
const repo = path.resolve(site, "..");

const args = Object.fromEntries(
  process.argv.slice(2).reduce((acc, a, i, all) => {
    if (a.startsWith("--")) acc.push([a.slice(2), all[i + 1]?.startsWith("--") ? "true" : all[i + 1] ?? "true"]);
    return acc;
  }, []),
);

const os = args.os ?? { darwin: "macos", win32: "windows" }[process.platform];
if (os !== "macos" && os !== "windows") {
  console.error("Pass --os macos or --os windows (this machine is neither).");
  process.exit(1);
}
const uiDir = path.resolve(args.ui ?? path.join(repo, "desktop-clipit", "ui"));
const entry = path.join(uiDir, "index.html");
if (!existsSync(entry)) {
  console.error(`No index.html in ${uiDir}. Pass --ui <folder with the desktop frontend>.`);
  process.exit(1);
}
const width = Number(args.width ?? 400); // tauri.conf.json → app.windows[0]
const height = Number(args.height ?? 600);
const scale = Number(args.scale ?? 3);
const fixturesDir = path.resolve(args.fixtures ?? path.join(here, "fixtures", "desktop"));
const outDir = path.join(site, "public", "screenshots", os);
mkdirSync(outDir, { recursive: true });

function loadFixture(file) {
  const now = Date.now();
  const state = JSON.parse(readFileSync(file, "utf8"));
  for (const h of [...(state.history ?? []), ...(state.events ?? [])]) {
    if (typeof h.ts === "string" && h.ts.startsWith("@")) h.ts = now + Number(h.ts.slice(1)) * 1000;
  }
  if (state.me) state.me.platform = os;
  return state;
}

/* Runs in the page before the app's own script: a stand-in for Tauri's globals. */
function tauriStub(state) {
  const listeners = {};
  window.__TAURI__ = {
    core: {
      invoke: async (cmd) => {
        if (cmd === "get_state") return state;
        if (cmd === "get_analytics_enabled" || cmd === "get_open_at_login") return true;
        console.log(`[screenshot] ignored invoke ${cmd}`);
        return null;
      },
    },
    event: {
      listen: async (name, cb) => {
        (listeners[name] ??= []).push(cb);
        if (name === "state") setTimeout(() => cb({ payload: state }), 0);
        return () => {};
      },
      emit: async () => {},
    },
  };
}

const launch = {};
if (process.env.CHROME_PATH) launch.executablePath = process.env.CHROME_PATH;
const browser = await chromium.launch(launch);
const fixtures = readdirSync(fixturesDir).filter((f) => f.endsWith(".json")).sort();
if (fixtures.length === 0) console.warn(`No fixtures in ${fixturesDir}`);

for (const f of fixtures) {
  const name = f.replace(/\.json$/, "");
  const state = loadFixture(path.join(fixturesDir, f));
  for (const scheme of ["light", "dark"]) {
    const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: scale, colorScheme: scheme });
    page.on("console", (m) => m.text().startsWith("[screenshot]") && console.log(m.text()));
    page.on("pageerror", (e) => console.warn(`[${name}/${scheme}] page error: ${e.message}`));
    await page.addInitScript(tauriStub, state);
    await page.goto(pathToFileURL(entry).href);
    await page.waitForTimeout(400);
    if (state.view && state.view !== "clips") {
      await page.click(`[data-view="${state.view}"]`);
      await page.waitForTimeout(300);
    }
    const out = path.join(outDir, scheme === "dark" ? `${name}-dark.png` : `${name}.png`);
    await page.screenshot({ path: out });
    console.log(`wrote ${path.relative(site, out)}`);
    await page.close();
  }
}
await browser.close();
