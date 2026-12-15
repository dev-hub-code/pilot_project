import { Bell, Download, ShieldCheck, Smartphone } from "lucide-react";
import type { AndroidRelease } from "@/lib/server/android-app";
import { formatDate } from "@/utils/format";
import { CtaLink, IconTile, Section, SectionHeader, glass } from "./landing-ui";

function formatSize(bytes: number): string {
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

/** Installing an app from a website, as Android asks for it the first time. */
const STEPS = [
  "Tap Download on your Android phone. If your browser warns about the file, choose Download anyway.",
  "Open the downloaded SeaLease.apk. Android asks once to allow installs from your browser: allow it, then go back.",
  "Tap Install, then open SeaLease and sign in with your account, or create one.",
];

/**
 * The Android app, offered for download from the site itself. Shown only while a release is published; the app then
 * keeps itself up to date from the same release description.
 */
export function AndroidApp({ release }: { release: AndroidRelease }) {
  return (
    <Section id="app" labelledBy="app-heading">
      <div className={`grid gap-10 rounded-[2rem] p-6 sm:p-10 lg:grid-cols-[1.1fr_1fr] lg:items-center ${glass}`}>
        <div className="space-y-6">
          <SectionHeader id="app-heading" pill="Android app" lead="SeaLease In" soft="Your Pocket">
            Invest, pay, follow your returns and withdraw from your phone. The app has everything your account has on
            the website, and tells you when there is a new version.
          </SectionHeader>
          <div className="flex flex-wrap items-center gap-4">
            <CtaLink href={release.url} download arrow={false}>
              <Download aria-hidden="true" className="size-4" /> Download for Android
            </CtaLink>
            <p className="text-sm text-muted">
              Version {release.versionName} · {formatSize(release.sizeBytes)} · {formatDate(release.publishedAt)}
              <br />
              Android 8 or later. iPhone: use the website.
            </p>
          </div>
          {release.notes.length > 0 && (
            <div className="space-y-2">
              <h3 className="text-sm font-semibold">What&apos;s new</h3>
              <ul className="list-disc space-y-1 pl-5 text-sm text-muted">
                {release.notes.map((note) => <li key={note}>{note}</li>)}
              </ul>
            </div>
          )}
        </div>
        <div className="space-y-5">
          <ol className="space-y-4">
            {STEPS.map((step, i) => (
              <li key={step} className="flex gap-4">
                <IconTile><span className="font-display text-base font-semibold">{i + 1}</span></IconTile>
                <p className="pt-2.5 text-sm leading-relaxed">{step}</p>
              </li>
            ))}
          </ol>
          <ul className="space-y-3 border-t border-glass-border pt-5 text-sm text-muted">
            <li className="flex gap-3">
              <Bell aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-gold-text" />
              Updates come through the app: when a new version is out it asks you to install it, and checks the file first.
            </li>
            <li className="flex gap-3">
              <ShieldCheck aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-gold-text" />
              <span>
                Only download SeaLease from this page. To check the file, its SHA-256 is{" "}
                <span className="font-mono text-xs break-all text-foreground">{release.sha256}</span>
              </span>
            </li>
            <li className="flex gap-3">
              <Smartphone aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-gold-text" />
              Screenshots are blocked in the app, to keep your details private.
            </li>
          </ul>
        </div>
      </div>
    </Section>
  );
}
