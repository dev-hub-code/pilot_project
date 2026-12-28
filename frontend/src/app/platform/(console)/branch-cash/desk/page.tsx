import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnless } from "@/components/layout/page-access";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { Notice } from "@/components/ui/notice";
import { PageHeader } from "@/components/ui/page-header";
import { Pagination } from "@/components/ui/pagination";
import { CashDeskForm, MoveCashForm } from "@/features/admin/cash-forms";
import { CASH_KIND, IDENTITY_LABEL } from "@/features/admin/cash-labels";
import { Permission } from "@/lib/permissions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import type { PageResponse } from "@/types/api";
import type { CashPosition, DeskItem, DeskKind, DeskRecord } from "@/types/branch-cash";
import { formatDate, formatDateTime } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Cash desk" };

const SECTIONS: { kind: DeskKind; title: string; from: string }[] = [
  { kind: "INVESTOR_IN", title: "To receive", from: "Order" },
  { kind: "INVESTOR_OUT", title: "To pay", from: "" },
  { kind: "INVESTOR_REFUND", title: "To hand back", from: "Taken on receipt" },
];

/** Where a branch takes its investors' cash, pays approved withdrawals and hands refused cash back. */
export default async function CashDeskPage({ searchParams }: PageProps<"/platform/branch-cash/desk">) {
  const denied = await deniedUnless(Permission.BRANCH_CASH_VIEW);
  if (denied) return denied;
  const mayMove = (await requireStaff()).permissions.includes(Permission.BRANCH_CASH_APPROVE);
  const params = await searchParams;
  const text = (value: unknown) => (typeof value === "string" ? value.trim().slice(0, 100) : "");
  const q = text(params.q);
  const page = Math.max(0, Number.parseInt(text(params.page) || "0", 10) || 0);
  const positions = await authFetch<CashPosition[]>("/api/v1/admin/branch-cash");
  const own = positions.filter((p) => p.serves);
  const branch = positions.find((p) => p.branchId === params.branch) ?? own[0] ?? positions[0];
  if (!branch) {
    return (
      <div className="space-y-6">
        <PageHeader title="Cash desk" />
        <EmptyState title="No branch yet" description="You are not at a branch. Ask Head Office to add you to one." />
      </div>
    );
  }
  const api = `/api/v1/admin/branch-cash/${encodeURIComponent(branch.branchId)}/desk`;
  const [items, records] = await Promise.all([
    authFetch<DeskItem[]>(`${api}${q ? `?q=${encodeURIComponent(q)}` : ""}`),
    authFetch<PageResponse<DeskRecord>>(`${api}/records?page=${page}&size=25`),
  ]);
  const done = records.content.find((r) => r.reference === params.done);
  const off = !branch.collections && !branch.payouts;
  /** The branches that do this. Head Office can always: with its own desk off, finance records it at the office. */
  const targets = (kind: DeskKind) => positions
    .filter((p) => {
      const does = p.active && (kind === "INVESTOR_IN" ? p.collections : p.payouts);
      return p === branch ? p.headOffice && !does : p.headOffice || does;
    })
    .map((p) => ({ value: p.branchId, label: p === branch ? `${p.branch}, recorded by finance` : p.branch }));
  return (
    <div className="space-y-6">
      <PageHeader title="Cash desk" description={`${branch.branch}. ${formatMoney(branch.onHand)} in the cash book.`} />
      {own.length > 1 && (
        <nav aria-label="Branch" className="flex flex-wrap gap-2 text-sm">
          {own.map((p) => (
            <Link key={p.branchId} href={`/platform/branch-cash/desk?branch=${p.branchId}`} aria-current={p === branch ? "page" : undefined}
              className={`inline-flex min-h-9 items-center rounded-lg border px-3 font-medium ${p === branch ? "border-gold bg-gold/10 text-gold-text" : "border-border bg-surface hover:bg-background"}`}>
              {p.branch}
            </Link>
          ))}
        </nav>
      )}
      {done && (
        <Notice>
          {CASH_KIND[done.kind]}: {formatMoney(done.amount)}, {done.investor}.{" "}
          <a href={`/platform/branch-cash/desk/${done.id}/receipt`} className="font-medium underline">Print receipt {done.reference}</a>
        </Notice>
      )}
      {params.moved === "1" && <Notice>Moved. Tell the investor which branch to go to.</Notice>}
      {branch.stranded > 0 && <Notice tone="warning">{branch.stranded === 1 ? "1 payment or withdrawal is" : `${branch.stranded} payments or withdrawals are`} stuck here: this branch no longer handles that cash.{" "}
        {mayMove ? "Move each to another branch below." : "Head Office must move them to another branch."}</Notice>}
      {branch.closingOverdue && <Notice tone="warning">{formatDate(branch.closingDay!)} is not closed. It must be closed before any cash is recorded.{" "}
        {branch.closes && <Link href={`/platform/branch-cash/${branch.branchId}/close`} className="font-medium underline">Count and close it</Link>}</Notice>}
      {!branch.closingDay && <Notice tone="warning">Today is closed. No more cash can be recorded today.</Notice>}
      {off && branch.stranded === 0 && <Notice>Head Office has not switched on investors&apos; cash for this branch.</Notice>}
      {(!off || items.length > 0) && <>
        <form action="/platform/branch-cash/desk" role="search" className="flex w-full items-center gap-2 rounded-xl border border-border bg-surface p-1 shadow-sm focus-within:border-gold sm:max-w-md">
          <input type="hidden" name="branch" value={branch.branchId} />
          <input name="q" type="search" defaultValue={q} placeholder="Reference, investor ID or name" aria-label="Search by reference, investor ID or name"
            className="h-9 min-w-0 flex-1 bg-transparent px-3 text-sm outline-none" />
          <button type="submit" className="h-9 rounded-lg bg-gold px-4 text-sm font-semibold text-on-gold transition-colors hover:bg-gold-hover">Search</button>
        </form>
        {items.length === 0 && <EmptyState title={q ? "Nothing matches" : "Nobody is waiting"}
          description={q ? "Check the reference, investor ID or name." : "Cash payments, approved cash withdrawals and refunds appear here."} />}
        {SECTIONS.map(({ kind, title, from }) => {
          const rows = items.filter((i) => i.kind === kind);
          return rows.length > 0 && (
            <section key={kind} aria-labelledby={kind} className="space-y-3">
              <h2 id={kind} className="text-lg font-semibold">{title} <span className="font-normal text-muted">({rows.length})</span></h2>
              <ul className="grid gap-4 lg:grid-cols-2">
                {rows.map((i) => (
                  <li key={i.id} className="rounded-2xl border border-border bg-surface p-5 shadow-sm">
                    <div className="flex flex-wrap items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="font-semibold break-words">{i.investor} <span className="font-mono text-xs font-normal text-muted">{i.investorCode}</span></p>
                        <p className="text-sm break-all text-muted"><span className="font-mono">{i.reference}</span></p>
                        <p className="text-xs text-muted">{i.document && from ? `${from} ${i.document} · ` : ""}since {formatDateTime(i.since)}</p>
                      </div>
                      <p className="text-lg font-semibold tabular-nums">{formatMoney(i.amount)}</p>
                    </div>
                    {(i.blocked || branch.serves || mayMove) && (
                      <div className="mt-3 border-t border-border pt-3">
                        {i.blocked ? <p className="text-sm text-amber-800 dark:text-amber-200">{i.blocked}</p> : branch.serves && <CashDeskForm branchId={branch.branchId} item={i} />}
                        {mayMove && kind !== "INVESTOR_REFUND" && <MoveCashForm branchId={branch.branchId} item={i} targets={targets(kind)} />}
                      </div>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          );
        })}
      </>}
      {records.totalElements > 0 && (
        <section aria-labelledby="records" className="space-y-3">
          <h2 id="records" className="text-lg font-semibold">Recorded</h2>
          <DataTable columns={["When", "What", "Investor", "Amount", "Receipt"]}>
            {records.content.map((r) => (
              <tr key={r.id}>
                <Cell className="text-muted">{formatDateTime(r.at)}<span className="block text-xs">{r.by}</span></Cell>
                <Cell wrap>{CASH_KIND[r.kind]}<span className="block text-xs text-muted">{r.document}{r.identity && ` · ${IDENTITY_LABEL[r.identity]}`}{r.note && ` · “${r.note}”`}</span></Cell>
                <Cell>{r.investor}<span className="block font-mono text-xs text-muted">{r.investorCode}</span></Cell>
                <Cell className="font-medium tabular-nums">{formatMoney(r.amount)}</Cell>
                <Cell><a href={`/platform/branch-cash/desk/${r.id}/receipt`} className="inline-flex min-h-9 items-center font-mono text-gold-text hover:underline">{r.reference}</a></Cell>
              </tr>
            ))}
          </DataTable>
          <Pagination page={records} basePath="/platform/branch-cash/desk" params={{ branch: branch.branchId, q: q || undefined }} />
        </section>
      )}
    </div>
  );
}
