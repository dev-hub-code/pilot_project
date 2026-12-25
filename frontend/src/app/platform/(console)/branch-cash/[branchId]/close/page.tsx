import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { deniedUnless } from "@/components/layout/page-access";
import { Card } from "@/components/ui/card";
import { EmptyState } from "@/components/ui/empty-state";
import { Notice } from "@/components/ui/notice";
import { PageHeader } from "@/components/ui/page-header";
import { CASH_KIND } from "@/features/admin/cash-labels";
import { CloseDayForm } from "@/features/admin/closing-forms";
import { Permission } from "@/lib/permissions";
import { authFetch } from "@/lib/server/auth/session";
import { BackendError } from "@/lib/server/backend-client";
import type { CashBook } from "@/types/branch-cash";
import { formatDate } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Close the day" };

/** Counts a branch's cash against its book and closes the day. */
export default async function CloseDayPage({ params }: PageProps<"/platform/branch-cash/[branchId]/close">) {
  const denied = await deniedUnless(Permission.BRANCH_DAY_CLOSE);
  if (denied) return denied;
  const { branchId } = await params;
  const load = (day?: string) => authFetch<CashBook>(`/api/v1/admin/branch-cash/${encodeURIComponent(branchId)}/book${day ? `?day=${day}` : ""}`);
  let book: CashBook;
  try {
    book = await load();
  } catch (error) {
    if (error instanceof BackendError && (error.status === 404 || error.status === 400)) notFound();
    throw error;
  }
  const { closingDay, closingOverdue, closes, unsettled, branch } = book.position;
  const back = <Link href={`/platform/branch-cash/${branchId}`} className="text-sm font-medium text-gold-text hover:underline">← Cash book</Link>;
  if (!closingDay || !closes) {
    return (
      <div className="space-y-6">
        <PageHeader title="Close the day" description={branch} />
        <EmptyState title={closes ? "Today is closed" : "Not your branch"}
          description={closes ? "Cash can be recorded again tomorrow. Head Office can reopen today." : "A branch's own employees close its day."} />
        {back}
      </div>
    );
  }
  if (closingDay !== book.day) book = await load(closingDay);
  return (
    <div className="space-y-6">
      <PageHeader title={`Close ${formatDate(closingDay)}`} description={branch} />
      {closingOverdue && <Notice tone="warning">This day was not closed. No cash can be recorded until it is.</Notice>}
      {!book.position.operates && <Notice>The Branch Manager closes the day. Do it only when they are away; Head Office sees who counted.</Notice>}
      <div className="grid items-start gap-6 lg:grid-cols-2">
        <Card title="The cash book says">
          <dl className="space-y-2 text-sm">
            <Row label="Opening" value={formatMoney(book.opening)} />
            {book.totals.map((t) => <Row key={`${t.kind}-${t.cashIn}`} label={`${CASH_KIND[t.kind]}, ${t.cashIn ? "in" : "out"}`} value={`${t.cashIn ? "+" : "−"} ${formatMoney(t.amount)}`} />)}
            <Row label="Expected cash" value={formatMoney(book.closing)} strong />
            {Number(unsettled.amount) !== 0 && <Row label="Earlier differences, not settled yet" value={formatMoney(unsettled)} />}
          </dl>
        </Card>
        <Card title="Count the cash">
          <CloseDayForm key={`${closingDay}-${book.closing.amount}`} branchId={branchId} day={closingDay} expected={book.closing} carried={unsettled} />
        </Card>
      </div>
      {back}
    </div>
  );
}

function Row({ label, value, strong = false }: { label: string; value: string; strong?: boolean }) {
  return (
    <div className={`flex justify-between gap-4 ${strong ? "border-t border-border pt-2 font-semibold" : ""}`}>
      <dt className={strong ? "" : "text-muted"}>{label}</dt><dd className="tabular-nums">{value}</dd>
    </div>
  );
}
