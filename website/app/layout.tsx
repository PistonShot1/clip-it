import type { Metadata, Viewport } from "next";
import "./globals.css";
import { siteName, siteUrl, tagline } from "./_lib/site";

const description =
  "Clipward syncs your clipboard between your Mac, Windows PC, iPhone and Android phone over your own Wi-Fi. No account, no cloud, end-to-end encrypted.";

export const metadata: Metadata = {
  metadataBase: new URL(siteUrl),
  title: { default: `${siteName} · ${tagline}`, template: `%s · ${siteName}` },
  description,
  alternates: { canonical: "/" },
  openGraph: {
    type: "website",
    url: siteUrl,
    siteName,
    title: `${siteName} · ${tagline}`,
    description,
    images: [{ url: "/logo.png", width: 512, height: 512, alt: siteName }],
  },
  twitter: { card: "summary", title: siteName, description },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#F7F7F5" },
    { media: "(prefers-color-scheme: dark)", color: "#1B1B1A" },
  ],
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body className="font-sans antialiased">{children}</body>
    </html>
  );
}
