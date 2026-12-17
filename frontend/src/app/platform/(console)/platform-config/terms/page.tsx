import { deniedUnlessInMenu } from "@/components/layout/page-access";
import type { Metadata } from "next";
import Link from "next/link";
import { CalendarDays, ExternalLink, FileText, UsersRound } from "lucide-react";
import { ConfigPanel, ConfigStat } from "@/features/admin/config-ui";
import { EarlierVersions } from "@/features/admin/earlier-versions";
import { TermsForm } from "@/features/admin/terms-form";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import type { TermsView } from "@/types/terms";
import { formatDateTime } from "@/utils/format";

export const metadata: Metadata = { title: "Terms & conditions" };

export default async function AdminTermsPage() {
  const denied = await deniedUnlessInMenu("/platform/platform-config/terms");
  if (denied) return denied;
  await requireStaff();
  const view = await authFetch<TermsView>("/api/v1/admin/terms");
  const current = view.current;

  return (
    <div className="space-y-6">
      <div className="grid gap-3 sm:grid-cols-3">
        <ConfigStat icon={FileText} label="In force" value={current ? `Version ${current.version}` : "No terms yet"} />
        <ConfigStat icon={CalendarDays} label="Saved" value={current ? formatDateTime(current.createdAt) : "—"}
          hint={current ? current.createdByName ?? "As shipped" : undefined} />
        <ConfigStat icon={UsersRound} label="Accepted by" value={`${view.accepted} account${view.accepted === 1 ? "" : "s"}`} />
      </div>

      <ConfigPanel icon={FileText} title={current ? "Edit the terms" : "Write the terms"}
        description="The terms everyone accepts when they create an account, shown on the public Terms & conditions page. Saving makes a new version; each account keeps the version it accepted."
        actions={<Link href="/terms" target="_blank"
          className="inline-flex items-center gap-1.5 rounded-lg border border-border px-3 py-1.5 text-sm font-medium transition-colors hover:border-gold/50 hover:text-gold-text">
          <ExternalLink aria-hidden="true" className="size-4" /> View page</Link>}>
        {!current && <p className="rounded-xl bg-amber-500/10 px-3 py-2 text-sm text-amber-800 dark:text-amber-200">No one can sign up until the terms have wording.</p>}
        <TermsForm title={current?.title ?? "Terms and Conditions"} body={current?.body ?? ""} />
      </ConfigPanel>

      <EarlierVersions history={view.history} />
    </div>
  );
}
