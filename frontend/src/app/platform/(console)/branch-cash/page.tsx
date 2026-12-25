import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { authFetch } from "@/lib/server/auth/session";
import type { CashPosition } from "@/types/branch-cash";
import { formatDate } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Branch cash" };

/** The cash each branch holds now. Someone with one branch goes straight to its book. */
export default async function BranchCashPage() {
  const denied = await deniedUnlessInMenu("/platform/branch-cash");
  if (denied) return denied;
  const positions = await authFetch<CashPosition[]>("/api/v1/admin/branch-cash");
  const [only, another] = positions;
  if (only && !another) redirect(`/platform/branch-cash/${only.branchId}`);
  return (
    <div className="space-y-6">
      <PageHeader title="Branch cash" description="Free cash is what a branch holds, less what is approved to leave, what it owes investors and what was counted as missing." />
      {positions.length === 0 ? <EmptyState title="No branch yet" description="You are not at a branch. Ask Head Office to add you to one." /> : (
        <DataTable columns={["Branch", "Holds", "Reserved", "Owed", "Free", "Arriving", "Limit", "Movements", "Day"]}>
          {positions.map((p) => (
            <tr key={p.branchId}>
              <Cell><Link href={`/platform/branch-cash/${p.branchId}`} className="font-medium text-gold-text hover:underline">{p.branch}</Link>{!p.active && <span className="text-muted"> (inactive)</span>}{p.stranded > 0 && <Link href={`/platform/branch-cash/desk?branch=${p.branchId}`} className="ml-2"><StatusBadge tone="danger">{`${p.stranded} to move`}</StatusBadge></Link>}</Cell>
              <Cell className="tabular-nums">{formatMoney(p.onHand)}</Cell>
              <Cell className="tabular-nums">{formatMoney(p.reserved)}</Cell>
              <Cell className="tabular-nums">{formatMoney(p.owed)}</Cell>
              <Cell className="font-medium tabular-nums">{formatMoney(p.free)}{Number(p.free.amount) < 0 && <span className="ml-2"><StatusBadge tone="danger">Short</StatusBadge></span>}</Cell>
              <Cell className="tabular-nums">{formatMoney(p.arriving)}</Cell>
              <Cell className="tabular-nums">
                {p.limit ? formatMoney(p.limit) : <span className="text-muted">Not set</span>}
                {p.overLimit && <span className="ml-2"><StatusBadge tone="danger">Over</StatusBadge></span>}
              </Cell>
              <Cell>{p.openMovements > 0 ? <Link href={`/platform/branch-cash/movements?branch=${p.branchId}`} className="text-gold-text hover:underline">{p.openMovements}</Link> : "0"}</Cell>
              <Cell>{p.closingOverdue ? <StatusBadge tone="danger">{`${formatDate(p.closingDay!)} not closed`}</StatusBadge> : p.closingDay ? "Open" : <StatusBadge tone="success">Closed</StatusBadge>}</Cell>
            </tr>
          ))}
        </DataTable>
      )}
    </div>
  );
}
