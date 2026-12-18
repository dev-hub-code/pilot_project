import { LogOut } from "lucide-react";
import { Notice } from "@/components/ui/notice";
import { StatusBadge } from "@/components/ui/status-badge";
import type { EarlyExit } from "@/types/early-exit";
import { formatDateTime } from "@/utils/format";
import { formatMoney } from "@/utils/money";
import { OfferSettlementForm, RejectExitForm } from "./forms";
import { EARLY_EXIT_STATUS_LABEL, EARLY_EXIT_TONE } from "./labels";

/**
 * The early exit a ticket is about: where it stands, and for staff who may, the settlement offer (finance, once the
 * ticket is with it) and turning it down.
 */
export function EarlyExitPanel({ exit, ticketId, withFinance, canOffer, canReject }: {
  exit: EarlyExit;
  ticketId: string;
  withFinance: boolean;
  canOffer: boolean;
  canReject: boolean;
}) {
  const open = exit.status === "REQUESTED" || exit.status === "OFFERED";
  return (
    <section aria-label="Early exit" className="rounded-2xl border border-amber-300/70 bg-surface p-5 shadow-sm dark:border-amber-500/40 sm:p-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="flex items-center gap-2 font-semibold tracking-tight">
          <span aria-hidden="true" className="flex size-8 items-center justify-center rounded-lg bg-amber-500/10 text-amber-700 dark:text-amber-300">
            <LogOut className="size-4" />
          </span>
          Early exit{exit.productTitle ? `: ${exit.productTitle}` : ""}
        </h2>
        <StatusBadge tone={EARLY_EXIT_TONE[exit.status]}>{EARLY_EXIT_STATUS_LABEL[exit.status]}</StatusBadge>
      </div>
      <dl className="mt-4 grid gap-3 text-sm sm:grid-cols-2">
        <div><dt className="text-xs text-muted">Asked</dt><dd>{formatDateTime(exit.requestedAt)}</dd></div>
        <div><dt className="text-xs text-muted">Reason</dt><dd className="break-words">{exit.reason}</dd></div>
        {exit.offer && (
          <div>
            <dt className="text-xs text-muted">Settlement {exit.status === "OFFERED" ? "offered" : ""}</dt>
            <dd className="font-semibold tabular-nums">{formatMoney(exit.offer)}</dd>
            {exit.offerNote && <dd className="text-xs text-muted">{exit.offerNote}</dd>}
          </div>
        )}
        {exit.decisionNote && (
          <div><dt className="text-xs text-muted">Note</dt><dd className="break-words">{exit.decisionNote}</dd></div>
        )}
      </dl>
      {open && (
        <p className="mt-4 text-xs text-muted">
          The investment&apos;s returns, and the uplines&apos; commission on them, are on hold until the investor decides.
        </p>
      )}
      {open && !withFinance && (
        <div className="mt-4"><Notice tone="info">Hand this ticket to finance for a settlement amount, or turn the request down.</Notice></div>
      )}
      {open && (canOffer || canReject) && (
        <div className="mt-5 grid gap-6 border-t border-border pt-5 md:grid-cols-2">
          {canOffer && <OfferSettlementForm exitId={exit.id} ticketId={ticketId} revising={exit.status === "OFFERED"} />}
          {canReject && <RejectExitForm exitId={exit.id} ticketId={ticketId} />}
        </div>
      )}
    </section>
  );
}
