import Link from "next/link";
import { Card } from "@/components/ui/card";
import { StatusBadge } from "@/components/ui/status-badge";
import { toneFor } from "@/components/ui/status-tones";
import { todayInZone } from "@/lib/time-zone";
import type { FollowUp, InvestorNote, InvestorOverview } from "@/types/investor-care";
import type { Money } from "@/types/plan";
import { formatDate, formatDateTime, humanize } from "@/utils/format";
import { formatMoney } from "@/utils/money";
import { FollowUpForm, NoteForm } from "./care-forms";
import { FollowUpItem } from "./follow-up-item";

const total = (amounts: Money[]) => amounts.map((m) => formatMoney(m)).join(" · ") || "—";

/** How an investor stands, for whoever looks after them. It carries no bank details. */
export function InvestorOverviewCard({ overview: o, canOpenOrders, canOpenWithdrawals }: {
  overview: InvestorOverview; canOpenOrders: boolean; canOpenWithdrawals: boolean;
}) {
  const order = (id: string, label: string) => (canOpenOrders
    ? <Link href={`/platform/orders/${id}`} className="inline-flex min-h-6 items-center text-gold-text hover:underline">{label}</Link> : label);
  return (
    <Card title="Investments and money">
      <div className="space-y-6">
        <dl className="grid gap-3 text-sm sm:grid-cols-3">
          {([["Returns credited", o.returns], ["Referral commission", o.commissions], ["Paid out", o.withdrawn]] as const).map(([label, amounts]) => (
            <div key={label} className="rounded-xl bg-background/60 p-3">
              <dt className="text-xs text-muted">{label}</dt>
              <dd className="mt-0.5 font-medium tabular-nums">{total(amounts)}</dd>
            </div>
          ))}
        </dl>
        <Rows title="Investments" empty="No investments yet." rows={o.investments.map((i, n) => ({
          key: `${i.orderId}-${n}`, title: order(i.orderId, i.plan), amount: i.amount, status: i.status,
          detail: i.endsOn ? `${formatDate(i.startsOn)} to ${formatDate(i.endsOn)} · ${i.monthlyPercent}% a month` : "Waiting for the investor to accept the agreement",
        }))} />
        <Rows title="Latest payments" empty="No payments yet." rows={o.payments.map((p, n) => ({
          key: `${p.orderId}-${n}`, title: order(p.orderId, p.orderNumber), amount: p.amount, status: p.status,
          detail: `${humanize(p.method)} · ${formatDateTime(p.at)}`,
        }))} />
        <Rows title="Latest withdrawals" empty="No withdrawals yet." rows={o.withdrawals.map((w) => ({
          key: w.id, amount: w.amount, status: w.status, detail: formatDateTime(w.at),
          title: canOpenWithdrawals
            ? <Link href={`/platform/withdrawals/${w.id}`} className="inline-flex min-h-6 items-center text-gold-text hover:underline">{w.reference}</Link> : w.reference,
        }))} />
        <Rows title="Latest support tickets" empty="No tickets yet." rows={o.tickets.map((t) => ({
          key: t.reference, title: t.subject, status: t.status, detail: `${t.reference} · ${formatDateTime(t.at)}`,
        }))} />
      </div>
    </Card>
  );
}

function Rows({ title, empty, rows }: {
  title: string; empty: string; rows: { key: string; title: React.ReactNode; detail: string; status: string; amount?: Money }[];
}) {
  return (
    <section>
      <h3 className="text-xs font-medium tracking-[0.08em] text-muted uppercase">{title}</h3>
      {rows.length === 0 ? <p className="mt-2 text-sm text-muted">{empty}</p> : (
        <ul className="mt-1 divide-y divide-border text-sm">
          {rows.map((r) => (
            <li key={r.key} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 py-2.5">
              <div className="min-w-0">
                <p className="font-medium break-words">{r.title}</p>
                <p className="text-xs text-muted">{r.detail}</p>
              </div>
              <div className="flex items-center gap-3">
                {r.amount && <span className="font-medium tabular-nums">{formatMoney(r.amount)}</span>}
                <StatusBadge tone={toneFor(r.status)}>{humanize(r.status)}</StatusBadge>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export function FollowUpsCard({ investorId, followUps }: { investorId: string; followUps: FollowUp[] }) {
  return (
    <Card title="Follow-ups" description="What to do next with this investor, and by when.">
      <div className="space-y-5">
        {followUps.length > 0 && <ul className="divide-y divide-border">{followUps.map((f) => <FollowUpItem key={f.id} followUp={f} />)}</ul>}
        <FollowUpForm investorId={investorId} today={todayInZone()} />
      </div>
    </Card>
  );
}

export function NotesCard({ investorId, notes }: { investorId: string; notes: InvestorNote[] }) {
  return (
    <Card title="Notes" description="For employees only. Notes cannot be changed or removed.">
      <div className="space-y-5">
        <NoteForm investorId={investorId} />
        {notes.length > 0 && (
          <ol className="space-y-3 border-t border-border pt-4 text-sm">
            {notes.map((n) => (
              <li key={n.id}>
                <p className="break-words whitespace-pre-line">{n.body}</p>
                <p className="mt-0.5 text-xs text-muted">{n.author} · {formatDateTime(n.at)}</p>
              </li>
            ))}
          </ol>
        )}
      </div>
    </Card>
  );
}
