import { StatusBadge } from "@/components/ui/status-badge";
import type { CashBankAccount, CashMovement, CashStep } from "@/types/branch-cash";
import { formatDateTime, humanize } from "@/utils/format";
import { formatMoney } from "@/utils/money";
import { CashStepForm } from "./cash-forms";
import { CASH_KIND, CASH_STATUS } from "./cash-labels";

/** One movement of cash: where it goes, who did what, and what the viewer can do now. */
export function CashMovementCard({ movement: m, bankAccounts, headOfficeId }: {
  movement: CashMovement; bankAccounts: CashBankAccount[]; headOfficeId?: string;
}) {
  const status = CASH_STATUS[m.status];
  const route = m.kind === "ADJUSTMENT" ? (m.to ? `${m.to}: cash added` : `${m.from}: cash removed`)
    : m.kind === "EXPENSE" ? `${m.from} · ${humanize(m.category ?? "OTHER")}`
    : `${m.from ?? "Source not chosen yet"} → ${m.to}`;
  const steps: [string, CashStep | null, string | null][] = [
    ["Asked", m.kind === "BANK_DEPOSIT" ? null : m.requested, null],
    [m.status === "REJECTED" ? "Rejected" : "Approved", m.decided, null],
    [m.kind === "EXPENSE" ? "Paid" : m.kind === "BANK_DEPOSIT" ? "Deposited" : "Sent", m.sent, m.sentReference && `No. ${m.sentReference}`],
    [m.kind === "BANK_DEPOSIT" ? "Checked" : "Counted", m.counted, m.countedAmount && formatMoney(m.countedAmount)],
    ["Settled", m.resolved, m.arrived && `${formatMoney(m.arrived)} arrived`],
  ];
  return (
    <li className="rounded-2xl border border-border bg-surface p-5 shadow-sm">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="font-semibold">{CASH_KIND[m.kind]} <span className="font-mono text-xs font-normal text-muted">{m.reference}</span></p>
          <p className="text-sm text-muted">{route}</p>
        </div>
        <div className="text-right">
          <p className="text-lg font-semibold tabular-nums">{formatMoney(m.amount)}</p>
          <StatusBadge tone={status.tone}>{status.label}</StatusBadge>
        </div>
      </div>
      <p className="mt-2 text-sm break-words">{m.reason}</p>
      <ul className="mt-3 space-y-1 text-xs text-muted">
        {steps.map(([label, step, extra]) => step && (
          <li key={label} className="break-words">
            <span className="font-medium text-foreground">{label}</span> by {step.by}, {formatDateTime(step.at)}
            {extra && ` · ${extra}`}{step.note && ` · “${step.note}”`}
          </li>
        ))}
      </ul>
      {m.can.length > 0 && (
        <div className="mt-3 flex flex-col gap-1 border-t border-border pt-3">
          {m.can.map((step) => <CashStepForm key={step} movement={m} step={step} bankAccounts={bankAccounts}
            forHeadOffice={m.toBranchId !== null && m.toBranchId === headOfficeId} />)}
        </div>
      )}
    </li>
  );
}
