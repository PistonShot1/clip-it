import type { Metadata } from "next";
import { DocPage, H2, Mail, P, UL } from "../_components/site-chrome";
import { formatDate, legalUpdatedISO, privacyUrl, publisher, siteName, siteUrl } from "../_lib/site";

export const metadata: Metadata = {
  title: "Privacy Policy",
  description: `How ${siteName} handles your clipboard and your data.`,
  alternates: { canonical: privacyUrl },
};

export default function PrivacyPage() {
  return (
    <DocPage eyebrow="Legal" title="Privacy Policy" updated={formatDate(legalUpdatedISO)}>
      <P>
        This policy explains what the {siteName} apps for macOS, Windows, Linux, iOS and Android (&ldquo;{siteName}&rdquo;)
        and the website at {siteUrl} do with your information. {siteName} is published by {publisher} (&ldquo;we&rdquo;).
      </P>

      <H2>The short version</H2>
      <UL>
        <li>{siteName} has no account and no server. We never receive your clips.</li>
        <li>Clips travel only between devices you have paired, over your local network, end-to-end encrypted.</li>
        <li>The apps contain no analytics, advertising or tracking code.</li>
      </UL>

      <H2>1. What the app handles, and where it stays</H2>
      <P>Everything below stays on your own devices:</P>
      <UL>
        <li><strong>Clipboard text.</strong> When you send a clip (automatically on desktop with Auto-send on, or with a tap on a phone), its text is encrypted and sent to your paired devices on the same network, which place it on their clipboard. The Activity list keeps your most recent clips in memory only; it is not written to disk and clears when the app quits.</li>
        <li><strong>Device identity.</strong> Each install creates a random device ID and a key pair. The private key is kept in the system&rsquo;s secure store (macOS Keychain, Windows Credential Manager, Linux Secret Service where available, Android Keystore, iOS Keychain).</li>
        <li><strong>Paired devices.</strong> The name, platform, ID and public key of each device you pair with, so they recognise each other next time.</li>
        <li><strong>Settings</strong>, such as whether Auto-send is on.</li>
      </UL>

      <H2>2. What other devices on your network can see</H2>
      <P>
        To be found, {siteName} announces itself on the local network with Bonjour/mDNS. That announcement includes
        your device name, its platform and a short device ID, and is visible to other devices on the same network.
        Clip contents are never part of it. Clips are only sent to devices you have accepted with the 6-digit
        pairing code, and are encrypted with AES-GCM using a key that only the two paired devices hold.
      </P>

      <H2>3. What we don&rsquo;t collect</H2>
      <UL>
        <li>No account, name, email address or phone number.</li>
        <li>No clipboard contents, ever. We have no server that could receive them.</li>
        <li>No analytics, crash reporting, advertising identifiers or location.</li>
      </UL>

      <H2>4. Third parties</H2>
      <P>
        You may download {siteName} from the Apple App Store, the Mac App Store or GitHub. Those services handle
        your download under their own privacy policies, and may share aggregate, anonymous install statistics with
        us. Our website is served by a hosting provider that keeps standard server logs (such as IP address,
        browser type and the pages requested) for security and to keep the site running. The website sets no
        tracking cookies.
      </P>

      <H2>5. Your controls</H2>
      <UL>
        <li>Turn off Auto-send on desktop to send only when you choose.</li>
        <li>Choose <strong>Forget</strong> on a paired device to stop syncing with it.</li>
        <li>Uninstalling {siteName} removes its data. On some systems the key in the secure store may remain until you delete it there.</li>
      </UL>
      <P>
        Because we hold no personal data about you, there is nothing for us to export or delete on request. If you
        email us, we use your message and address only to reply, and delete the conversation when it&rsquo;s no
        longer needed.
      </P>

      <H2>6. Security</H2>
      <P>
        Devices agree on a shared key with P-256 ECDH and HKDF, and every clip is sealed with AES-GCM. The pairing
        code is derived from both devices&rsquo; public keys, so a device in the middle would show a different code.
        Only accept a pairing when both codes match. Anything you copy on a desktop with Auto-send on is sent to your
        paired devices, including passwords; turn Auto-send off if you&rsquo;d rather choose.
      </P>

      <H2>7. Children</H2>
      <P>{siteName} is not directed at children under 13, and collects no personal information from anyone.</P>

      <H2>8. Changes to this policy</H2>
      <P>
        If this policy changes, we&rsquo;ll update this page and the date at the top. If a change affects what the app
        does with your data, we&rsquo;ll also say so in the release notes.
      </P>

      <H2>9. Contact</H2>
      <P>
        Questions about privacy: <Mail />.
      </P>
    </DocPage>
  );
}
