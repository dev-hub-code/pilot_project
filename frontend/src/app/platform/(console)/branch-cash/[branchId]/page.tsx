import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { deniedUnless } from "@/components/layout/page-access";
import { Card } from "@/components/ui/card";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { Notice } from "@/components/ui/notice";
import { PageHeader } from "@/components/ui/page-header";
import { StatGrid } from "@/components/ui/stat-grid";
import { CashRequestForm, CashSettingsForm } from "@/features/admin/cash-forms";
import { CASH_KIND } from "@/features/admin/cash-labels";
import { Permission } from "@/lib/permissions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import { BackendError } from "@/lib/server/backend-client";
import type { CashBankAccount, CashBook } from "@/types/branch-cash";
import { formatDate, formatDateTime } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Cash book" };

/** The day before or after a YYYY-MM-DD day. */
function shift(day: string, by: number): string {
  const date = new Date(`${day}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + by);
  return date.toISOString().slice(0, 10);
}

/** One branch's cash now, and its book for a day. */
export default async function CashBookPage({ params, searchParams }: PageProps<"/platform/branch-cash/[branchId]">) {
  const denied = await deniedUnless(Permission.BRANCH_CASH_VIEW);
  if (denied) return denied;
  const session = await requireStaff();
  const { branchId } = await params;
  const { day } = await searchParams;
  const chosen = typeof day === "string" && /^\d{4}-\d{2}-\d{2}$/.test(day) ? `?day=${day}` : "";
  const path = `/platform/branch-cash/${branchId}`;
  let book: CashBook;
  try {
    book = await authFetch<CashBook>(`/api/v1/admin/branch-cash/${encodeURIComponent(branchId)}/book${chosen}`);
  } catch (error) {
    if (error instanceof BackendError && (error.status === 404 || error.status === 400)) notFound();
    throw error;
  }
  const p = book.position;
  const [bankAccounts, destinations] = p.operates ? await Promise.all([
    authFetch<CashBankAccount[]>("/api/v1/admin/branch-cash/bank-accounts"),
    authFetch<{ id: string; name: string }[]>("/api/v1/admin/branch-cash/destinations"),
  ]) : [[], []];
  const mayChangeSettings = session.permissions.includes(Permission.BRANCH_CASH_APPROVE);
  const isToday = book.day === book.today;
  const dayLink = "inline-flex min-h-9 items-center rounded-lg border border-border bg-surface px-3 text-sm font-medium hover:bg-background";
  return (
    <div className="space-y-6">
      <PageHeader title={`${p.branch} cash`} description={p.limit ? `May hold up to ${formatMoney(p.limit)}.` : "No cash limit is set, so no cash can be sent here yet."} />
      {p.overLimit && <Notice tone="warning">This branch holds more than its limit. Deposit the extra cash in the bank.</Notice>}
      {Number(p.free.amount) < 0 && <Notice tone="warning">This branch has less cash than it must pay out. Ask Head Office for cash.</Notice>}
      {p.closingOverdue && <Notice tone="warning">{formatDate(p.closingDay!)} is not closed. No cash can be recorded until it is.</Notice>}
      {!p.closingDay && <Notice>Today is closed. Cash can be recorded again tomorrow, or when Head Office reopens it.</Notice>}
      {Number(p.unsettled.amount) !== 0 && <Notice tone="warning">Counted differences not settled yet: {formatMoney(p.unsettled)}.{Number(p.unsettled.amount) < 0 && " The missing cash cannot be used until Head Office settles it."}</Notice>}
      {p.stranded > 0 && <Notice tone="warning">{p.stranded === 1 ? "1 payment or withdrawal is" : `${p.stranded} payments or withdrawals are`} stuck here: the branch no longer handles that cash.{" "}
        <Link href={`/platform/branch-cash/desk?branch=${p.branchId}`} className="font-medium underline">{mayChangeSettings ? "Move them to another branch" : "See them"}</Link></Notice>}
      <StatGrid label="Cash now" stats={[
        { label: "Free to use", value: formatMoney(p.free) },
        { label: "Holds", value: formatMoney(p.onHand), note: Number(p.reserved.amount) > 0 ? `${formatMoney(p.reserved)} approved to leave` : undefined },
        { label: "Owed to investors", value: formatMoney(p.owed), note: "Approved, not collected yet" },
        { label: "Arriving", value: formatMoney(p.arriving), note: "Approved or on its way" },
      ]} />
      <p className="flex flex-wrap gap-x-6 gap-y-2 text-sm">
        {p.closes && p.closingDay && <Link href={`${path}/close`} className="font-medium text-gold-text hover:underline">Close {p.closingOverdue ? formatDate(p.closingDay) : "the day"} →</Link>}
        <Link href={`/platform/branch-cash/closings?view=all&branch=${p.branchId}`} className="font-medium text-gold-text hover:underline">Daily closings →</Link>
        {(p.collections || p.payouts || p.stranded > 0 || p.headOffice || Number(p.owed.amount) > 0) && <Link href={`/platform/branch-cash/desk?branch=${p.branchId}`} className="font-medium text-gold-text hover:underline">Cash desk →</Link>}
        <Link href={`/platform/branch-cash/movements?branch=${p.branchId}`} className="font-medium text-gold-text hover:underline">
          {p.openMovements === 0 ? "Cash movements" : `${p.openMovements} open cash ${p.openMovements === 1 ? "movement" : "movements"}`} →
        </Link>
      </p>
      <div className={p.operates || mayChangeSettings ? "grid items-start gap-6 xl:grid-cols-[minmax(0,1fr)_340px]" : ""}>
        <section aria-labelledby="book" className="min-w-0 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 id="book" className="text-lg font-semibold">Cash book, {isToday ? "today" : formatDate(book.day)}</h2>
            <nav aria-label="Day" className="flex flex-wrap items-center gap-2">
              <Link href={`${path}?day=${shift(book.day, -1)}`} className={dayLink}>Day before</Link>
              {!isToday && <Link href={`${path}?day=${shift(book.day, 1)}`} className={dayLink}>Day after</Link>}
              {!isToday && <Link href={path} className={dayLink}>Today</Link>}
            </nav>
          </div>
          <dl className="grid grid-cols-2 gap-3 rounded-2xl border border-border bg-surface p-4 text-sm shadow-sm sm:grid-cols-4">
            {([["Opening", book.opening], ["In", book.cashIn], ["Out", book.cashOut], [isToday ? "Balance now" : "Closing", book.closing]] as const).map(([label, amount]) => (
              <div key={label}><dt className="text-muted">{label}</dt><dd className="font-semibold tabular-nums">{formatMoney(amount)}</dd></div>
            ))}
          </dl>
          {book.lines.length === 0 ? <EmptyState title="No cash moved on this day" /> : <>
            <DataTable columns={["Time", "Particulars", "In", "Out", "Balance"]}>
              {book.lines.map((l) => (
                <tr key={l.id}>
                  <Cell className="text-muted">{formatDateTime(l.at).split(", ").pop()}</Cell>
                  <Cell wrap><span className="font-medium">{CASH_KIND[l.kind]}</span> <span className="font-mono text-xs text-muted">{l.reference}</span><span className="block text-xs text-muted">{l.particulars} · {l.by}</span></Cell>
                  <Cell className="tabular-nums">{l.cashIn ? formatMoney(l.amount) : "—"}</Cell>
                  <Cell className="tabular-nums">{l.cashIn ? "—" : formatMoney(l.amount)}</Cell>
                  <Cell className="font-medium tabular-nums">{formatMoney(l.balance)}</Cell>
                </tr>
              ))}
            </DataTable>
            <ul aria-label="Totals" className="flex flex-wrap gap-x-5 gap-y-1 text-sm text-muted">
              {book.totals.map((t) => <li key={`${t.kind}-${t.cashIn}`}>{CASH_KIND[t.kind]} {t.cashIn ? "in" : "out"}: <span className="tabular-nums text-foreground">{formatMoney(t.amount)}</span></li>)}
            </ul>
          </>}
        </section>
        {(p.operates || mayChangeSettings) && (
          <div className="space-y-6">
            {p.operates && <Card title="New">
              <CashRequestForm branchId={p.branchId} headOffice={p.headOffice} idempotencyKey={crypto.randomUUID()} bankAccounts={bankAccounts}
                otherBranches={destinations.filter((b) => b.id !== p.branchId)} />
            </Card>}
            {mayChangeSettings && <Card title="Settings"><CashSettingsForm position={p} /></Card>}
          </div>
        )}
      </div>
    </div>
  );
}
