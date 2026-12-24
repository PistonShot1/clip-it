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
        <li>Each device saves a history of the clips it sends and receives, for 1 day unless you choose longer. You can delete it at any time.</li>
        <li>The apps send anonymous usage counts (such as &ldquo;a clip was sent&rdquo;) and crash reports to Google&rsquo;s Firebase, which you can turn off in the app. These never include your clips, device names or network details.</li>
        <li>No advertising, no advertising identifiers and no cross-app tracking.</li>
      </UL>

      <H2>1. What the app handles, and where it stays</H2>
      <P>We never receive anything in this list. It is kept on your own devices, and clips and device details are shared only as described here and in section 2:</P>
      <UL>
        <li><strong>Clipboard text.</strong> When you send a clip, its text is encrypted and sent to your paired devices on the same network, which place it on their clipboard. On desktop this happens each time you copy while <strong>Auto-send</strong> is on. On iPhone and iPad it happens when you open {siteName} while <strong>Send When Clipward Opens</strong> is on. Both are on by default. You can also send with a button, the Share menu, a shortcut or, on Android, the Quick Settings tile or notification.</li>
        <li><strong>Clip history.</strong> Each device saves the text of the clips it sends and receives, with the time and the name of the other device, in a database in the app&rsquo;s private storage. Clips are deleted after 1 day by default. In Settings you can choose 1 to 3,650 days, and at most 1,000 clips are kept. Expired clips are deleted while {siteName} is running, or the next time you open it. You can delete one clip or clear the whole history at any time; this doesn&rsquo;t delete copies on your other devices. {siteName} doesn&rsquo;t add its own encryption to this history, so it is protected by your device&rsquo;s lock and storage encryption.</li>
        <li><strong>Backups.</strong> If you back up your iPhone, iPad or computer (for example with iCloud or Time Machine), the backup may include your clip history and settings. {siteName} for Android opts out of Android&rsquo;s app backup.</li>
        <li><strong>Clipward keyboard (Android, beta, optional).</strong> If you make it your keyboard, it reads the clipboard when it changes and sends what you copied to your paired devices, unless you turn that off. It skips copies that Android marks as sensitive, and never stores or sends what you type.</li>
        <li><strong>Device identity.</strong> Each install creates a random device ID and a key pair. The private key is kept in the system&rsquo;s secure store (macOS Keychain, Windows Credential Manager, Linux Secret Service where available, Android Keystore, iOS Keychain). If that store isn&rsquo;t available, the key is kept in the app&rsquo;s private storage instead.</li>
        <li><strong>Paired devices.</strong> The name, platform, ID and public key of each device you pair with, so they recognise each other next time.</li>
        <li><strong>Connection log.</strong> When devices connected, disconnected or paired, with their names. Entries are deleted after 24 hours.</li>
        <li><strong>Settings</strong>, such as whether Auto-send is on and how long clips are kept.</li>
      </UL>

      <H2>2. What other devices on your network can see</H2>
      <P>
        To be found, {siteName} announces itself on the local network with Bonjour/mDNS. That announcement includes
        your device name, its platform and its random device ID, and is visible to other devices on the same network.
        Clip contents are never part of it. Clips are only sent to devices you have paired by confirming the 6-digit
        code, and are encrypted with AES-GCM using a key that only the two paired devices hold.
      </P>

      <H2>3. What we don&rsquo;t collect</H2>
      <UL>
        <li>No account, name, email address or phone number.</li>
        <li>No clipboard contents or clip history, ever. We have no server that could receive them.</li>
        <li>No advertising identifiers or precise location.</li>
      </UL>

      <H2>4. Anonymous usage statistics and crash reports</H2>
      <P>
        To learn which features people use, the apps send a small number of anonymous events to Google Analytics
        for Firebase (Google LLC). When the app crashes, it also sends a crash report
        (see below). You can turn both off at any time with <strong>Share usage stats and crash reports</strong>{" "}
        in the app; when it&rsquo;s off, nothing is sent.
      </P>
      <UL>
        <li><strong>What is sent:</strong> that the app was opened; that a clip was sent or received, with how many devices and how it was sent (for example the Quick Settings tile or Auto-send); that Auto-send was turned on or off on desktop; that a device was paired, rejected or forgotten, with the other device&rsquo;s platform (such as &ldquo;android&rdquo;); and basic app and system information such as app version, operating system and device model.</li>
        <li><strong>What is never sent:</strong> clipboard contents, device names, device IDs used for pairing, keys, or the addresses of devices on your network.</li>
        <li><strong>Identifiers:</strong> a random analytics ID created for each install, used only to count users and sessions. It is not linked to your name or account (there is none), and is reset when you turn usage stats off. On iPhone and iPad, Google Analytics may also read Apple&rsquo;s identifier for vendor, which is the same only across apps from one developer. We don&rsquo;t use advertising identifiers (IDFA or Android Advertising ID) and turn off ad personalisation signals.</li>
        <li><strong>Location:</strong> Google Analytics derives an approximate location (country or city) from your IP address, and does not store the IP address itself.</li>
        <li><strong>Crash reports</strong> (Firebase Crashlytics on iOS and Android): where in the app&rsquo;s code the crash happened (stack trace), the app version, device model, operating system version, orientation, free memory and disk space, and a random installation ID. On desktop, only the file and line where the app hit an internal error. Crash reports never include clipboard contents or device names.</li>
        <li><strong>Retention:</strong> usage events are kept by Google Analytics for 2 months, after which only aggregated reports remain. Crash reports are kept for 90 days.</li>
      </UL>
      <P>
        Google processes this data under the{" "}
        <a className="underline" href="https://business.safety.google/privacy/">Google Privacy Policy</a> and the
        Google Analytics terms. We don&rsquo;t sell it or use it for advertising.
      </P>

      <H2>5. Third parties</H2>
      <P>
        You may download {siteName} from the Apple App Store, the Mac App Store, Google Play or GitHub. Those services handle
        your download under their own privacy policies, and may share aggregate, anonymous install statistics with
        us. Our website is served by a hosting provider that keeps standard server logs (such as IP address,
        browser type and the pages requested) for security and to keep the site running. The website sets no
        tracking cookies.
      </P>

      <H2>6. Your controls</H2>
      <UL>
        <li>Turn off <strong>Auto-send</strong> on desktop, or <strong>Send When Clipward Opens</strong> on iPhone and iPad, to send only when you choose.</li>
        <li>In Settings, choose how long clips are kept, or clear the whole history.</li>
        <li>Turn off <strong>Share usage stats and crash reports</strong> to stop sending usage events and crash reports. Unsent crash reports are deleted.</li>
        <li>Choose <strong>Forget</strong> on a paired device to stop syncing with it.</li>
        <li>Uninstalling {siteName} on a phone or tablet removes its clip history and settings. On a computer, these may stay in the app&rsquo;s data folder after you uninstall, so clear your history first. On some systems the key in the secure store may remain until you delete it there.</li>
      </UL>
      <P>
        We can&rsquo;t link usage events to you, so we can&rsquo;t find or export them on request; turning usage stats
        off resets your analytics ID and stops all further events. If you
        email us, we use your message and address only to reply, and delete the conversation when it&rsquo;s no
        longer needed.
      </P>

      <H2>7. Security</H2>
      <P>
        Devices agree on a shared key with P-256 ECDH and HKDF, and every clip is sealed with AES-GCM. The pairing
        code is derived from both devices&rsquo; public keys, so a device in the middle would show a different code.
        Only confirm a pairing when both codes match. Anything you copy on a desktop with Auto-send on, or have on the
        clipboard when {siteName} opens on iPhone or iPad with Send When Clipward Opens on, is sent to your paired
        devices and saved in their clip history. This includes passwords. Turn these settings off if you&rsquo;d
        rather choose.
      </P>
      <P>
        If you pair with someone else&rsquo;s device, such as a friend&rsquo;s phone, it receives every clip you send
        while it&rsquo;s connected and saves it in its own history. Choosing Disconnect or Forget stops new clips, but
        doesn&rsquo;t delete the ones it already has.
      </P>

      <H2>8. Children</H2>
      <P>{siteName} is not directed at children under 13, and we don&rsquo;t knowingly collect personal information from them.</P>

      <H2>9. Changes to this policy</H2>
      <P>
        If this policy changes, we&rsquo;ll update this page and the date at the top. If a change affects what the app
        does with your data, we&rsquo;ll also say so in the release notes.
      </P>

      <H2>10. Contact</H2>
      <P>
        Questions about privacy: <Mail />.
      </P>
    </DocPage>
  );
}
