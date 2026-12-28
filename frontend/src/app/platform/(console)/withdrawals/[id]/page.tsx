import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { ArrowLeft, CircleAlert, CircleCheck } from "lucide-react";
import { Card } from "@/components/ui/card";
import { LinkButton } from "@/components/ui/link-button";
import { Notice } from "@/components/ui/notice";
import { StatusBadge } from "@/components/ui/status-badge";
import { initiatePaymentAction, withdrawalReviewAction } from "@/features/admin/withdrawal-actions";
import { ForwardWithdrawalForm, ResolveFailedForm, WithdrawalDecisionForm } from "@/features/admin/withdrawal-forms";
import { EARNINGS_BALANCE_LABEL } from "@/features/earnings/labels";
import { ActionButton } from "@/features/orders/action-button";
import { CANCELLABLE, WITHDRAWAL_STATUS_LABEL, WITHDRAWAL_TONE } from "@/features/withdrawals/labels";
import { Breakdown, ProgressStepper, Timeline, age, deduction } from "@/features/withdrawals/ui";
import { Permission, WITHDRAWAL_FILE_VIEWERS, hasPermission } from "@/lib/permissions";
import { BackendError } from "@/lib/server/backend-client";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import { isUuid } from "@/lib/server/routes/document-proxy";
import type { WithdrawalAdminDetail, WithdrawalStatus } from "@/types/withdrawal";
import { formatDateTime, humanize } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Withdrawal" };

