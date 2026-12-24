import type { Shot } from "../_lib/media";

/*
 * Device frames drawn in CSS. They hold either a captured screenshot
 * (public/screenshots/<platform>/…) or, until one exists, the built-in
 * illustration from app-mock.tsx, so the page looks finished either way.
 */

export function ShotImage({ shot, alt, className = "" }: { shot: Shot; alt: string; className?: string }) {
  return (
    <picture>
      {shot.dark && <source srcSet={shot.dark} media="(prefers-color-scheme: dark)" />}
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img src={shot.light} alt={alt} loading="lazy" className={`block w-full ${className}`} />
    </picture>
  );
}

export function WindowFrame({
  os,
  title = "Clipward",
  captured = false,
  children,
  className = "",
}: {
  os: "macos" | "windows";
  title?: string;
  /** Holds a real capture: on the Mac that is the menu bar panel, which has no title bar. */
  captured?: boolean;
  children: React.ReactNode;
  className?: string;
}) {
  if (captured && os === "macos") {
    return (
      <div className={`overflow-hidden rounded-[3%/2%] shadow-2xl shadow-brand-900/20 ring-1 ring-black/10 dark:shadow-black/40 dark:ring-white/10 ${className}`}>
        {children}
      </div>
    );
  }
  return (
    <div className={`overflow-hidden rounded-xl border border-line bg-paper shadow-2xl shadow-brand-900/10 dark:border-line-dark dark:bg-paper-dark dark:shadow-black/40 ${className}`}>
      {os === "macos" ? (
        <div className="relative flex h-9 items-center border-b border-line bg-card px-3 dark:border-line-dark dark:bg-card-dark">
          <span className="flex gap-1.5" aria-hidden>
            <span className="h-3 w-3 rounded-full bg-[#FF5F57]" />
            <span className="h-3 w-3 rounded-full bg-[#FEBC2E]" />
            <span className="h-3 w-3 rounded-full bg-[#28C840]" />
          </span>
          <span className="absolute inset-x-0 text-center text-xs font-medium text-mute dark:text-mute-dark">{title}</span>
        </div>
      ) : (
        <div className="flex h-8 items-center justify-between border-b border-line bg-card pl-3 text-xs text-mute dark:border-line-dark dark:bg-card-dark dark:text-mute-dark">
          <span className="flex items-center gap-2">
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img src="/logo.png" alt="" className="h-3.5 w-3.5 rounded-sm" />
            {title}
          </span>
          <span className="flex" aria-hidden>
            <span className="flex h-8 w-11 items-center justify-center">&#x2013;</span>
            <span className="flex h-8 w-11 items-center justify-center">&#x25A1;</span>
            <span className="flex h-8 w-11 items-center justify-center">&#x2715;</span>
          </span>
        </div>
      )}
      {children}
    </div>
  );
}

export function PhoneFrame({
  os,
  captured = false,
  children,
  className = "",
}: {
  os: "ios" | "ipad" | "android";
  /** Holds a real capture, which already shows the camera cutout. */
  captured?: boolean;
  children: React.ReactNode;
  className?: string;
}) {
  if (os === "ipad") {
    return (
      <div className={`rounded-[1.6rem] bg-[#1F1F1D] p-2.5 shadow-2xl shadow-brand-900/20 ring-1 ring-black/10 dark:bg-[#3A3A37] dark:ring-white/10 ${className}`}>
        <div className="overflow-hidden rounded-[1.1rem] bg-paper dark:bg-paper-dark">{children}</div>
      </div>
    );
  }
  return (
    <div className={`rounded-[2.4rem] bg-[#1F1F1D] p-2 shadow-2xl shadow-brand-900/20 ring-1 ring-black/10 dark:bg-[#3A3A37] dark:ring-white/10 ${className}`}>
      <div className="relative overflow-hidden rounded-[2rem] bg-paper dark:bg-paper-dark">
        {captured ? null : os === "ios" ? (
          <span aria-hidden className="absolute left-1/2 top-2 z-10 h-5 w-20 -translate-x-1/2 rounded-full bg-[#1F1F1D]" />
        ) : (
          <span aria-hidden className="absolute left-1/2 top-2.5 z-10 h-3 w-3 -translate-x-1/2 rounded-full bg-[#1F1F1D]" />
        )}
        {children}
      </div>
    </div>
  );
}
