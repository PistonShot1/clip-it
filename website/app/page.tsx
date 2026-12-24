import Link from "next/link";
import { DesktopAppMock, PhoneAppMock } from "./_components/app-mock";
import { Eyebrow, Section, containerClass, sectionLeadClass } from "./_components/container";
import { FaqList, type FaqItem } from "./_components/faq";
import { PhoneFrame, ShotImage, WindowFrame } from "./_components/frames";
import { AndroidIcon, AppleIcon, PlatformPills, PlatformTiles, WindowsIcon } from "./_components/platforms";
import { AgreeLine, Code, SiteFooter, SiteHeader } from "./_components/site-chrome";
import { firstShot, platforms, screenshotsFor, type Platform } from "./_lib/media";
import { releasesUrl, siteName, supportEmail } from "./_lib/site";

/*
 * Every claim here is checked against the app as it is today (README.md and
 * PROTOCOL.md in the repo root). Roadmap items stay in the FAQ, marked as such.
 */

const icon = "h-5 w-5";
const stroke = { fill: "none", stroke: "currentColor", strokeWidth: 1.75, strokeLinecap: "round", strokeLinejoin: "round" } as const;

const features: { title: string; body: string; icon: React.ReactNode }[] = [
  {
    title: "Stays on your Wi-Fi",
    body: "Your devices find each other on the local network and talk directly. Clips never touch the internet, and there is no Clipward server to send them to.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <path d="M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M2 9a14.5 14.5 0 0 1 20 0" />
        <circle cx="12" cy="19.5" r="1" fill="currentColor" />
      </svg>
    ),
  },
  {
    title: "End-to-end encrypted",
    body: "Each pair of devices agrees on its own key (P-256 ECDH), and every clip is sealed with AES-GCM before it leaves the device.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <rect x="4" y="10" width="16" height="11" rx="2" />
        <path d="M8 10V7a4 4 0 0 1 8 0v3" />
      </svg>
    ),
  },
  {
    title: "Pair with a 6-digit code",
    body: "Both screens show the same code. Check it matches, confirm on both, and the two devices trust each other from then on.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <rect x="3" y="6" width="18" height="12" rx="2" />
        <path d="M7 12h.01M10.5 12h.01M14 12h.01M17.5 12h.01" strokeWidth="2.5" />
      </svg>
    ),
  },
  {
    title: "No account to make",
    body: "Install, pair, done. There is nothing to sign up for, no email to give and no password to forget.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <circle cx="12" cy="8" r="4" />
        <path d="M4 21a8 8 0 0 1 16 0" />
        <path d="M3 3l18 18" />
      </svg>
    ),
  },
  {
    title: "Automatic on desktop",
    body: "On macOS and Windows, anything you copy goes to your paired devices on its own. Turn Auto-send off to send only when you press the button.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <rect x="3" y="4" width="18" height="12" rx="2" />
        <path d="M8 20h8M12 16v4" />
      </svg>
    ),
  },
  {
    title: "One tap on your phone",
    body: "Android sends from a Quick Settings tile, the notification or the Share menu, and receives in the background. On iPhone, opening Clipward sends what you copied.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <rect x="6" y="2" width="12" height="20" rx="2.5" />
        <path d="M10.5 18h3" />
      </svg>
    ),
  },
  {
    title: "Keys in the system vault",
    body: "Each device's private key lives in the macOS Keychain, Windows Credential Manager, Android Keystore or iOS Keychain.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <circle cx="8" cy="15" r="4" />
        <path d="M11 12l9-9M17 6l3 3M15 8l2 2" />
      </svg>
    ),
  },
  {
    title: "History you control",
    body: "Recent clips are saved only on your own devices, so you can search them and copy them again. They're deleted after 1 day unless you choose longer, and you can clear them any time.",
    icon: (
      <svg viewBox="0 0 24 24" className={icon} {...stroke}>
        <path d="M4 7h16M10 11v6M14 11v6M6 7l1 13a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1l1-13M9 7V4h6v3" />
      </svg>
    ),
  },
];