export default async function AdminWithdrawalPage({ params }: PageProps<"/platform/withdrawals/[id]">) {
  const { id } = await params;
  if (!isUuid(id)) notFound();
  const session = await requireStaff();
  const can = (p: string) => hasPermission(session.permissions, p);
  let detail: WithdrawalAdminDetail;
  try {
    detail = await authFetch<WithdrawalAdminDetail>(`/api/v1/admin/withdrawals/${id}`);
  } catch (error) {
    if (error instanceof BackendError && error.status === 404) notFound();
    throw error;
  }
  const { withdrawal: w, investor, timeline, notes } = detail;
  const own = w.userId === session.userId;
  const cash = w.payoutMethod === "OFFICE_CASH";
  // Decided with its whole payout run, never on its own.
  const inRun = w.origin === "SCHEDULED" && w.status === "PENDING_APPROVAL";
  const review = can(Permission.WITHDRAWAL_REVIEW) && !own && !inRun;
  const approve = can(Permission.WITHDRAWAL_APPROVE) && !own && !inRun;
  const reject = can(Permission.WITHDRAWAL_REJECT) && !own && !inRun;
  const process = can(Permission.WITHDRAWAL_PROCESS) && !own;
  const mineToReview = w.reviewerId === session.userId;
  const approvedByMe = [w.firstApprovedBy, w.secondApprovedBy].includes(session.userId);
  const made = w.origin === "SCHEDULED" ? "By a withdrawal run" : w.origin === "OFFICE" ? "At the office" : "Requested by the investor";

  // Reviewers have it until they forward it; from then on it is the approvers'.
  const withApprovers = w.status === "PENDING_APPROVAL" || Boolean(w.reviewedBy) || w.approvals > 0;
  const reviewedByMe = w.reviewedBy === session.userId;
  const myTurn = withApprovers ? approve : review;
  // The latest time an approver sent it back, while it is being reviewed again.
  const lastStep = timeline.findLast((e) => e.to === "UNDER_REVIEW" || e.to === "PENDING_APPROVAL");
  const sentBack = w.status === "UNDER_REVIEW" && lastStep?.from === "PENDING_APPROVAL" ? lastStep : undefined;
  const forwarded = w.status === "PENDING_APPROVAL" ? timeline.findLast((e) => e.from === "UNDER_REVIEW" && e.to === "PENDING_APPROVAL") : undefined;

  const canTake = review && (w.status === "SUBMITTED" || (w.status === "UNDER_REVIEW" && !w.reviewerId));
  const canForward = review && mineToReview && w.status === "UNDER_REVIEW";
  const canApprove = approve && !approvedByMe && !reviewedByMe && w.status === "PENDING_APPROVAL";
  const canSendBack = approve && w.status === "PENDING_APPROVAL";
  const canHold = myTurn && ["SUBMITTED", "UNDER_REVIEW", "PENDING_APPROVAL"].includes(w.status);
  const canReject = reject && (CANCELLABLE.includes(w.status) || w.status === "APPROVED");
  const canPay = process && !approvedByMe && w.status === "APPROVED" && w.origin === "REQUESTED";

  return (
    <div className="space-y-6">
      <Link href="/platform/withdrawals" className="inline-flex items-center gap-1.5 text-sm text-muted hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden="true" /> Withdrawal management
      </Link>

      <section className="rounded-2xl border border-border bg-surface p-6 shadow-sm">
        <div className="flex flex-wrap items-start justify-between gap-6">
          <div className="space-y-1">
            <p className="font-mono text-sm text-muted">{w.reference} · {made}</p>
            <h1 className="font-display text-3xl font-semibold tracking-tight tabular-nums">{formatMoney(w.amount)}</h1>
            <p className="text-sm text-muted">
              Pays <span className="font-medium text-foreground">{formatMoney(w.net)}</span> to {cash ? "cash at the office" : `${w.bankHolderName} · ${w.bankName ?? ""} ${w.bankAccountMasked ?? ""}`}
            </p>
          </div>
          <div className="space-y-1 text-right">
            <StatusBadge tone={WITHDRAWAL_TONE[w.status]}>{WITHDRAWAL_STATUS_LABEL[w.status]}</StatusBadge>
            <p className="text-xs text-muted">for {age(w.statusChangedAt)} · since {formatDateTime(w.statusChangedAt)}</p>
            {w.requiredApprovals > 1 && <p className="text-xs text-muted">{w.approvals} of {w.requiredApprovals} approvals</p>}
          </div>
        </div>
        {!["REJECTED", "CANCELLED", "RETURNED"].includes(w.status) && (
          <div className="mt-8"><ProgressStepper status={w.status} timeline={timeline} /></div>
        )}
      </section>

      {own && <Notice tone="warning">This is your own withdrawal: someone else must review and pay it.</Notice>}
      {sentBack && <Notice tone="warning">Sent back by {sentBack.actorName || "an approver"} to be checked again: {sentBack.reason}</Notice>}
      {w.status === "ON_HOLD" && <Notice tone="warning">On hold{w.infoRequested ? ", waiting for the investor" : ""}: {w.holdReason}</Notice>}
      {w.status === "FAILED" && (
        <Notice tone="warning">
          The bank did not pay this withdrawal: {w.failureReason}. The money is held until it is resolved.
          {w.ticketId && <> <Link href={`/platform/support/${w.ticketId}`} className="underline">Open the support ticket</Link></>}
        </Notice>
      )}

      <section aria-label="Checks and next step" className="grid gap-6 rounded-2xl border border-gold/40 bg-surface p-6 shadow-sm lg:grid-cols-[1fr_1.2fr]">
        <div className="space-y-3">
          <h2 className="font-semibold tracking-tight">Checks</h2>
          <ul className="space-y-2 text-sm">
            <Check ok={investor.kycStatus === "APPROVED"} text={investor.kycStatus === "APPROVED" ? "Identity verified" : `Identity not verified (${humanize(investor.kycStatus)})`} />
            {detail.bankVerified !== null && (
              <Check ok={detail.bankVerified} text={detail.bankVerified ? "Bank account verified" : "The bank account is not verified now"} />
            )}
            {w.origin === "REQUESTED" && w.status !== "REJECTED" && w.status !== "CANCELLED" && (withApprovers || !["APPROVED", "PAID"].includes(w.status)) && (
              <Check ok={withApprovers} text={withApprovers ? "Reviewed and forwarded" : "Not reviewed yet"} />
            )}
            <Check ok={w.approvals >= w.requiredApprovals} text={`${w.approvals} of ${w.requiredApprovals} approval${w.requiredApprovals === 1 ? "" : "s"} given`} />
          </ul>
          <Breakdown rows={[
            { label: "Amount withdrawn", value: formatMoney(w.amount) },
            { label: "Charges", value: deduction(w.fee), muted: true },
            { label: "Tax withheld (TDS)", value: deduction(w.tax), muted: true },
            { label: "Net payable", value: formatMoney(w.net), strong: true },
          ]} />
        </div>
        <div className="space-y-3 lg:border-l lg:border-border lg:pl-6">
          <h2 className="font-semibold tracking-tight">Next step</h2>
          {inRun ? (
            <>
              <p className="text-sm text-muted">Part of a payout run, which is approved or rejected as a whole.</p>
              {(can(Permission.WITHDRAWAL_APPROVE) || can(Permission.WITHDRAWAL_PROCESS)) && <LinkButton href="/platform/withdrawals/runs">Open payout runs</LinkButton>}
            </>
          ) : canTake ? (
            <>
              <p className="text-sm text-muted">Take it to check the investor, the amounts and where it is paid. Nobody else can review it while you hold it.</p>
              <ActionButton action={withdrawalReviewAction.bind(null, w.id, "review")} label="Review" />
            </>
          ) : canForward ? (
            <>
              <p className="text-sm text-muted">When everything is in order, forward it. Someone else then approves it.</p>
              <ForwardWithdrawalForm withdrawalId={w.id} />
            </>
          ) : canApprove ? (
            <>
              <p className="text-sm text-muted">{forwarded?.actorName ? `Reviewed by ${forwarded.actorName}. ` : ""}Approve it, or use the forms below to send it back, hold it or reject it.</p>
              {forwarded?.reason && <p className="rounded-lg bg-background px-3 py-2 text-sm">{forwarded.reason}</p>}
              <ActionButton action={withdrawalReviewAction.bind(null, w.id, "approve")}
                label={w.requiredApprovals > 1 && w.approvals === 0 ? "Approve (first of two)" : "Approve"}
                confirm={`Approve ${w.reference} for ${formatMoney(w.net)}?`} />
            </>
          ) : w.status === "ON_HOLD" && myTurn ? (
            <>
              <p className="text-sm text-muted">{w.infoRequested ? "The investor has been asked for more information. It comes back when they answer, or you can resume it now." : "Resume it when it is settled."}</p>
              <ActionButton action={withdrawalReviewAction.bind(null, w.id, "resume")} label="Resume" />
            </>
          ) : canPay ? (
            <>
              <p className="text-sm text-muted">Hands it to the payout provider. It is marked paid only with the bank&apos;s reference.</p>
              <ActionButton action={initiatePaymentAction.bind(null, [w.id])} label="Initiate payment"
                confirm={`Initiate payment of ${formatMoney(w.net)} for ${w.reference}?`} />
            </>
          ) : w.status === "FAILED" && process ? (
            <>
              <p className="text-sm text-muted">Settle it once the ticket is sorted out. The investor is told and the ticket resolved.</p>
              <ResolveFailedForm withdrawalId={w.id} amount={formatMoney(w.net)} mayPay={!approvedByMe} />
            </>
          ) : ["BATCHED", "PROCESSING"].includes(w.status) && (process || can(Permission.FINANCE_TASK_PROCESS)) && !own && !approvedByMe ? (
            <>
              <p className="text-sm text-muted">Pay it, then record the result with the {cash ? "receipt" : "bank's reference"}.</p>
              <LinkButton href={`/platform/withdrawals?stage=processing&q=${encodeURIComponent(w.reference)}`}>Record the payment</LinkButton>
            </>
          ) : (
            <p className="text-sm text-muted">{reviewedByMe && approve && w.status === "PENDING_APPROVAL"
              ? "You reviewed it, so someone else must approve it."
              : approvedByMe && w.status === "PENDING_APPROVAL"
              ? "You gave the first approval; a different approver must give the second."
              : approvedByMe && process && ["APPROVED", "BATCHED", "PROCESSING"].includes(w.status) ? "You approved it, so someone else must pay it." : w.status === "ON_HOLD" && withApprovers ? "Waiting for an approver to resume it."
                : w.status === "PENDING_APPROVAL" && w.approvals > 0 ? "Waiting for a second approver." : WAITING_FOR[w.status]}</p>
          )}
          {mineToReview && w.status === "UNDER_REVIEW" && (
            <ActionButton action={withdrawalReviewAction.bind(null, w.id, "review/release")} label="Return to queue" variant="quiet" />
          )}
        </div>
      </section>

      <div className="grid gap-6 lg:grid-cols-[1.6fr_1fr]">
        <div className="space-y-6">
          <Card title="Investor">
            <dl className="grid gap-4 text-sm sm:grid-cols-2">
              <Item label="Name"><Link href={`/platform/users/${w.userId}`} className="text-gold-text hover:underline">{investor.name || "Investor"}</Link></Item>
              <Item label="Investor ID"><span className="font-mono">{investor.userCode ?? "—"}</span></Item>
              <Item label="Email">{investor.email}</Item>
              <Item label="Identity verification">{investor.kycStatus}</Item>
              <Item label="Wallet now">{EARNINGS_BALANCE_LABEL[w.balance]} · {formatMoney(detail.walletNow)}</Item>
            </dl>
          </Card>

          <Card title="Beneficiary and payment">
            <dl className="grid gap-4 text-sm sm:grid-cols-2">
              <Item label="Paid by">{cash ? `Cash at ${!w.cashPoint || w.cashPoint.name === "Our office" ? "the office" : w.cashPoint.name}` : `${w.bankName ?? "Account"} ${w.bankAccountMasked}`}</Item>
              {!cash && <Item label="Account holder">{w.bankHolderName}</Item>}
              <Item label="Approvals">{`${w.approvals} of ${w.requiredApprovals}`}</Item>
              {w.paymentInitiatedAt && <Item label="Payment initiated">{formatDateTime(w.paymentInitiatedAt)}{w.payoutProvider ? ` · ${w.payoutProvider}` : ""}</Item>}
              {w.batchId && (
                <Item label="Withdrawal file">{WITHDRAWAL_FILE_VIEWERS.some(can)
                  ? <Link href={`/platform/withdrawals/batches/${w.batchId}`} className="text-gold-text hover:underline">{detail.batchReference ?? "Open file"}</Link>
                  : detail.batchReference ?? "In a file"}</Item>
              )}
              {w.payoutReference && <Item label={cash ? "Cash receipt number" : "Bank reference (UTR)"}><span className="font-mono">{w.payoutReference}</span></Item>}
              {w.rejectionReason && <Item label="Rejected">{w.rejectionReason}</Item>}
              {w.failureReason && <Item label="Payment failed">{w.failureReason}</Item>}
              {w.closedAt && <Item label="Closed">{formatDateTime(w.closedAt)}</Item>}
              {w.status === "PAID" && (
                <Item label="Receipt"><a href={`/platform/withdrawals/${w.id}/receipt`} className="text-gold-text hover:underline">Download PDF</a></Item>
              )}
            </dl>
          </Card>

          <Card title="Timeline" description="Every step, who made it and why. Steps marked internal are not shown to the investor.">
            <Timeline events={timeline} staff />
          </Card>
        </div>

        <div className="space-y-6 lg:sticky lg:top-24 lg:self-start">
          {canSendBack && (
            <Card title="Send back to review" description="Only staff see the reason. It is reviewed, and approved, from the start again.">
              <WithdrawalDecisionForm withdrawalId={w.id} step="send-back" label="What to check" field="What needs checking?" button="Send back" />
            </Card>
          )}
          {canHold && (
            <Card title="Hold or ask the investor">
              <div className="space-y-5">
                <WithdrawalDecisionForm withdrawalId={w.id} step="request-info" label="Information needed" field="What do you need from the investor?" button="Ask the investor" />
                <WithdrawalDecisionForm withdrawalId={w.id} step="hold" label="Hold reason" field="Why hold it?" button="Put on hold" variant="quiet" />
              </div>
            </Card>
          )}
          {canReject && (
            <Card title="Reject" description="The investor sees the reason; the amount goes back to their wallet.">
              <WithdrawalDecisionForm withdrawalId={w.id} step="reject" label="Rejection reason" field="Reason" button="Reject withdrawal"
                variant="danger" confirm={`Reject ${w.reference}? The amount goes back to the investor's wallet.`} />
            </Card>
          )}
          <Card title="Internal notes" description="Staff only. Never shown to the investor.">
            <div className="space-y-4">
              {notes.length === 0 ? <p className="text-sm text-muted">No notes yet.</p> : (
                <ul className="space-y-3 text-sm">
                  {notes.map((n) => (
                    <li key={n.id} className="rounded-lg bg-background p-3">
                      <p className="whitespace-pre-line">{n.body}</p>
                      <p className="mt-1 text-xs text-muted">{n.authorName} · {formatDateTime(n.createdAt)}</p>
                    </li>
                  ))}
                </ul>
              )}
              <WithdrawalDecisionForm withdrawalId={w.id} step="notes" label="Note" field="Add a note" button="Add note" variant="quiet" />
            </div>
          </Card>
        </div>
      </div>
    </div>
  );
}

