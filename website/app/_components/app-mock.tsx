/*
 * The Clipward app, drawn in HTML with the app's own tokens
 * (desktop-clipit/ui/style.css). Stands in for screenshots until
 * scripts/screenshots has captured real ones.
 */

function Pill({ tone, children }: { tone: "ok" | "warn"; children: React.ReactNode }) {
  const c =
    tone === "ok"
      ? "border-ok text-ok dark:border-ok-dark dark:text-ok-dark"
      : "border-warn text-warn dark:border-warn-dark dark:text-warn-dark";
  return <span className={`whitespace-nowrap rounded-full border px-2 py-px text-[10px] ${c}`}>{children}</span>;
}

function Card({ children, className = "" }: { children: React.ReactNode; className?: string }) {
  return (
    <div className={`rounded-[10px] border border-line bg-card px-3 py-2.5 dark:border-line-dark dark:bg-card-dark ${className}`}>
      {children}
    </div>
  );
}

function Label({ children }: { children: React.ReactNode }) {
  return <p className="mb-2 mt-4 text-[11px] font-semibold text-mute dark:text-mute-dark">{children}</p>;
}

/** The desktop window's content, as in desktop-clipit/ui/index.html. */
export function DesktopAppMock() {
  return (
    <div aria-hidden className="select-none p-4 text-[12px] text-ink dark:text-ink-dark">
      <div className="flex items-start justify-between">
        <div>
          <p className="text-[18px] font-semibold leading-tight">Clipward</p>
          <p className="mt-0.5 text-[10px] text-mute dark:text-mute-dark">MacBook Pro · port 47823 · id 3f9a21c4</p>
        </div>
        <span className="flex items-center gap-1.5 text-[11px]">
          <span className="relative h-3.5 w-3.5 rounded-[4px] bg-brand dark:bg-brand-400">
            <svg viewBox="0 0 16 16" className="absolute inset-0 h-3.5 w-3.5 text-white dark:text-brand-900" fill="none" stroke="currentColor" strokeWidth="2.2"><path d="M4 8.5l2.5 2.5L12 5.5" /></svg>
          </span>
          Auto-send
        </span>
      </div>
      <div className="mt-3 rounded-lg bg-brand py-2 text-center text-[12px] font-semibold text-white dark:bg-brand-400 dark:text-brand-900">
        Send Clipboard
      </div>

      <Label>Connections</Label>
      <div className="space-y-2">
        <Card className="flex items-center justify-between gap-2">
          <div>
            <p className="font-semibold">iPhone 17</p>
            <p className="text-[10px] text-mute dark:text-mute-dark">ios · 192.168.1.24</p>
          </div>
          <Pill tone="ok">Connected</Pill>
        </Card>
        <Card>
          <div className="flex items-center justify-between gap-2">
            <div>
              <p className="font-semibold">Pixel 9</p>
              <p className="text-[10px] text-mute dark:text-mute-dark">android · 192.168.1.31</p>
            </div>
            <Pill tone="warn">Confirm code</Pill>
          </div>
          <p className="mt-1 text-[10px] text-mute dark:text-mute-dark">Make sure the same code shows on the other device:</p>
          <p className="my-1.5 text-center font-mono text-[20px] tracking-[0.3em]">482913</p>
          <div className="flex justify-end gap-2">
            <span className="rounded-lg border border-line bg-card px-2.5 py-1 text-[11px] text-[#c0392b] dark:border-line-dark dark:bg-card-dark">Cancel</span>
            <span className="rounded-lg bg-brand px-2.5 py-1 text-[11px] font-semibold text-white dark:bg-brand-400 dark:text-brand-900">Pair</span>
          </div>
        </Card>
      </div>

      <Label>Clips</Label>
      <div className="space-y-2">
        <Card>
          <p className="text-[10px] text-mute dark:text-mute-dark">↓ from iPhone 17 · 9:41</p>
          <p className="mt-1 font-mono text-[11px]">Meet at Level 3, room Orchid. Bring the HDMI adapter.</p>
        </Card>
        <Card>
          <p className="text-[10px] text-mute dark:text-mute-dark">↑ to iPhone 17 · 9:38</p>
          <p className="mt-1 font-mono text-[11px]">https://clipward.app/support</p>
        </Card>
      </div>
    </div>
  );
}

/** The iOS screen: a list with the Paste button on top, as in ContentView.swift. */
export function PhoneAppMock({ os }: { os: "ios" | "ipad" | "android" }) {
  return (
    <div aria-hidden className="select-none px-3.5 pb-6 pt-10 text-[11px] text-ink dark:text-ink-dark">
      <p className="text-[22px] font-bold leading-tight">Clipward</p>
      <p className="mt-1 text-[10px] leading-snug text-mute dark:text-mute-dark">
        {os !== "android"
          ? "Tap Paste to send your clipboard."
          : "Use the Quick Settings tile to send from anywhere."}
      </p>
      <div className="mt-3 flex items-center justify-center gap-1.5 rounded-lg bg-brand py-2 text-[12px] font-semibold text-white dark:bg-brand-400 dark:text-brand-900">
        <svg viewBox="0 0 24 24" className="h-3.5 w-3.5" fill="none" stroke="currentColor" strokeWidth="2"><rect x="6" y="4" width="12" height="17" rx="2" /><path d="M9 4h6v3H9z" /></svg>
        {os !== "android" ? "Paste" : "Send clipboard"}
      </div>
      <Label>Connections</Label>
      <Card className="flex items-center justify-between gap-2">
        <div>
          <p className="font-semibold">MacBook Pro</p>
          <p className="text-[9px] text-mute dark:text-mute-dark">macos · 192.168.1.10</p>
        </div>
        <Pill tone="ok">Connected</Pill>
      </Card>
      <Label>Recent</Label>
      <div className="space-y-2">
        <Card>
          <p className="text-[9px] text-mute dark:text-mute-dark">↓ from MacBook Pro · 9:41</p>
          <p className="mt-1 font-mono text-[10px]">git checkout -b landing-page</p>
        </Card>
        <Card>
          <p className="text-[9px] text-mute dark:text-mute-dark">↑ to MacBook Pro · 9:40</p>
          <p className="mt-1 font-mono text-[10px]">Meet at Level 3, room Orchid. Bring the HDMI adapter.</p>
        </Card>
        <Card>
          <p className="text-[9px] text-mute dark:text-mute-dark">↓ from Office PC · 9:12</p>
          <p className="mt-1 font-mono text-[10px]">INV-2026-0412</p>
        </Card>
      </div>
    </div>
  );
}