const steps = [
  { n: "1", title: "Install on two devices", body: "Put Clipward on any two of your Mac, PC, iPhone or Android phone, on the same Wi-Fi." },
  { n: "2", title: "Match the code", body: "They find each other within seconds. Check both show the same 6 digits, then tap Pair (Codes match on Android) on each." },
  { n: "3", title: "Copy here, paste there", body: "Copy on one device and it's ready to paste on the other. Pairing is remembered next time." },
];

const selfChat = [
  {
    title: "Messaging yourself",
    ours: false,
    steps: [
      "Copy the text.",
      "Open WhatsApp or Telegram and find the chat with yourself.",
      "Paste it and send.",
      "Open the same chat on the other device.",
      "Copy the text again, then paste it where you need it.",
    ],
    note: "",
  },
  {
    title: "With Clipward",
    ours: true,
    steps: ["Copy the text.", "Paste it on the other device."],
    note: "Copying on a Mac or PC sends it for you. On Android, add one tap. On iPhone, open Clipward to send or receive.",
  },
];

const otherIcons = (
  <span className="flex gap-2">
    <WindowsIcon />
    <AndroidIcon />
  </span>
);

const crossFlows = [
  {
    title: "Windows or Android to iPhone, iPad and Mac",
    from: otherIcons,
    to: <AppleIcon />,
    points: [
      "Press Ctrl+C on your PC and the text goes to your iPhone, iPad and Mac.",
      "On Android, one tap sends what you copied.",
      "Your iPhone or iPad receives it while Clipward is open. Your Mac receives it in the background.",
    ],
  },
  {
    title: "iPhone, iPad and Mac to Windows or Android",
    from: <AppleIcon />,
    to: otherIcons,
    points: [
      "Press ⌘C on your Mac and the text is ready to paste on your PC and Android phone.",
      "On iPhone or iPad, open Clipward to send what you copied.",
      "Your PC and Android phone receive it in the background.",
    ],
  },
];

const shareIdeas = [
  { title: "At home", body: "Send the shopping list, a recipe link or a delivery code to everyone's phone at once." },
  { title: "With friends", body: "Share an address, a booking number or a long link without reading it out loud." },
  { title: "No chat needed", body: "No phone numbers to swap and no group to set up. iPhone, Android, Mac and Windows all work together." },
];

const syncRows = [
  { platform: "macOS & Windows", receive: "Automatic", send: "Automatic when you copy, or the Send button" },
  { platform: "Android", receive: "Automatic, even in the background", send: "One tap: Quick Settings tile, notification, Share, or in the app. Automatic with the optional beta keyboard" },
  { platform: "iPhone & iPad", receive: "Automatic while Clipward is open, and for about 30 seconds after", send: "Automatic when you open Clipward, or tap Paste" },
];

const faq: FaqItem[] = [
  {
    q: "Can I use it with family and friends?",
    a: (
      <>
        Yes. Both of you install Clipward, join the same Wi-Fi and check the 6-digit code. After that, a clip you send
        goes to every paired device that&rsquo;s connected, including theirs. Turn off Auto-send on desktop, Send When
        Clipward Opens on iPhone, or automatic copies in the beta Android keyboard if you don&rsquo;t want everything
        you copy to reach them.
      </>
    ),
  },
  {
    q: "Do my devices need to be on the same network?",
    a: (
      <>
        Yes. Clipward only syncs between devices on the same local network, which is what keeps your clips off the
        internet. Guest and office Wi-Fi that stop devices seeing each other (client isolation) won&rsquo;t work; a
        home network or a phone hotspot will.
      </>
    ),
  },
  {
    q: "Why do I have to tap on my phone to send?",
    a: (
      <>
        Android and iOS don&rsquo;t let apps read the clipboard in the background, for good privacy reasons. So on
        Android, sending takes one tap, unless you use the optional Clipward keyboard (beta). On iPhone, Clipward
        sends what you copied when you open it. Receiving on Android happens on its own; on iPhone, clips arrive
        while Clipward is open and for about 30 seconds after you leave it.
      </>
    ),
  },
  {
    q: "Can Clipward see what I copy?",
    a: (
      <>
        No. There is no Clipward server and no account. Clips go straight from one of your devices to another,
        encrypted. Your clip history is saved only on your own devices, and you choose how long to keep it. Read the <Link href="/privacy" className="font-medium text-brand hover:underline dark:text-brand-400">Privacy Policy</Link> for the details.
      </>
    ),
  },
  {
    q: "Does it sync images or files?",
    a: <>Text only for now. Images and files are on the roadmap.</>,
  },
  {
    q: "Windows says the installer is from an unknown publisher.",
    a: (
      <>
        The Windows build isn&rsquo;t code-signed yet, so SmartScreen asks first. Choose <Code>More info</Code>, then{" "}
        <Code>Run anyway</Code>.
      </>
    ),
  },
  {
    q: "Is there a Linux version?",
    a: (
      <>
        It&rsquo;s on its way, through the Snap Store. Until then, a <Code>.deb</Code> and an{" "}
        <Code>.AppImage</Code> are attached to each{" "}
        <a href={releasesUrl} className="font-medium text-brand hover:underline dark:text-brand-400" target="_blank" rel="noreferrer">release</a>.
        Wayland support is still rough, so X11 sessions work best for now.
      </>
    ),
  },
];

