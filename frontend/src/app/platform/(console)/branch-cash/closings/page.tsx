import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { EmptyState } from "@/components/ui/empty-state";
import { LinkButton } from "@/components/ui/link-button";
import { PageHeader } from "@/components/ui/page-header";
import { Pagination } from "@/components/ui/pagination";
import { StatusBadge } from "@/components/ui/status-badge";
import { CLOSING_STATUS, NOTES } from "@/features/admin/cash-labels";
import { ClosingDecisionForm } from "@/features/admin/closing-forms";
import { Permission } from "@/lib/permissions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import type { PageResponse } from "@/types/api";
import type { CashPosition, CashStep, DayClosing } from "@/types/branch-cash";
import { formatDate, formatDateTime } from "@/utils/format";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Daily closing" };

/** Each branch's counted days, and Head Office's decision on them. */
export default async function DayClosingsPage({ searchParams }: PageProps<"/platform/branch-cash/closings">) {
  const denied = await deniedUnlessInMenu("/platform/branch-cash/closings");
  if (denied) return denied;
  const { permissions } = await requireStaff();
  const params = await searchParams;
  const page = Math.max(0, Number.parseInt(String(params.page ?? "0"), 10) || 0);
  // Who decides starts on what waits for them; a branch starts on its own history.
  const decides = permissions.includes(Permission.BRANCH_DAY_REVIEW) || permissions.includes(Permission.BRANCH_CASH_APPROVE);
  const waiting = params.view ? params.view === "waiting" : decides;
  const branch = typeof params.branch === "string" && /^[0-9a-f-]{36}$/i.test(params.branch) ? params.branch : undefined;
  const [closings, positions] = await Promise.all([
    authFetch<PageResponse<DayClosing>>(`/api/v1/admin/branch-cash/closings?waiting=${waiting}&page=${page}${branch ? `&branchId=${branch}` : ""}`),
    authFetch<CashPosition[]>("/api/v1/admin/branch-cash"),
  ]);
  const own = positions.filter((p) => p.operates && p.closingDay);
  const late = positions.filter((p) => !p.operates && p.closingOverdue);
  const link = (view: string) => `/platform/branch-cash/closings?view=${view}${branch ? `&branch=${branch}` : ""}`;
  const tab = (on: boolean) => `inline-flex min-h-9 items-center rounded-lg px-3 font-medium transition-colors ${on
    ? "bg-ink text-on-ink shadow-sm dark:bg-gold dark:text-on-gold" : "text-muted hover:bg-background hover:text-foreground"}`;
  return (
    <div className="space-y-6">
      <PageHeader title="Daily closing" description="The cash counted against the cash book, day by day." />
      {own.length > 0 && (
        <ul aria-label="To close" className="space-y-3">
          {own.map((p) => (
            <li key={p.branchId} className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-border bg-surface p-4 shadow-sm">
              <p className="text-sm"><span className="font-semibold">{p.branch}</span>, {formatDate(p.closingDay!)}{" "}
                {p.closingOverdue && <StatusBadge tone="danger">Overdue</StatusBadge>}</p>
              <LinkButton href={`/platform/branch-cash/${p.branchId}/close`} variant={p.closingOverdue ? "primary" : "secondary"}>Close the day</LinkButton>
            </li>
          ))}
        </ul>
      )}
      {late.length > 0 && (
        <section aria-labelledby="late" className="rounded-2xl border border-border bg-surface p-4 text-sm shadow-sm">
          <h2 id="late" className="font-semibold">Not closed</h2>
          <ul className="mt-2 space-y-1">
            {late.map((p) => <li key={p.branchId}><Link href={`/platform/branch-cash/${p.branchId}`} className="text-gold-text hover:underline">{p.branch}</Link>, {formatDate(p.closingDay!)}</li>)}
          </ul>
        </section>
      )}
      <nav aria-label="Which" className="inline-flex gap-1 rounded-xl border border-border bg-surface p-1 text-sm shadow-sm">
        <Link href={link("waiting")} aria-current={waiting ? "page" : undefined} className={tab(waiting)}>Waiting</Link>
        <Link href={link("all")} aria-current={waiting ? undefined : "page"} className={tab(!waiting)}>All</Link>
      </nav>
      {closings.content.length === 0 ? <EmptyState title={waiting ? "Nothing is waiting for Head Office" : "No day is closed yet"} /> : (
        <ul className="grid items-start gap-4 xl:grid-cols-2">{closings.content.map((c) => <ClosingCard key={c.id} closing={c} />)}</ul>
      )}
      <Pagination page={closings} basePath="/platform/branch-cash/closings" params={{ view: waiting ? "waiting" : "all", branch }} />
    </div>
  );
}

function ClosingCard({ closing: c }: { closing: DayClosing }) {
  const status = CLOSING_STATUS[c.status];
  const agrees = Number(c.difference.amount) === 0;
  const steps: [string, CashStep | null][] = [["Closed", c.submitted], [c.status === "SETTLED" ? "Settled" : "Accepted", c.decided], ["Reopened", c.reopened]];
  const notes = NOTES.map((note, i) => [note, c.notes[i] ?? 0] as const).filter(([, count]) => count > 0);
  return (
    <li className="rounded-2xl border border-border bg-surface p-5 shadow-sm">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="font-semibold">{c.branch}</p>
          <Link href={`/platform/branch-cash/${c.branchId}?day=${c.day}`} className="text-sm text-gold-text hover:underline">{formatDate(c.day)}</Link>
        </div>
        <StatusBadge tone={status.tone}>{status.label}</StatusBadge>
      </div>
      <dl className="mt-3 grid grid-cols-2 gap-3 text-sm sm:grid-cols-3">
        {([["Opening", c.opening], ["In", c.cashIn], ["Out", c.cashOut], ["Expected", c.expected], ["Counted", c.counted]] as const).map(([label, amount]) => (
          <div key={label}><dt className="text-muted">{label}</dt><dd className="font-medium tabular-nums">{formatMoney(amount)}</dd></div>
        ))}
        <div><dt className="text-muted">Difference</dt><dd className={`font-semibold tabular-nums ${agrees ? "" : "text-rose-700 dark:text-rose-400"}`}>{agrees ? "None" : formatMoney(c.difference)}</dd></div>
      </dl>
      {Number(c.carried.amount) !== 0 && <p className="mt-2 text-xs text-muted">Besides {formatMoney(c.carried)} from earlier days, not settled then.</p>}
      <p className="mt-2 text-xs text-muted">
        {[...notes.map(([note, count]) => `${count} × ₹${note}`), ...(Number(c.coins.amount) > 0 ? [`coins ${formatMoney(c.coins)}`] : [])].join(", ") || "No cash"}
      </p>
      <ul className="mt-3 space-y-1 text-xs text-muted">
        {steps.map(([label, step]) => step && (
          <li key={label} className="break-words"><span className="font-medium text-foreground">{label}</span> by {step.by}, {formatDateTime(step.at)}
            {label === "Settled" && c.settledBy && ` · ${c.settledBy}`}{step.note && ` · “${step.note}”`}</li>
        ))}
      </ul>
      {c.can.length > 0 && (
        <div className="mt-3 flex flex-col gap-1 border-t border-border pt-3">{c.can.map((step) => <ClosingDecisionForm key={step} closing={c} step={step} />)}</div>
      )}
    </li>
  );
}
