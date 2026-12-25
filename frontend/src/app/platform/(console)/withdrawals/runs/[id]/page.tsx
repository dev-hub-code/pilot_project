import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { deniedUnless } from "@/components/layout/page-access";
import { Card } from "@/components/ui/card";
import { Cell, DataTable } from "@/components/ui/data-table";
import { Notice } from "@/components/ui/notice";
import { StatusBadge } from "@/components/ui/status-badge";
import { ConfirmForm, ReasonForm } from "@/features/admin/decision-forms";
import { approveRunAction, rejectRunAction } from "@/features/admin/withdrawal-actions";
import { EARNINGS_BALANCE_LABEL } from "@/features/earnings/labels";
import {
  PAYOUT_METHOD_LABEL, RUN_STATUS_LABEL, RUN_TONE, WITHDRAWAL_KIND_LABEL, WITHDRAWAL_STATUS_LABEL, WITHDRAWAL_TONE,
} from "@/features/withdrawals/labels";
import { Permission, hasPermission } from "@/lib/permissions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import { BackendError } from "@/lib/server/backend-client";
import { isUuid } from "@/lib/server/routes/document-proxy";
import type { WithdrawalRunDetail } from "@/types/withdrawal";
import { formatDateTime } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Payout run" };

/** One payout run: who it pays and how much, for whoever approves it. */
export default async function PayoutRunPage({ params }: PageProps<"/platform/withdrawals/runs/[id]">) {
  const denied = await deniedUnless(Permission.WITHDRAWAL_APPROVE, Permission.WITHDRAWAL_PROCESS);
  if (denied) return denied;
  const { id } = await params;
  if (!isUuid(id)) notFound();
  const session = await requireStaff();
  let detail: WithdrawalRunDetail;
  try {
    detail = await authFetch<WithdrawalRunDetail>(`/api/v1/admin/withdrawal-runs/${id}`);
  } catch (error) {
    if (error instanceof BackendError && error.status === 404) notFound();
    throw error;
  }
  const { run, withdrawals } = detail;
  const pending = run.status === "PENDING_APPROVAL";
  const mine = run.triggeredBy === session.userId;
  const canApprove = pending && !mine && hasPermission(session.permissions, Permission.WITHDRAWAL_APPROVE);
  const canReject = pending && !mine && hasPermission(session.permissions, Permission.WITHDRAWAL_REJECT);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="space-y-1">
          <Link href="/platform/withdrawals/runs" className="text-sm text-muted hover:underline">Payout runs</Link>
          <h1 className="text-3xl font-semibold tracking-tight"><span className="font-mono">{run.reference}</span></h1>
          <p className="text-sm text-muted">
            {run.kind ? WITHDRAWAL_KIND_LABEL[run.kind] : "Returns and referral"} · made by {run.triggeredByName ?? "—"} · {formatDateTime(run.runAt)}
          </p>
        </div>
        {run.status && <StatusBadge tone={RUN_TONE[run.status]}>{RUN_STATUS_LABEL[run.status]}</StatusBadge>}
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <Total label="By bank" total={formatMoney(run.bankTotal)} investors={run.bankInvestors} batchId={run.bankBatchId} reference={run.bankBatchReference} />
        <Total label="In cash" total={formatMoney(run.cashTotal)} investors={run.cashInvestors} batchId={run.cashBatchId} reference={run.cashBatchReference} />
      </div>

      {run.decidedAt && (
        <Notice tone={run.status === "REJECTED" ? "warning" : "success"}>
          {run.status === "REJECTED" ? "Rejected" : "Approved"} by {run.decidedByName} · {formatDateTime(run.decidedAt)}
          {run.decisionReason ? `: ${run.decisionReason}. The money is back in the investors' wallets.` : ". Finance can pay it."}
        </Notice>
      )}
      {pending && mine && <Notice tone="warning">You made this run, so someone else must approve it.</Notice>}
      {pending && !mine && !canApprove && <Notice tone="warning">This run is waiting for approval. Nothing is paid before that.</Notice>}

      {(canApprove || canReject) && (
        <Card title="Your decision" description="Check who is paid below. Whoever approves the run can't pay it.">
          <div className="grid gap-6 md:grid-cols-2">
            {canApprove && (
              <div className="space-y-2">
                <p className="text-sm text-muted">Finance can pay these withdrawals once you approve.</p>
                <ConfirmForm action={approveRunAction.bind(null, id)} submitLabel="Approve run"
                  confirm={`Approve ${run.reference}? ${formatMoney(run.bankTotal)} by bank and ${formatMoney(run.cashTotal)} in cash.`} />
              </div>
            )}
            {canReject && (
              <ReasonForm action={rejectRunAction.bind(null, id)} label="Reason (investors see it on their withdrawal)" submitLabel="Reject run"
                confirm={`Reject ${run.reference}? Every amount goes back to its wallet.`} />
            )}
          </div>
        </Card>
      )}

      {withdrawals.length > 0 && (
        <DataTable columns={["Withdrawal", "Investor", "Amount", "Paid by", "Status"]}>
          {withdrawals.map((w) => (
            <tr key={w.id}>
              <Cell><Link href={`/platform/withdrawals/${w.id}`} className="font-mono text-gold-text hover:underline">{w.reference}</Link></Cell>
              <Cell>
                <p className="font-medium">{w.investorName || "—"}</p>
                <p className="font-mono text-xs text-muted">{w.investorCode}</p>
              </Cell>
              <Cell className="tabular-nums">
                <p className="font-semibold">{formatMoney(w.amount)}</p>
                <p className="text-xs text-muted">{EARNINGS_BALANCE_LABEL[w.balance]}</p>
              </Cell>
              <Cell>{w.payoutMethod === "OFFICE_CASH" ? PAYOUT_METHOD_LABEL[w.payoutMethod] : `${w.bankName ?? ""} ${w.bankAccountMasked ?? ""}`}</Cell>
              <Cell><StatusBadge tone={WITHDRAWAL_TONE[w.status]}>{WITHDRAWAL_STATUS_LABEL[w.status]}</StatusBadge></Cell>
            </tr>
          ))}
        </DataTable>
      )}
    </div>
  );
}

function Total({ label, total, investors, batchId, reference }: {
  label: string; total: string; investors: number; batchId: string | null; reference: string | null;
}) {
  return (
    <div className="rounded-2xl border border-border bg-surface p-5 shadow-sm">
      <p className="text-sm text-muted">{label}</p>
      <p className="font-display text-2xl font-semibold tabular-nums">{total}</p>
      <p className="text-xs text-muted">
        {investors} investor{investors === 1 ? "" : "s"}
        {batchId && <> · <Link href={`/platform/withdrawals/batches/${batchId}`} className="font-mono text-gold-text hover:underline">{reference}</Link></>}
      </p>
    </div>
  );
}
