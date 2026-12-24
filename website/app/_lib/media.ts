import { existsSync, readdirSync } from "node:fs";
import path from "node:path";

/*
 * App screenshots are written by the scripts in scripts/screenshots/ into
 *
 *   public/screenshots/<platform>/<NN>-<name>[-dark].png
 *
 * where <platform> is macos | windows | ios | ipad | android. The pages read the
 * folder at build time: a platform with no files falls back to the built-in
 * illustration, so the site never links an image that 404s. Re-run the
 * scripts after a redesign and rebuild; nothing else needs to change.
 */

export type Platform = "macos" | "windows" | "ios" | "ipad" | "android";
export const platforms: Platform[] = ["macos", "windows", "ios", "ipad", "android"];

export type Shot = { light: string; dark: string | null; name: string };

const root = path.join(process.cwd(), "public", "screenshots");

export function screenshotsFor(platform: Platform): Shot[] {
  const dir = path.join(root, platform);
  if (!existsSync(dir)) return [];
  const files = readdirSync(dir).filter((f) => f.endsWith(".png")).sort();
  const light = files.filter((f) => !f.endsWith("-dark.png"));
  return light.map((f) => {
    const dark = f.replace(/\.png$/, "-dark.png");
    return {
      name: f.replace(/^\d+-/, "").replace(/\.png$/, "").replace(/-/g, " "),
      light: `/screenshots/${platform}/${f}`,
      dark: files.includes(dark) ? `/screenshots/${platform}/${dark}` : null,
    };
  });
}

/** The first screenshot of a platform, or null when none has been captured yet. */
export function firstShot(platform: Platform): Shot | null {
  return screenshotsFor(platform)[0] ?? null;
}
