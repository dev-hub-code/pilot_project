import { History } from "lucide-react";
import type { TermsVersion } from "@/types/terms";
import { formatDateTime } from "@/utils/format";

/** The versions before the one in force, newest first; nothing when there are none. */
export function EarlierVersions({ history }: { history: TermsVersion[] }) {
  if (history.length <= 1) return null;
  return (
    <section aria-labelledby="versions-title" className="overflow-hidden rounded-2xl border border-border bg-surface shadow-sm">
      <h2 id="versions-title" className="flex items-center gap-3 border-b border-border bg-background/40 px-5 py-4 font-semibold tracking-tight">
        <span aria-hidden="true" className="flex size-9 items-center justify-center rounded-xl bg-ink text-on-ink shadow-sm dark:bg-gold dark:text-on-gold">
          <History className="size-[18px]" />
        </span>
        Earlier versions <span className="text-sm font-normal text-muted">{history.length - 1}</span>
      </h2>
      <ol className="divide-y divide-border">
        {history.slice(1).map((t) => (
          <li key={t.id} className="flex items-center gap-3 px-5 py-3 text-sm opacity-80">
            <span className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-background text-xs font-semibold tabular-nums ring-1 ring-border">v{t.version}</span>
            <div className="min-w-0 flex-1">
              <p className="font-medium break-words">{t.title}</p>
              <p className="text-xs text-muted">{formatDateTime(t.createdAt)} · {t.createdByName ?? "As shipped"}</p>
            </div>
          </li>
        ))}
      </ol>
    </section>
  );
}
