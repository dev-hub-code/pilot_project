import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { Pagination } from "@/components/ui/pagination";
import { authFetch } from "@/lib/server/auth/session";
import type { PageResponse } from "@/types/api";
import type { Maturity } from "@/types/investor-care";
import { formatDate } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Maturities" };

const PERIODS = [["30", "30 days"], ["90", "90 days"], ["180", "6 months"], ["365", "1 year"]] as const;

/** Investments whose lease ends soon, soonest first. */
export default async function MaturitiesPage({ searchParams }: PageProps<"/platform/maturities">) {
  const denied = await deniedUnlessInMenu("/platform/maturities");
  if (denied) return denied;
  const params = await searchParams;
  const page = Math.max(0, Number.parseInt(String(params.page ?? "0"), 10) || 0);
  const [days, label] = PERIODS.find(([d]) => d === params.days) ?? PERIODS[1];
  const list = await authFetch<PageResponse<Maturity>>(`/api/v1/admin/maturities?days=${days}&page=${page}`);
  return (
    <div className="space-y-6">
      <PageHeader title="Maturities" description={`Investments that end within ${label}, soonest first: a good time to talk to the investor.`} />
      <nav aria-label="Ending within" className="inline-flex flex-wrap gap-1 rounded-xl border border-border bg-surface p-1 text-sm shadow-sm">
        {PERIODS.map(([d, name]) => (
          <Link key={d} href={`/platform/maturities?days=${d}`} aria-current={d === days ? "page" : undefined}
            className={`inline-flex min-h-9 items-center rounded-lg px-3 font-medium transition-colors ${d === days
              ? "bg-ink text-on-ink shadow-sm dark:bg-gold dark:text-on-gold" : "text-muted hover:bg-background hover:text-foreground"}`}>{name}</Link>
        ))}
      </nav>
      {list.content.length === 0 ? <EmptyState title={`Nothing ends within ${label}`} /> : (
        <DataTable columns={["Investor", "Branch", "Plan", "Invested", "Ends"]}>
          {list.content.map((m) => (
            <tr key={m.holdingId}>
              <Cell>
                <Link href={`/platform/users/${m.investorId}`} className="inline-flex min-h-6 items-center font-medium text-gold-text hover:underline">{m.investor}</Link>
                <span className="block font-mono text-xs text-muted">{m.userCode}</span>
              </Cell>
              <Cell>{m.branch ?? "—"}</Cell>
              <Cell wrap>{m.plan}</Cell>
              <Cell className="tabular-nums">{formatMoney(m.amount)}</Cell>
              <Cell>{formatDate(m.endsOn)}</Cell>
            </tr>
          ))}
        </DataTable>
      )}
      <Pagination page={list} basePath="/platform/maturities" params={{ days }} />
    </div>
  );
}
