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

/*
 * Download links. Each one comes from an environment variable so it can be changed in
 * Vercel (Settings → Environment Variables, then Redeploy) without a code change; see
 * .env.example. A link that is empty shows its tile as "coming soon", without a link.
 */
const env = (value: string | undefined, fallback = "") => (value ?? fallback).trim();

/** GitHub releases page, linked from the FAQ and support page. Must be public, or the link 404s. */
export const releasesUrl = env(
  process.env.NEXT_PUBLIC_RELEASES_URL,
  "https://github.com/PistonShot1/clip-it/releases/latest",
);
/** Google Play listing (co.quantyr.clipit). */
export const playStoreUrl = env(
  process.env.NEXT_PUBLIC_PLAY_STORE_URL,
  "https://play.google.com/store/apps/details?id=co.quantyr.clipit",
);
/** App Store (iPhone & iPad), https://apps.apple.com/app/id<numbers>. Empty until the listing is live. */
export const appStoreUrl = env(process.env.NEXT_PUBLIC_APP_STORE_URL);
/** Mac App Store, https://apps.apple.com/app/id<numbers>. Empty until the listing is live. */
export const macAppStoreUrl = env(process.env.NEXT_PUBLIC_MAC_APP_STORE_URL);
/** Windows installer: a release page or a direct .exe/.msi link. Empty until it is set. */
export const windowsDownloadUrl = env(process.env.NEXT_PUBLIC_WINDOWS_DOWNLOAD_URL);
/** Linux: a Snap Store page (or any hosted .deb/.AppImage). Empty until it is published. */
export const linuxDownloadUrl = env(process.env.NEXT_PUBLIC_LINUX_DOWNLOAD_URL);

/** Minimum OS versions the builds target. */
export const minIos = "iOS 16";
export const minAndroid = "Android 8.0";
export const minMacos = "macOS 11";
export const minWindows = "Windows 10";

/** The last time the legal pages changed. */
export const legalUpdatedISO = "2026-12-24";

export function formatDate(iso: string): string {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString("en-GB", {
    day: "numeric",
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  });
}
