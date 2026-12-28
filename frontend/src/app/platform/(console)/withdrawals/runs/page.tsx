import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnless } from "@/components/layout/page-access";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { LinkButton } from "@/components/ui/link-button";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { RUN_STATUS_LABEL, RUN_TONE, WITHDRAWAL_KIND_LABEL } from "@/features/withdrawals/labels";
import { Permission, hasPermission } from "@/lib/permissions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import type { WithdrawalRun } from "@/types/withdrawal";
import { formatDateTime } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Payout runs" };

/** The payout runs for network investors, those waiting for approval first. */
export default async function PayoutRunsPage() {
  const denied = await deniedUnless(Permission.WITHDRAWAL_APPROVE, Permission.WITHDRAWAL_PROCESS);
  if (denied) return denied;
  const session = await requireStaff();
  const runs = await authFetch<WithdrawalRun[]>("/api/v1/admin/withdrawal-runs");
  const waiting = (run: WithdrawalRun) => Number(run.status === "PENDING_APPROVAL");

  return (
    <div className="space-y-6">
      <PageHeader title="Payout runs" description="Payments to network investors. Each run is paid once someone other than who made it approves it."
        actions={hasPermission(session.permissions, Permission.WITHDRAWAL_PROCESS)
          ? <LinkButton href="/platform/platform-config/withdrawals" variant="secondary">Generate payout</LinkButton> : undefined} />
      {runs.length === 0 ? <EmptyState title="No runs yet" description="Runs appear here once a payout is generated." /> : (
        <DataTable columns={["Run", "Made by", "By bank", "In cash", "Status"]}>
          {[...runs].sort((a, b) => waiting(b) - waiting(a)).map((run) => (
            <tr key={run.id} className="hover:bg-background">
              <Cell>
                <Link href={`/platform/withdrawals/runs/${run.id}`} className="card-link font-mono text-gold-text hover:underline">{run.reference}</Link>
                <p className="text-xs text-muted">{run.kind ? WITHDRAWAL_KIND_LABEL[run.kind] : "Returns and referral"} · {formatDateTime(run.runAt)}</p>
              </Cell>
              <Cell>{run.triggeredByName ?? "—"}</Cell>
              <Cell className="tabular-nums">{formatMoney(run.bankTotal)} <span className="text-xs text-muted">· {run.bankInvestors}</span></Cell>
              <Cell className="tabular-nums">{formatMoney(run.cashTotal)} <span className="text-xs text-muted">· {run.cashInvestors}</span></Cell>
              <Cell>{run.status && <StatusBadge tone={RUN_TONE[run.status]}>{RUN_STATUS_LABEL[run.status]}</StatusBadge>}</Cell>
            </tr>
          ))}
        </DataTable>
      )}
    </div>
  );
}