/** What happens next when it is not the viewer's to do. */
const WAITING_FOR: Record<WithdrawalStatus, string> = {
  SUBMITTED: "Waiting for the withdrawal team to review it.",
  UNDER_REVIEW: "The withdrawal team is reviewing it.",
  ON_HOLD: "Waiting for the withdrawal team to resume it.",
  PENDING_APPROVAL: "Waiting for a Finance Manager to approve it.",
  APPROVED: "Waiting for finance to pay it.",
  BATCHED: "Finance is paying it.",
  PROCESSING: "Finance is paying it.",
  FAILED: "Waiting for finance to resolve the failed payment.",
  PAID: "Nothing to do: it has been paid.",
  RETURNED: "Nothing to do: the money is back in the investor's wallet.",
  REJECTED: "Nothing to do: it was rejected.",
  CANCELLED: "Nothing to do: it was cancelled.",
};

function Check({ ok, text }: { ok: boolean; text: string }) {
  const Icon = ok ? CircleCheck : CircleAlert;
  return (
    <li className="flex items-center gap-2">
      <Icon aria-hidden="true" className={`size-4 shrink-0 ${ok ? "text-emerald-600 dark:text-emerald-400" : "text-amber-600 dark:text-amber-400"}`} />
      {text}
    </li>
  );
}

function Item({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <dt className="text-xs text-muted">{label}</dt>
      <dd className="mt-1 font-medium">{children}</dd>
    </div>
  );
}
