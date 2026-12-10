import Image from "next/image";
import Link from "next/link";
import { containerClass } from "./container";
import { publisher, siteName, supportEmail } from "../_lib/site";

export function Logo({ size = 32 }: { size?: number }) {
  return (
    <Image
      src="/logo.png"
      alt={siteName}
      width={size}
      height={size}
      priority
      className="rounded-lg shadow-sm ring-1 ring-black/5 dark:ring-white/10"
    />
  );
}

const navLink = "hover:text-ink dark:hover:text-ink-dark";

export function SiteHeader() {
  return (
    <header className={`${containerClass} flex items-center justify-between gap-4 py-6`}>
      <Link href="/" className="flex items-center gap-2.5">
        <Logo />
        <span className="text-base font-semibold tracking-tight">{siteName}</span>
      </Link>
      <nav className="hidden items-center gap-8 text-sm text-mute dark:text-mute-dark md:flex">
        <Link href="/#features" className={navLink}>Features</Link>
        <Link href="/#how-it-works" className={navLink}>How it works</Link>
        <Link href="/#download" className={navLink}>Download</Link>
        <Link href="/support" className={navLink}>Support</Link>
      </nav>
      <Link
        href="/#download"
        className="rounded-lg bg-brand px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-brand-700 dark:bg-brand-400 dark:text-brand-900 dark:hover:bg-brand-300"
      >
        Get {siteName}
      </Link>
    </header>
  );
}

/** "By using Clipward you agree to the Terms and Privacy Policy." */
export function AgreeLine({ className = "" }: { className?: string }) {
  return (
    <p className={`text-xs text-mute dark:text-mute-dark ${className}`}>
      By using {siteName} you agree to the{" "}
      <Link href="/terms" className="text-brand hover:underline dark:text-brand-400">Terms</Link> and{" "}
      <Link href="/privacy" className="text-brand hover:underline dark:text-brand-400">Privacy Policy</Link>.
    </p>
  );
}

export function SiteFooter() {
  return (
    <footer className={`${containerClass} border-t border-line py-10 text-sm text-mute dark:border-line-dark dark:text-mute-dark`}>
      <div className="flex flex-col items-start justify-between gap-6 sm:flex-row sm:items-center">
        <div className="flex items-center gap-2.5">
          <Logo size={28} />
          <span className="font-medium text-ink dark:text-ink-dark">{siteName}</span>
        </div>
        <nav className="flex flex-wrap items-center gap-x-6 gap-y-2">
          <Link href="/support" className={navLink}>Support</Link>
          <Link href="/terms" className={navLink}>Terms</Link>
          <Link href="/privacy" className={navLink}>Privacy</Link>
          <a href={`mailto:${supportEmail}`} className={navLink}>Contact</a>
        </nav>
        <p>© {new Date().getFullYear()} {publisher}.</p>
      </div>
    </footer>
  );
}

/** Shell for /support, /privacy and /terms. */
export function DocPage({
  eyebrow,
  title,
  updated,
  lead,
  children,
}: {
  eyebrow: string;
  title: string;
  updated?: string;
  lead?: React.ReactNode;
  children: React.ReactNode;
}) {
  return (
    <main className="min-h-screen">
      <SiteHeader />
      <article className={`${containerClass} pb-24 pt-8`}>
        <p className="text-xs font-semibold uppercase tracking-wider text-mute dark:text-mute-dark">{eyebrow}</p>
        <h1 className="mt-2 text-4xl font-bold tracking-tight sm:text-5xl">{title}</h1>
        {updated && <p className="mt-3 text-sm text-mute dark:text-mute-dark">Last updated {updated}</p>}
        {lead && <div className="mt-5 max-w-3xl text-lg leading-relaxed text-mute dark:text-mute-dark">{lead}</div>}
        <div className="mt-10 space-y-6 text-[15px] leading-relaxed text-ink/85 dark:text-ink-dark/85">{children}</div>
        <div className="mt-16 max-w-3xl rounded-xl border border-line bg-card p-5 text-sm text-mute dark:border-line-dark dark:bg-card-dark dark:text-mute-dark">
          Questions? Write to <Mail />. A person reads every message.
        </div>
      </article>
      <SiteFooter />
    </main>
  );
}

export function H2({ id, children }: { id?: string; children: React.ReactNode }) {
  return (
    <h2 id={id} className="mt-10 max-w-3xl scroll-mt-6 text-xl font-semibold tracking-tight text-ink dark:text-ink-dark">
      {children}
    </h2>
  );
}

export function P({ children, className = "" }: { children: React.ReactNode; className?: string }) {
  return <p className={`max-w-3xl ${className}`}>{children}</p>;
}

export function UL({ children }: { children: React.ReactNode }) {
  return <ul className="ml-5 max-w-3xl list-disc space-y-2 marker:text-mute">{children}</ul>;
}

export function Mail() {
  return (
    <a href={`mailto:${supportEmail}`} className="font-medium text-brand hover:underline dark:text-brand-400">
      {supportEmail}
    </a>
  );
}

/** Inline monospace, the way the app shows codes and clip text. */
export function Code({ children }: { children: React.ReactNode }) {
  return (
    <code className="rounded-md border border-line bg-card px-1.5 py-0.5 font-mono text-[0.85em] dark:border-line-dark dark:bg-card-dark">
      {children}
    </code>
  );
}
