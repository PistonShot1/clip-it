import {
  appStoreUrl,
  linuxDownloadUrl,
  macAppStoreUrl,
  minAndroid,
  minIos,
  minMacos,
  minWindows,
  playStoreUrl,
  windowsDownloadUrl,
} from "../_lib/site";

/*
 * The platforms Clipward ships on. Every link comes from an environment variable
 * (see _lib/site.ts and .env.example); a tile without one says it's coming soon.
 */

type Tile = { name: string; detail: string; href: string | null; cta: string; icon: React.ReactNode };

const iconProps = { viewBox: "0 0 24 24", fill: "currentColor", className: "h-6 w-6", "aria-hidden": true } as const;

export function AppleIcon() {
  return (
    <svg {...iconProps}>
      <path d="M16.37 12.74c-.02-2.24 1.83-3.31 1.91-3.36-1.04-1.52-2.66-1.73-3.24-1.75-1.38-.14-2.69.81-3.39.81-.7 0-1.78-.79-2.92-.77-1.5.02-2.89.87-3.66 2.22-1.56 2.71-.4 6.72 1.12 8.92.74 1.08 1.63 2.29 2.79 2.25 1.12-.05 1.54-.72 2.9-.72 1.35 0 1.73.72 2.92.7 1.2-.02 1.96-1.09 2.7-2.18.85-1.25 1.2-2.46 1.22-2.52-.03-.01-2.34-.9-2.35-3.6zM14.14 6.16c.62-.75 1.03-1.79.92-2.83-.89.04-1.97.59-2.6 1.34-.57.66-1.08 1.72-.94 2.74 1 .08 2.01-.5 2.62-1.25z" />
    </svg>
  );
}

export function AndroidIcon() {
  return (
    <svg {...iconProps}>
      <path d="M17.6 9.48l1.84-3.18c.16-.31.04-.69-.26-.85a.637.637 0 0 0-.83.22l-1.88 3.24a11.43 11.43 0 0 0-8.94 0L5.65 5.67a.643.643 0 0 0-.87-.2c-.28.18-.37.54-.22.83L6.4 9.48A10.81 10.81 0 0 0 1 18h22a10.81 10.81 0 0 0-5.4-8.52zM7 15.25a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5zm10 0a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5z" />
    </svg>
  );
}

export function WindowsIcon() {
  return (
    <svg {...iconProps}>
      <path d="M3 5.5l7.4-1v6.9H3V5.5zm8.3-1.1L21 3v8.4h-9.7V4.4zM3 12.6h7.4v6.9L3 18.5v-5.9zm8.3 0H21V21l-9.7-1.4v-7z" />
    </svg>
  );
}

export function LinuxIcon() {
  return (
    <svg {...iconProps} fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <rect x="3" y="4" width="18" height="16" rx="2" />
      <path d="M7 9l3 3-3 3M12 15h5" />
    </svg>
  );
}

export function MacIcon() {
  return (
    <svg {...iconProps} fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <rect x="3" y="4" width="18" height="12" rx="2" />
      <path d="M2 20h20" />
      <path d="M9 16v4M15 16v4" />
    </svg>
  );
}

const soon = "coming soon";

const tiles: Tile[] = [
  {
    name: "macOS",
    detail: `Mac App Store · ${macAppStoreUrl ? `${minMacos}+` : soon}`,
    href: macAppStoreUrl || null,
    cta: "Get on the Mac App Store",
    icon: <MacIcon />,
  },
  {
    name: "Windows",
    detail: windowsDownloadUrl ? `Installer (.exe or .msi) · ${minWindows}+` : `Installer · ${soon}`,
    href: windowsDownloadUrl || null,
    cta: "Download for Windows",
    icon: <WindowsIcon />,
  },
  {
    name: "Linux",
    detail: linuxDownloadUrl ? "Download for Linux" : `Snap Store · ${soon}`,
    href: linuxDownloadUrl || null,
    cta: "Download for Linux",
    icon: <LinuxIcon />,
  },
  {
    name: "iPhone & iPad",
    detail: `App Store · ${appStoreUrl ? `${minIos}+` : soon}`,
    href: appStoreUrl || null,
    cta: "Get on the App Store",
    icon: <AppleIcon />,
  },
  {
    name: "Android",
    detail: `Google Play · ${playStoreUrl ? `${minAndroid}+` : soon}`,
    href: playStoreUrl || null,
    cta: "Get it on Google Play",
    icon: <AndroidIcon />,
  },
];

/** The hero's row of small pills. */
export function PlatformPills() {
  return (
    <ul className="flex flex-wrap gap-2" aria-label="Platforms">
      {tiles.map((p) => (
        <li key={p.name} className="inline-flex items-center gap-2 rounded-lg border border-line bg-card px-3 py-1.5 text-sm font-medium dark:border-line-dark dark:bg-card-dark">
          <span className="text-brand dark:text-brand-400 [&_svg]:h-4 [&_svg]:w-4">{p.icon}</span>
          {p.name}
        </li>
      ))}
    </ul>
  );
}

export function PlatformTiles() {
  return (
    <ul className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5" aria-label="Downloads">
      {tiles.map((p) => {
        const inner = (
          <>
            <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-brand/10 text-brand dark:bg-brand-400/15 dark:text-brand-400">
              {p.icon}
            </span>
            <span className="min-w-0">
              <span className="block text-sm font-semibold">{p.name}</span>
              <span className="mt-0.5 block text-xs leading-snug text-mute dark:text-mute-dark">{p.detail}</span>
            </span>
          </>
        );
        const base = "flex h-full items-center gap-3 rounded-xl border p-3.5 text-left transition";
        return (
          <li key={p.name}>
            {p.href ? (
              <a
                href={p.href}
                target="_blank"
                rel="noreferrer"
                aria-label={p.cta}
                className={`${base} border-line bg-card hover:border-brand/50 hover:shadow-[0_0_0_1px_rgba(83,74,183,0.25)] dark:border-line-dark dark:bg-card-dark dark:hover:border-brand-400/60`}
              >
                {inner}
              </a>
            ) : (
              <div aria-disabled className={`${base} border-dashed border-line opacity-80 dark:border-line-dark`}>
                {inner}
              </div>
            )}
          </li>
        );
      })}
    </ul>
  );
}
