import { Eyebrow } from "@/components/brand/eyebrow";
import { Logo } from "@/components/brand/logo";
import type { TermsVersion } from "@/types/terms";
import { formatDate } from "@/utils/format";

/** A public legal text (the terms, the privacy notice) as super admins wrote it, with its version. */
export function LegalPage({ label, version, unavailable }: { label: string; version: TermsVersion | null; unavailable: string }) {
  return (
    <div className="flex flex-1 bg-frame p-2 sm:p-5 lg:p-10">
      <div className="mx-auto w-full max-w-4xl bg-surface px-5 py-10 sm:px-10 lg:px-14 lg:py-14">
        <Logo />
        {version ? (
          <>
            <div className="mt-12 space-y-4">
              <Eyebrow>{label}</Eyebrow>
              <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">{version.title}</h1>
              <p className="text-sm text-muted">Version {version.version} · in force since {formatDate(version.createdAt)}</p>
            </div>
            <article className="mt-10 max-w-3xl space-y-4 text-sm leading-relaxed">
              {blocks(version.body ?? "").map((b, i) => b.heading
                ? <h2 key={i} className="pt-4 text-lg font-semibold tracking-tight">{b.text}</h2>
                : <p key={i} className="whitespace-pre-line text-foreground/90">{b.text}</p>)}
            </article>
          </>
        ) : (
          <p className="mt-12 text-sm text-muted">{unavailable}</p>
        )}
      </div>
    </div>
  );
}

/** A blank line separates paragraphs; a line starting with "# " is a heading (as in the admin editor). */
function blocks(body: string): { heading: boolean; text: string }[] {
  const out: { heading: boolean; text: string }[] = [];
  for (const block of body.replace(/\r\n/g, "\n").split(/\n\s*\n/)) {
    let text = block.trim();
    if (!text) continue;
    if (text.startsWith("# ")) {
      const end = text.indexOf("\n");
      out.push({ heading: true, text: (end < 0 ? text : text.slice(0, end)).slice(2).trim() });
      text = end < 0 ? "" : text.slice(end + 1).trim();
      if (!text) continue;
    }
    out.push({ heading: false, text });
  }
  return out;
}
