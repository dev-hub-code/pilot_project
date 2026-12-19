import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { Card } from "@/components/ui/card";
import { Notice } from "@/components/ui/notice";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { AcceptSettlementForm, DeclineExitForm, RequestExitForm } from "@/features/early-exit/forms";
import { EARLY_EXIT_STATUS_LABEL, EARLY_EXIT_TONE } from "@/features/early-exit/labels";
import { authFetch } from "@/lib/server/auth/session";
import { isUuid } from "@/lib/server/routes/document-proxy";
import type { EarlyExit } from "@/types/early-exit";
import type { Portfolio } from "@/types/order";
import { formatDateTime } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Early exit" };

/** Asking to exit one investment early, and deciding on the settlement finance offers. */
export default async function EarlyExitPage({ params }: PageProps<"/portfolio/[id]/early-exit">) {
  const { id } = await params;
  if (!isUuid(id)) notFound();
  const [portfolio, exits] = await Promise.all([
    authFetch<Portfolio>("/api/v1/portfolio"),
    authFetch<EarlyExit[]>("/api/v1/early-exits"),
  ]);
  const holding = portfolio.holdings.find((h) => h.id === id);
  if (!holding) notFound();
  // Latest first: the one that decides what this page shows.
  const exit = exits.find((e) => e.holdingId === id);
  const open = exit && (exit.status === "REQUESTED" || exit.status === "OFFERED");

  return (
    <div className="space-y-6">
      <PageHeader title="Early exit" description={`${holding.productTitle} · invested ${formatMoney(holding.amount)}`} />
      <p><Link href="/portfolio" className="text-sm text-gold-text hover:underline">← Back to portfolio</Link></p>

      {exit && (
        <Card title="Your request" description={`Asked ${formatDateTime(exit.requestedAt)}`}>
          <div className="space-y-4 text-sm">
            <div className="flex flex-wrap items-center gap-3">
              <StatusBadge tone={EARLY_EXIT_TONE[exit.status]}>{EARLY_EXIT_STATUS_LABEL[exit.status]}</StatusBadge>
              <Link href={`/support/${exit.ticketId}`} className="text-gold-text hover:underline">Open the support ticket</Link>
            </div>
            <p className="text-muted">Reason: {exit.reason}</p>
            {exit.status === "REQUESTED" && (
              <Notice tone="info">
                Our team is reviewing your request, and finance will offer a settlement amount on your ticket. Until it is
                decided, this investment&apos;s returns are on hold. If it does not go ahead, they are credited in full.
              </Notice>
            )}
            {exit.status === "REJECTED" && (
              <Notice tone="warning">
                We could not take this request{exit.decisionNote ? `: ${exit.decisionNote}` : "."} Your investment carries on.
              </Notice>
            )}
            {exit.status === "DECLINED" && <p>You kept this investment. Its returns carry on as before.</p>}
            {exit.status === "ACCEPTED" && exit.offer && (
              <Notice tone="success">
                You accepted {formatMoney(exit.offer)} and this investment has ended. The settlement is being paid as a
                withdrawal.{" "}
                {exit.withdrawalId && <Link href={`/withdrawals/${exit.withdrawalId}`} className="font-medium underline">Track it</Link>}
              </Notice>
            )}
          </div>
        </Card>
      )}

      {exit?.status === "OFFERED" && exit.offer && (
        <Card title="Settlement offered" description={exit.offeredAt ? `Offered ${formatDateTime(exit.offeredAt)}` : undefined}>
          <div className="space-y-5 text-sm">
            <p className="font-display text-3xl font-semibold tabular-nums">{formatMoney(exit.offer)}</p>
            {exit.offerNote && <p className="text-muted">{exit.offerNote}</p>}
            <p>
              If you accept, this investment ends now and the amount is paid to you as a withdrawal, with no fee or tax
              taken from it. Returns already credited to your wallet stay yours.
            </p>
            <Notice tone="warning">Returns on hold since you asked to exit are not paid if you accept.</Notice>
            <div className="grid gap-6 md:grid-cols-2">
              <AcceptSettlementForm exitId={exit.id} holdingId={id} amount={formatMoney(exit.offer)} />
              <DeclineExitForm exitId={exit.id} holdingId={id} offered />
            </div>
          </div>
        </Card>
      )}

      {exit?.status === "REQUESTED" && (
        <Card title="Changed your mind?">
          <DeclineExitForm exitId={exit.id} holdingId={id} offered={false} />
        </Card>
      )}

      {!open && holding.status === "ACTIVE" && (
        <Card title={exit ? "Ask again" : "Ask to exit early"}
          description="Your request opens a support ticket. Finance looks at your investment and offers a settlement amount, which you can accept or decline.">
          <Notice tone="warning">
            While your request is open, this investment&apos;s returns (and your referrers&apos; commission on them) are on
            hold. If you accept a settlement, the returns on hold are not paid. If you decline the offer or the request
            does not go ahead, the investment carries on and the held-back returns are credited.
          </Notice>
          <div className="mt-4"><RequestExitForm holdingId={id} title={holding.productTitle} /></div>
        </Card>
      )}

      {!exit && holding.status !== "ACTIVE" && (
        <Notice tone="info">Only a running investment can be exited early.</Notice>
      )}
    </div>
  );
}
