import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Card } from "@/components/ui/card";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { Pagination } from "@/components/ui/pagination";
import { FollowUpItem } from "@/features/admin/follow-up-item";
import { authFetch } from "@/lib/server/auth/session";
import type { PageResponse } from "@/types/api";
import type { FollowUp } from "@/types/investor-care";

export const metadata: Metadata = { title: "Follow-ups" };

const VIEWS = [["DUE", "Due", "Nothing is due."], ["UPCOMING", "Upcoming", "Nothing is planned."], ["DONE", "Done", "Nothing is finished yet."]] as const;

/** What was agreed to do with investors, by day. New ones are added on the investor's page. */
export default async function FollowUpsPage({ searchParams }: PageProps<"/platform/follow-ups">) {
  const denied = await deniedUnlessInMenu("/platform/follow-ups");
  if (denied) return denied;
  const params = await searchParams;
  const page = Math.max(0, Number.parseInt(String(params.page ?? "0"), 10) || 0);
  const [view, , empty] = VIEWS.find(([v]) => v === params.view) ?? VIEWS[0];
  const mine = params.mine === "true";
  const followUps = await authFetch<PageResponse<FollowUp>>(`/api/v1/admin/follow-ups?view=${view}&mine=${mine}&page=${page}`);
  const link = (v: string, m: boolean) => `/platform/follow-ups?view=${v}${m ? "&mine=true" : ""}`;
  const tab = (on: boolean) => `inline-flex min-h-9 items-center rounded-lg px-3 font-medium transition-colors ${on
    ? "bg-ink text-on-ink shadow-sm dark:bg-gold dark:text-on-gold" : "text-muted hover:bg-background hover:text-foreground"}`;
  const group = "inline-flex flex-wrap gap-1 rounded-xl border border-border bg-surface p-1 text-sm shadow-sm";
  return (
    <div className="space-y-6">
      <PageHeader title="Follow-ups" description="What to do next with your investors. Add one on the investor's page." />
      <div className="flex flex-wrap gap-3">
        <nav aria-label="When" className={group}>
          {VIEWS.map(([v, label]) => <Link key={v} href={link(v, mine)} aria-current={v === view ? "page" : undefined} className={tab(v === view)}>{label}</Link>)}
        </nav>
        <nav aria-label="Whose" className={group}>
          {([[false, "Everyone's"], [true, "Mine"]] as const).map(([m, label]) => (
            <Link key={label} href={link(view, m)} aria-current={m === mine ? "page" : undefined} className={tab(m === mine)}>{label}</Link>
          ))}
        </nav>
      </div>
      {followUps.content.length === 0 ? <EmptyState title={empty} /> : (
        <Card><ul className="divide-y divide-border">{followUps.content.map((f) => <FollowUpItem key={f.id} followUp={f} showInvestor />)}</ul></Card>
      )}
      <Pagination page={followUps} basePath="/platform/follow-ups" params={{ view, mine: mine ? "true" : undefined }} />
    </div>
  );
}
