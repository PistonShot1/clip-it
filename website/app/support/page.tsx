import type { Metadata } from "next";
import Link from "next/link";
import { Code, DocPage, H2, Mail, P, UL } from "../_components/site-chrome";
import { releasesUrl, siteName, supportUrl } from "../_lib/site";

export const metadata: Metadata = {
  title: "Support",
  description: `Help with installing, pairing and syncing ${siteName}.`,
  alternates: { canonical: supportUrl },
};

export default function SupportPage() {
  return (
    <DocPage
      eyebrow="Support"
      title="How can we help?"
      lead={
        <>
          Most problems come down to the network. Start with the checks below, and if you&rsquo;re still stuck, write
          to <Mail />.
        </>
      }
    >
      <H2 id="not-finding">My devices don&rsquo;t see each other</H2>
      <UL>
        <li>Both devices must be on the <strong>same Wi-Fi network</strong>. A phone on mobile data, or a laptop on a VPN that routes everything, can&rsquo;t be reached.</li>
        <li>Guest, hotel, school and many office networks block devices from talking to each other (&ldquo;client isolation&rdquo;). Try a home network or a phone hotspot.</li>
        <li><strong>iPhone:</strong> Settings → Privacy &amp; Security → Local Network → turn on {siteName}.</li>
        <li><strong>Android:</strong> allow <em>Nearby devices</em> when {siteName} asks, and let it show notifications so it can keep receiving in the background.</li>
        <li><strong>Windows:</strong> when Windows Defender Firewall asks, allow {siteName} on <em>Private networks</em>, and make sure your Wi-Fi is set to a private network. {siteName} uses port <Code>47823</Code>.</li>
        <li><strong>macOS:</strong> if a firewall is on, allow incoming connections for {siteName}.</li>
      </UL>

      <H2 id="pairing">Pairing</H2>
      <UL>
        <li>Both screens show a 6-digit code. Only tap <strong>Pair</strong> (<strong>Codes match</strong> on Android) if the two codes are the same. If they differ, tap <strong>Cancel</strong> (<strong>Reject</strong> on Android) and try again.</li>
        <li>Pairing is remembered. To unpair, open <em>Devices</em>, pick the device and choose <strong>Forget</strong> on both devices; they&rsquo;ll ask for a new code next time.</li>
      </UL>

      <H2 id="sending">Clips aren&rsquo;t arriving</H2>
      <UL>
        <li><strong>From a Mac or PC:</strong> check <em>Auto-send</em> is on, or press <em>Send Clipboard</em>.</li>
        <li><strong>From Android:</strong> sending needs one tap, from the Quick Settings tile, the {siteName} notification, the Share menu or the in-app button. Android doesn&rsquo;t let apps read the clipboard in the background. The optional Clipward keyboard (beta) sends each copy automatically.</li>
        <li><strong>From iPhone:</strong> open {siteName}. It sends what you copied when <em>Send When Clipward Opens</em> is on, or tap <strong>Paste</strong>. If iOS asks, allow pasting.</li>
        <li><strong>To iPhone:</strong> clips arrive while {siteName} is open, and for about 30 seconds after you leave it.</li>
        <li>{siteName} syncs text only for now; images and files are skipped.</li>
      </UL>

      <H2 id="history">Clip history</H2>
      <UL>
        <li>Clips are saved on each device and deleted after 1 day. To keep them longer, change <em>Keep clips for</em> (<em>Delete clips after</em> on Android) in Settings.</li>
        <li>To delete everything, choose <em>Clear History</em> (<em>Clear clip history</em> on Android) in Settings. Do this on each device.</li>
      </UL>

      <H2 id="install">Installing</H2>
      <UL>
        <li>{siteName} for Android is on Google Play, and the iPhone, iPad and Mac versions are coming to the App Store. Windows and Linux builds are on the <a href={releasesUrl} target="_blank" rel="noreferrer" className="font-medium text-brand hover:underline dark:text-brand-400">releases page</a>. Links for every platform are on the <a href="/#download" className="font-medium text-brand hover:underline dark:text-brand-400">download section</a>.</li>
        <li><strong>Windows:</strong> the installer isn&rsquo;t code-signed yet. If SmartScreen appears, choose <Code>More info</Code> → <Code>Run anyway</Code>.</li>
      </UL>

      <H2 id="contact">Contact us</H2>
      <P>
        Email <Mail /> with what you were doing, what you expected and what happened, plus the two devices
        involved and their OS versions. A screenshot helps. Please don&rsquo;t send the contents of private clips.
      </P>
      <P>
        See also the <Link href="/privacy" className="font-medium text-brand hover:underline dark:text-brand-400">Privacy Policy</Link> and{" "}
        <Link href="/terms" className="font-medium text-brand hover:underline dark:text-brand-400">Terms of Service</Link>.
      </P>
    </DocPage>
  );
}
