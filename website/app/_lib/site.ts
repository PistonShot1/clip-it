/**
 * Site-wide facts the pages quote. Keep them here so a change lands everywhere.
 */

export const siteName = "Clipward";
export const tagline = "Your clipboard, on every device you own.";

/** Every legal, support and contact link points at this domain. */
export const siteUrl = "https://clipward.app";
export const supportUrl = `${siteUrl}/support`;
export const privacyUrl = `${siteUrl}/privacy`;
export const termsUrl = `${siteUrl}/terms`;

/** Support inbox. Footer, support page, legal pages and FAQ all point here. */
export const supportEmail = "support@clipward.app";

/** Who publishes the app (tauri.conf.json → bundle.copyright). */
export const publisher = "Quantyr";

/**
 * Android and Windows ship as GitHub release downloads; the release workflow
 * attaches the APK, .exe/.msi and the macOS DMG to every r<x.y.z> tag.
 * TODO(owner): make sure this repository (or a public mirror) is public, or
 * the download links 404 for visitors.
 */
export const releasesUrl = "https://github.com/PistonShot1/clip-it/releases/latest";

/**
 * TODO(owner): fill in once the listings exist (https://apps.apple.com/app/id<numbers>).
 * While empty, the tile says the listing is on its way and has no link.
 */
export const appStoreUrl: string = "";
export const macAppStoreUrl: string = "";

/** Minimum OS versions the builds target. */
export const minIos = "iOS 16";
export const minAndroid = "Android 8.0";
export const minMacos = "macOS 11";
export const minWindows = "Windows 10";

/** The last time the legal pages changed. */
export const legalUpdatedISO = "2026-12-10";

export function formatDate(iso: string): string {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString("en-GB", {
    day: "numeric",
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  });
}