const frameLabel: Record<Platform, string> = { macos: "macOS", windows: "Windows", ios: "iPhone", ipad: "iPad", android: "Android" };

function DeviceShot({ platform, className = "" }: { platform: Platform; className?: string }) {
  const shot = firstShot(platform);
  const alt = `${siteName} on ${frameLabel[platform]}`;
  if (platform === "macos" || platform === "windows") {
    return (
      <WindowFrame os={platform} captured={!!shot} className={className}>
        {shot ? <ShotImage shot={shot} alt={alt} /> : <DesktopAppMock />}
      </WindowFrame>
    );
  }
  return (
    <PhoneFrame os={platform} captured={!!shot} className={className}>
      {shot ? <ShotImage shot={shot} alt={alt} /> : <PhoneAppMock os={platform} />}
    </PhoneFrame>
  );
}

export default function HomePage() {
  const gallery = platforms.map((p) => ({ platform: p, shots: screenshotsFor(p) })).filter((g) => g.shots.length > 0);

  return (
    <main className="relative min-h-screen overflow-hidden">
      <div
        aria-hidden
        className="pointer-events-none absolute inset-x-0 top-0 -z-10 h-[560px] bg-[radial-gradient(55%_60%_at_60%_0%,rgba(83,74,183,0.16),transparent_70%)] dark:bg-[radial-gradient(55%_60%_at_60%_0%,rgba(143,135,230,0.16),transparent_70%)]"
      />

      <SiteHeader />

      {/* hero */}
      <section className={`${containerClass} pb-20 pt-10 sm:pt-16`}>
        <div className="grid gap-14 lg:grid-cols-[1.05fr_1fr] lg:items-center">
          <div>
            <span className="inline-flex items-center gap-2 rounded-full border border-line bg-card/70 px-3 py-1 text-xs font-medium text-mute backdrop-blur dark:border-line-dark dark:bg-card-dark/70 dark:text-mute-dark">
              <span className="h-1.5 w-1.5 rounded-full bg-ok dark:bg-ok-dark" />
              Local Wi-Fi only · end-to-end encrypted
            </span>
            <h1 className="mt-5 text-4xl font-bold tracking-tight sm:text-5xl lg:text-6xl">
              Copy here.
              <br />
              <span className="text-brand dark:text-brand-400">Paste there.</span>
            </h1>
            <p className="mt-6 max-w-xl text-base leading-relaxed text-mute dark:text-mute-dark sm:text-lg">
              {siteName} keeps one clipboard across your Mac, Windows PC, iPhone and Android phone. Your devices
              talk to each other over your own Wi-Fi, so there&rsquo;s no account, no cloud and nothing to trust but
              the devices you pair.
            </p>
            <div className="mt-8 flex flex-wrap items-center gap-3">
              <Link
                href="#download"
                className="rounded-lg bg-brand px-5 py-2.5 text-sm font-semibold text-white shadow-sm transition hover:bg-brand-700 dark:bg-brand-400 dark:text-brand-900 dark:hover:bg-brand-300"
              >
                Download {siteName}
              </Link>
              <Link
                href="#how-it-works"
                className="rounded-lg border border-line bg-card px-5 py-2.5 text-sm font-semibold transition hover:border-brand/50 dark:border-line-dark dark:bg-card-dark"
              >
                How it works
              </Link>
            </div>
            <div className="mt-8">
              <PlatformPills />
            </div>
            <AgreeLine className="mt-4" />
          </div>

          <div className="relative mx-auto w-full max-w-[520px] sm:pb-16">
            <DeviceShot platform="macos" className="w-full sm:w-[86%]" />
            <div className="absolute right-0 top-12 hidden w-[38%] rotate-[3deg] sm:block">
              <DeviceShot platform="ios" />
            </div>
          </div>
        </div>
      </section>

      {/* video: made from the same captures as the screenshots (see README.md) */}
      <Section id="video">
        <div className={sectionLeadClass}>
          <Eyebrow>See it work</Eyebrow>
          <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">One clip, every device.</h2>
          <p className="mt-4 text-mute dark:text-mute-dark">
            Copy on Windows and paste on an iPhone. Send it from the iPhone to Android, then from Android to a Mac.
          </p>
        </div>
        <video
          className="mt-10 aspect-video w-full rounded-2xl border border-line bg-[#0F1315] shadow-2xl shadow-brand-900/20 dark:border-line-dark dark:shadow-black/40"
          controls
          playsInline
          preload="none"
          poster="/video/clipward-devices.jpg"
          width={1920}
          height={1080}
          aria-label={`${siteName} syncing clips from Windows to iPhone, iPhone to Android and Android to Mac, then back the other way (36 seconds, music only)`}
        >
          <source src="/video/clipward-devices.mp4" type="video/mp4" />
        </video>
      </Section>

      {/* instead of messaging yourself */}
      <Section id="self-chat">
        <div className={sectionLeadClass}>
          <Eyebrow>No more messages to yourself</Eyebrow>
          <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">Stop messaging yourself on WhatsApp and Telegram.</h2>
          <p className="mt-4 text-mute dark:text-mute-dark">
            You know the routine: paste a link into your own chat, open the app on the other device, and copy it all
            over again. {siteName} skips the chat.
          </p>
        </div>
        <div className="mt-12 grid gap-4 md:grid-cols-2">
          {selfChat.map((c) => (
            <div
              key={c.title}
              className={`rounded-2xl border bg-card p-6 dark:bg-card-dark ${c.ours ? "border-brand/50 dark:border-brand-400/50" : "border-line dark:border-line-dark"}`}
            >
              <h3 className={`text-lg font-semibold ${c.ours ? "text-brand dark:text-brand-400" : ""}`}>{c.title}</h3>
              <ol className="mt-4 list-decimal space-y-2 pl-5 text-sm leading-relaxed text-mute dark:text-mute-dark">
                {c.steps.map((x) => (
                  <li key={x}>{x}</li>
                ))}
              </ol>
              {c.note && <p className="mt-4 text-sm leading-relaxed text-mute dark:text-mute-dark">{c.note}</p>}
            </div>
          ))}
        </div>
        <p className="mt-6 max-w-2xl text-xs leading-relaxed text-mute dark:text-mute-dark">
          Both devices need to be on the same Wi-Fi. WhatsApp and Telegram are trademarks of their owners, and{" "}
          {siteName} isn&rsquo;t connected with either of them.
        </p>
      </Section>

      {/* Windows and Android to Apple, and back */}
      <Section id="cross-platform">
        <div className={sectionLeadClass}>
          <Eyebrow>Windows, Android and Apple</Eyebrow>
          <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">Copy on Windows. Paste on iPhone.</h2>
          <p className="mt-4 text-mute dark:text-mute-dark">
            Your devices don&rsquo;t have to come from the same company. {siteName} moves text between Windows or
            Android and your Apple devices, in both directions.
          </p>
        </div>
        <div className="mt-12 grid gap-4 md:grid-cols-2">
          {crossFlows.map((f) => (
            <div key={f.title} className="rounded-2xl border border-line bg-card p-6 dark:border-line-dark dark:bg-card-dark">
              <div className="flex items-center gap-4 text-brand dark:text-brand-400" aria-hidden>
                {f.from}
                <svg viewBox="0 0 48 24" className="h-6 w-12 text-mute dark:text-mute-dark" {...stroke}>
                  <path d="M2 12h42M37 5l7 7-7 7" />
                </svg>
                {f.to}
              </div>
              <h3 className="mt-5 text-lg font-semibold">{f.title}</h3>
              <ul className="mt-3 space-y-2 text-sm leading-relaxed text-mute dark:text-mute-dark">
                {f.points.map((x) => (
                  <li key={x}>{x}</li>
                ))}
              </ul>
            </div>
          ))}
        </div>
      </Section>

      {/* sharing with other people */}
      <Section id="share">
        <div className={sectionLeadClass}>
          <Eyebrow>Family and friends</Eyebrow>
          <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">On the same Wi-Fi? Send them the text.</h2>
          <p className="mt-4 text-mute dark:text-mute-dark">
            {siteName} works between people, too. Pair with someone next to you, and the text you send is ready to
            paste on their device.
          </p>
        </div>
        <div className="mt-12 grid gap-4 md:grid-cols-3">
          {shareIdeas.map((s) => (
            <div key={s.title} className="rounded-xl border border-line bg-card p-5 dark:border-line-dark dark:bg-card-dark">
              <h3 className="text-[15px] font-semibold">{s.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-mute dark:text-mute-dark">{s.body}</p>
            </div>
          ))}
        </div>
        <p className="mt-6 max-w-2xl text-sm leading-relaxed text-mute dark:text-mute-dark">
          Good to know: a clip goes to every paired device that&rsquo;s connected. Before you pair with someone else,
          turn off automatic sending so they only get what you choose. When you&rsquo;re done, choose Disconnect or
          Forget.
        </p>
      </Section>

      {/* features */}
      <Section id="features">
        <div className={sectionLeadClass}>
          <Eyebrow>Features</Eyebrow>
          <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">A clipboard that only goes where you pair it.</h2>
          <p className="mt-4 text-mute dark:text-mute-dark">
            Small, quiet and private. {siteName} does one job: whatever you copy on one device is ready to paste on
            the next.
          </p>
        </div>
        <div className="mt-12 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {features.map((f) => (
            <div
              key={f.title}
              className="rounded-xl border border-line bg-card p-5 transition hover:border-brand/40 dark:border-line-dark dark:bg-card-dark dark:hover:border-brand-400/40"
            >
              <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-brand/10 text-brand dark:bg-brand-400/15 dark:text-brand-400">{f.icon}</div>
              <h3 className="mt-4 text-[15px] font-semibold">{f.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-mute dark:text-mute-dark">{f.body}</p>
            </div>
          ))}
        </div>
      </Section>

      {/* how it works */}
      <Section id="how-it-works">
        <div className="grid gap-14 lg:grid-cols-2 lg:items-center">
          <div>
            <Eyebrow>How it works</Eyebrow>
            <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">Pair once. Then just copy.</h2>
            <ol className="mt-10 space-y-8">
              {steps.map((s) => (
                <li key={s.n} className="flex gap-4">
                  <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-line bg-card font-mono text-sm font-semibold text-brand dark:border-line-dark dark:bg-card-dark dark:text-brand-400">
                    {s.n}
                  </span>
                  <div>
                    <h3 className="font-semibold">{s.title}</h3>
                    <p className="mt-1 text-sm leading-relaxed text-mute dark:text-mute-dark">{s.body}</p>
                  </div>
                </li>
              ))}
            </ol>
          </div>
          <div className="rounded-2xl border border-line bg-card p-8 dark:border-line-dark dark:bg-card-dark">
            <p className="text-sm font-semibold text-mute dark:text-mute-dark">Make sure the same code shows on the other device:</p>
            <div className="mt-6 grid grid-cols-2 gap-4">
              {["MacBook Pro", "iPhone 17"].map((d) => (
                <div key={d} className="rounded-xl border border-line bg-paper p-4 text-center dark:border-line-dark dark:bg-paper-dark">
                  <p className="text-xs text-mute dark:text-mute-dark">{d}</p>
                  <p className="mt-2 font-mono text-2xl tracking-[0.25em] sm:text-3xl">482913</p>
                  <span className="mt-3 inline-block rounded-lg bg-brand px-3 py-1 text-xs font-semibold text-white dark:bg-brand-400 dark:text-brand-900">Pair</span>
                </div>
              ))}
            </div>
            <p className="mt-6 text-xs leading-relaxed text-mute dark:text-mute-dark">
              The code is worked out from both devices&rsquo; public keys, so if anything sat in the middle the two
              codes wouldn&rsquo;t match.
            </p>
          </div>
        </div>

        <div className="mt-20">
          <h3 className="text-xl font-semibold tracking-tight">What happens on each device</h3>
          <p className="mt-2 max-w-2xl text-sm text-mute dark:text-mute-dark">
            Phones ask for a tap to send because Android and iOS don&rsquo;t let any app read the clipboard in the
            background.
          </p>
          <div className="mt-6 overflow-x-auto rounded-xl border border-line bg-card dark:border-line-dark dark:bg-card-dark">
            <table className="w-full min-w-[560px] text-left text-sm">
              <thead className="border-b border-line text-xs uppercase tracking-wider text-mute dark:border-line-dark dark:text-mute-dark">
                <tr>
                  <th className="px-5 py-3 font-semibold">Device</th>
                  <th className="px-5 py-3 font-semibold">Receiving clips</th>
                  <th className="px-5 py-3 font-semibold">Sending clips</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line dark:divide-line-dark">
                {syncRows.map((r) => (
                  <tr key={r.platform}>
                    <td className="px-5 py-3.5 font-semibold">{r.platform}</td>
                    <td className="px-5 py-3.5 text-mute dark:text-mute-dark">{r.receive}</td>
                    <td className="px-5 py-3.5 text-mute dark:text-mute-dark">{r.send}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </Section>

      {/* screenshots: only once scripts/screenshots has written some */}
      {gallery.length > 0 && (
        <Section id="screenshots">
          <Eyebrow>Screenshots</Eyebrow>
          <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">On every screen you use.</h2>
          <div className="mt-10 space-y-12">
            {gallery.map(({ platform, shots }) => (
              <div key={platform}>
                <p className="text-sm font-semibold text-mute dark:text-mute-dark">{frameLabel[platform]}</p>
                <div className="mt-4 flex items-start gap-6 overflow-x-auto pb-4">
                  {shots.map((s) =>
                    platform === "ios" || platform === "ipad" || platform === "android" ? (
                      <PhoneFrame key={s.light} os={platform} captured className={`shrink-0 ${platform === "ipad" ? "w-[380px]" : "w-[240px]"}`}>
                        <ShotImage shot={s} alt={`${siteName} on ${frameLabel[platform]}: ${s.name}`} />
                      </PhoneFrame>
                    ) : (
                      <WindowFrame key={s.light} os={platform} captured className="w-[340px] shrink-0">
                        <ShotImage shot={s} alt={`${siteName} on ${frameLabel[platform]}: ${s.name}`} />
                      </WindowFrame>
                    ),
                  )}
                </div>
              </div>
            ))}
          </div>
        </Section>
      )}

      {/* download */}
      <Section id="download">
        <div className="rounded-2xl border border-line bg-gradient-to-br from-brand/10 via-card to-card p-8 dark:border-line-dark dark:from-brand-400/10 dark:via-card-dark dark:to-card-dark sm:p-12">
          <Eyebrow>Download</Eyebrow>
          <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">Get {siteName} on two devices.</h2>
          <p className="mt-4 max-w-xl text-mute dark:text-mute-dark">
            Install it on any pair, connect them to the same Wi-Fi, and match the code. Add more devices the same way.
          </p>
          <div className="mt-8">
            <PlatformTiles />
          </div>
          <AgreeLine className="mt-6" />
        </div>
      </Section>

      {/* faq */}
      <Section id="faq">
        <div className="grid gap-10 lg:grid-cols-[minmax(0,22rem)_minmax(0,1fr)] lg:gap-16">
          <div>
            <Eyebrow>FAQ</Eyebrow>
            <h2 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">Questions</h2>
            <p className="mt-4 text-mute dark:text-mute-dark">
              Stuck? See the <Link href="/support" className="font-medium text-brand hover:underline dark:text-brand-400">support page</Link> or
              write to{" "}
              <a href={`mailto:${supportEmail}`} className="font-medium text-brand hover:underline dark:text-brand-400">
                {supportEmail}
              </a>
              .
            </p>
          </div>
          <FaqList items={faq} />
        </div>
      </Section>

      <SiteFooter />
    </main>
  );
}
