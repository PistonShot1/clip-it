import type { Metadata } from "next";
import Link from "next/link";
import { DocPage, H2, Mail, P, UL } from "../_components/site-chrome";
import { formatDate, legalUpdatedISO, publisher, siteName, siteUrl, termsUrl } from "../_lib/site";

export const metadata: Metadata = {
  title: "Terms of Service",
  description: `The terms for using ${siteName}.`,
  alternates: { canonical: termsUrl },
};

export default function TermsPage() {
  return (
    <DocPage eyebrow="Legal" title="Terms of Service" updated={formatDate(legalUpdatedISO)}>
      <P>
        These Terms cover your use of the {siteName} apps and the website at {siteUrl} (together, the
        &ldquo;Service&rdquo;), published by {publisher} (&ldquo;we&rdquo;). By installing or using {siteName} you agree to them.
        Our <Link href="/privacy" className="font-medium text-brand hover:underline dark:text-brand-400">Privacy Policy</Link> explains how data is handled.
      </P>

      <H2>1. Using {siteName}</H2>
      <P>
        {siteName} syncs clipboard text over a local network, between your own devices and those of people who agree to pair with you, such as family and friends. You
        need no account. You must be at least 13 years old (or the minimum age in your country) to use it.
      </P>

      <H2>2. Your content</H2>
      <P>
        What you copy and send is yours. It moves only between paired devices; we never receive it and claim
        no rights in it. You are responsible for what you choose to sync, and for pairing only with devices you
        trust.
      </P>
      <P>
        {siteName} saves the clips you send and receive on each of your devices, for as long as you choose in Settings
        (1 day by default). Anyone who can use an unlocked device may be able to read them. With automatic sending on,
        whatever you copy is sent, including passwords, so turn it off or clear your history when you need to.
      </P>
      <P>
        If you pair with another person&rsquo;s device, the clips you send go to it as well, and are saved in its clip
        history. We can&rsquo;t recall or delete them from there. Send other people only what they agree to receive.
      </P>

      <H2>3. Acceptable use</H2>
      <UL>
        <li>Don&rsquo;t use the Service to access devices or networks you aren&rsquo;t allowed to use.</li>
        <li>Don&rsquo;t try to interfere with other people&rsquo;s devices running {siteName}.</li>
        <li>Don&rsquo;t use the Service in ways that break applicable law.</li>
      </UL>

      <H2>4. App stores and downloads</H2>
      <P>
        If you get {siteName} from the Apple App Store, the Mac App Store, Google Play or another store, that store&rsquo;s terms also
        apply to your download. Apple and Google are not responsible for the app or for support. Builds downloaded from our
        releases page are provided as-is under these Terms.
      </P>

      <H2>5. Availability and changes</H2>
      <P>
        We may update, change or stop parts of the Service. Syncing depends on your devices, operating systems and
        network, which we don&rsquo;t control; operating-system updates may change what {siteName} can do.
        Features marked beta, such as the Clipward keyboard for Android, are unfinished and may change or be removed.
      </P>

      <H2>6. Disclaimers</H2>
      <P>
        The Service is provided &ldquo;as is&rdquo; and &ldquo;as available&rdquo;, without warranties of any kind,
        to the extent the law allows. We don&rsquo;t promise that every clip will arrive, or arrive on time. Don&rsquo;t
        rely on {siteName} as the only copy of anything important: saved clips are deleted automatically.
      </P>

      <H2>7. Limitation of liability</H2>
      <P>
        To the fullest extent permitted by law, we are not liable for indirect, incidental, special or
        consequential damages arising from your use of the Service, including what you chose to copy or send.
        Nothing in these Terms limits rights you have under consumer law that can&rsquo;t be excluded.
      </P>

      <H2>8. Changes to these Terms</H2>
      <P>
        We may update these Terms. We&rsquo;ll change the date at the top, and continued use after a change means you
        accept it.
      </P>

      <H2>9. Governing law</H2>
      <P>
        These Terms are governed by the laws of Malaysia. Any dispute will be resolved in the courts located there,
        unless mandatory local law says otherwise.
      </P>

      <H2>10. Contact</H2>
      <P>
        <Mail />
      </P>
    </DocPage>
  );
}
