import { Download, Smartphone } from "lucide-react";
import { buttonBase, buttonVariants } from "@/components/ui/button";
import type { AndroidRelease } from "@/lib/server/android-app";
import { formatDate, formatFileSize } from "@/utils/format";

/** The Android app, offered to signed-in investors. Shown only while a release is published. */
export function AppDownload({ release }: { release: AndroidRelease }) {
  return (
    <section aria-labelledby="app-download-heading"
      className="flex flex-col gap-4 rounded-2xl border border-border bg-surface p-5 shadow-sm sm:flex-row sm:items-center sm:p-6">
      <span aria-hidden="true" className="flex size-11 shrink-0 items-center justify-center rounded-xl bg-gold/10 text-gold-text">
        <Smartphone className="size-5" />
      </span>
      <div className="min-w-0 flex-1 space-y-1">
        <h2 id="app-download-heading" className="text-base font-semibold tracking-tight sm:text-lg">Get the SeaLease Android app</h2>
        <p className="text-sm text-muted">
          Invest, follow your returns and withdraw from your phone. Open the downloaded file to install it; if Android
          asks, allow installs from your browser.
        </p>
        <p className="text-xs text-muted">
          Version {release.versionName} · {formatFileSize(release.sizeBytes)} · {formatDate(release.publishedAt)} · Android 8 or later
        </p>
      </div>
      {/* A plain anchor: the router must not fetch the file as a page. */}
      <a href={release.url} download className={`${buttonBase} ${buttonVariants.primary} shrink-0`}>
        <Download aria-hidden="true" className="size-4" /> Download app
      </a>
    </section>
  );
}
