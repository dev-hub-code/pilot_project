import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Button } from "@/components/ui/button";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { TextField } from "@/components/ui/text-field";
import { DAY_STATUS } from "@/features/admin/cash-labels";
import { authFetch } from "@/lib/server/auth/session";
import type { BranchDays } from "@/types/branch-cash";
import type { Money } from "@/types/plan";
import { formatDate } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Branches by day" };

/** The branches side by side on one day: cash in and out, whether it is closed, and what still waits. */
export default async function BranchDaysPage({ searchParams }: PageProps<"/platform/branch-cash/days">) {
  const denied = await deniedUnlessInMenu("/platform/branch-cash/days");
  if (denied) return denied;
  const { day } = await searchParams;
  const chosen = typeof day === "string" && /^\d{4}-\d{2}-\d{2}$/.test(day) ? `?day=${day}` : "";
  const days = await authFetch<BranchDays>(`/api/v1/admin/branch-cash/days${chosen}`);
  return (
    <div className="space-y-6">
      <PageHeader title="Branches by day" description={`${formatDate(days.day)}. What waits is as things stand now.`} />
      <form className="flex flex-wrap items-end gap-3">
        <div className="w-44"><TextField label="Day" name="day" type="date" defaultValue={days.day} max={days.today} /></div>
        <Button type="submit" variant="secondary">Show</Button>
      </form>
      {days.branches.length === 0 ? <EmptyState title="No branch yet" description="You are not at a branch. Ask Head Office to add you to one." /> : (
        <DataTable columns={["Branch", "Day", "Received", "Paid", "Expenses", "Balance", "To approve", "To hand over", "Unsettled"]}>
          {days.branches.map((b) => (
            <tr key={b.branchId}>
              <Cell>
                <Link href={`/platform/branch-cash/${b.branchId}?day=${days.day}`} className="font-medium text-gold-text hover:underline">{b.branch}</Link>
                {b.state && <span className="block text-xs text-muted">{b.state}</span>}
              </Cell>
              <Cell><StatusBadge tone={DAY_STATUS[b.status].tone}>{DAY_STATUS[b.status].label}</StatusBadge></Cell>
              <Cell className="tabular-nums">{formatMoney(b.received)}</Cell>
              <Cell className="tabular-nums">{formatMoney(b.paid)}</Cell>
              <Cell className="tabular-nums">{formatMoney(b.expenses)}</Cell>
              <Cell className="tabular-nums">{formatMoney(b.balance)}</Cell>
              <Cell className="tabular-nums">{formatMoney(b.toApprove)}</Cell>
              <Cell className="tabular-nums">{formatMoney(b.toDeliver)}</Cell>
              <Cell className="tabular-nums"><Unsettled amount={b.unsettled} /></Cell>
            </tr>
          ))}
          {days.branches.length > 1 && (
            <tr className="bg-gold/5 font-semibold">
              <Cell>All branches</Cell>
              <Cell>{days.branches.filter((b) => b.status === "OPEN").length} not closed</Cell>
              <Cell className="tabular-nums">{formatMoney(days.total.received)}</Cell>
              <Cell className="tabular-nums">{formatMoney(days.total.paid)}</Cell>
              <Cell className="tabular-nums">{formatMoney(days.total.expenses)}</Cell>
              <Cell className="tabular-nums">{formatMoney(days.total.balance)}</Cell>
              <Cell className="tabular-nums">{formatMoney(days.total.toApprove)}</Cell>
              <Cell className="tabular-nums">{formatMoney(days.total.toDeliver)}</Cell>
              <Cell className="tabular-nums"><Unsettled amount={days.total.unsettled} /></Cell>
            </tr>
          )}
        </DataTable>
      )}
    </div>
  );
}

function Unsettled({ amount }: { amount: Money }) {
  return Number(amount.amount) === 0 ? <span className="text-muted">None</span> : <span className="font-semibold text-rose-700 dark:text-rose-400">{formatMoney(amount)}</span>;
}
