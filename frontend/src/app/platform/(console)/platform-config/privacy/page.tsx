import type { Metadata } from "next";
import Link from "next/link";
import { CalendarDays, ExternalLink, ShieldCheck, UsersRound } from "lucide-react";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { ConfigPanel, ConfigStat } from "@/features/admin/config-ui";
import { PrivacyNoticeForm } from "@/features/admin/privacy-notice-form";
import { EarlierVersions } from "@/features/admin/earlier-versions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import type { TermsView } from "@/types/terms";
import { formatDateTime } from "@/utils/format";

export const metadata: Metadata = { title: "Privacy notice" };

export default async function AdminPrivacyPage() {
  const denied = await deniedUnlessInMenu("/platform/platform-config/privacy");
  if (denied) return denied;
  await requireStaff();
  const view = await authFetch<TermsView>("/api/v1/admin/privacy-notice");
  const current = view.current;

  return (
    <div className="space-y-6">
      <div className="grid gap-3 sm:grid-cols-3">
        <ConfigStat icon={ShieldCheck} label="In force" value={current ? `Version ${current.version}` : "Not published"} />
        <ConfigStat icon={CalendarDays} label="Published" value={current ? formatDateTime(current.createdAt) : "—"}
          hint={current?.createdByName ?? undefined} />
        <ConfigStat icon={UsersRound} label="Agreed by" value={`${view.accepted} account${view.accepted === 1 ? "" : "s"}`} />
      </div>

      <ConfigPanel icon={ShieldCheck} title={current ? "Edit the privacy notice" : "Write the privacy notice"}
        description="What personal data SeaLease collects, why, and people's rights. Publishing makes a new version: new accounts and enquiries must agree to it, and existing investors are asked when they next sign in."
        actions={current && <Link href="/privacy" target="_blank"
          className="inline-flex items-center gap-1.5 rounded-lg border border-border px-3 py-1.5 text-sm font-medium transition-colors hover:border-gold/50 hover:text-gold-text">
          <ExternalLink aria-hidden="true" className="size-4" /> View page</Link>}>
        {!current && <p className="rounded-xl bg-amber-500/10 px-3 py-2 text-sm text-amber-800 dark:text-amber-200">
          Nothing is published, so no one is asked to agree yet. Have a lawyer approve the wording first.</p>}
        <PrivacyNoticeForm title={current?.title ?? "Privacy Notice"} body={current?.body ?? ""} />
      </ConfigPanel>

      <EarlierVersions history={view.history} />
    </div>
  );
}
