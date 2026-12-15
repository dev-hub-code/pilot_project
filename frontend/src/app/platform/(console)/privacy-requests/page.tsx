import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Card } from "@/components/ui/card";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { PrivacyAnswerForm } from "@/features/admin/privacy-answer-form";
import { CHANNEL_LABEL, REQUEST_LABEL, REQUEST_STATUS, correctionRows } from "@/features/privacy/labels";
import { Permission, hasPermission } from "@/lib/permissions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import type { AdminPrivacyRequest, RetentionStatus } from "@/types/privacy";
import { formatDate, humanize } from "@/utils/format";

export const metadata: Metadata = { title: "Privacy requests" };

const VIEWS = [{ key: "open", label: "To answer" }, { key: "closed", label: "Closed" }] as const;
const DAY_MS = 86_400_000;

function daysLeft(dueAt: string): number {
  return Math.ceil((Date.parse(dueAt) - Date.now()) / DAY_MS);
}

export default async function PrivacyRequestsPage({ searchParams }: PageProps<"/platform/privacy-requests">) {
  const denied = await deniedUnlessInMenu("/platform/privacy-requests");
  if (denied) return denied;
  const session = await requireStaff();
  const params = await searchParams;
  const view = VIEWS.find((v) => v.key === params.view) ?? VIEWS[0];
  const [items, retention] = await Promise.all([
    authFetch<AdminPrivacyRequest[]>(`/api/v1/admin/privacy-requests?open=${view.key === "open"}`),
    authFetch<RetentionStatus>("/api/v1/admin/privacy-retention"),
  ]);
  const canOpenUser = hasPermission(session.permissions, Permission.USER_VIEW);

  return (
    <div className="space-y-6">
      <PageHeader title="Privacy requests"
        description="What people ask about their personal data. Each must be answered within 90 days; the soonest due is first." />

      <nav aria-label="Filter" className="inline-flex gap-1 rounded-xl border border-border bg-surface p-1 text-sm shadow-sm">
        {VIEWS.map((v) => (
          <Link key={v.key} href={`/platform/privacy-requests?view=${v.key}`} aria-current={v === view ? "page" : undefined}
            className={`rounded-lg px-4 py-2 font-medium whitespace-nowrap transition-colors duration-200 ${v === view
              ? "bg-ink text-on-ink shadow-sm dark:bg-gold dark:text-on-gold"
              : "text-muted hover:bg-background hover:text-foreground"}`}>
            {v.label}
          </Link>
        ))}
      </nav>

      {items.length === 0 && (
        <EmptyState title={view.key === "open" ? "Nothing to answer" : "No closed requests"}
          description="Investors send these from Settings, Privacy. If someone asks for deletion by email, phone or letter, record it on their account page." />
      )}

      {items.map((item) => <RequestCard key={item.request.id} item={item} retention={retention} canOpenUser={canOpenUser} isSelf={item.userId === session.userId} />)}

      <RetentionCard retention={retention} />
    </div>
  );
}

/** The retention periods are set on the server, not here: shortening one deletes data that cannot be brought back. */
function RetentionCard({ retention: { enabled, due, ...kept } }: { retention: RetentionStatus }) {
  const rows = [
    { label: "Enquiries without an account", kept: kept.enquiries, due: due.enquiries },
    { label: "Support conversations", kept: kept.support, due: due.supportRequests },
    { label: "Profiles of closed accounts", kept: kept.account, due: due.profiles },
    { label: "Their identity, bank and payment records", kept: kept.records, due: due.records },
  ];
  return (
    <Card title="Automatic deletion" description="Personal data is deleted once it has been kept for this long. The periods are set on the server."
      actions={<StatusBadge tone={enabled ? "success" : "neutral"}>{enabled ? "On" : "Off"}</StatusBadge>}>
      <DataTable columns={["Data", "Kept for", enabled ? "Deleted at the next run" : "Past its period now"]}>
        {rows.map((row) => (
          <tr key={row.label}>
            <Cell>{row.label}</Cell><Cell>{row.kept ?? "Always (no period set)"}</Cell><Cell className="tabular-nums">{row.due}</Cell>
          </tr>
        ))}
      </DataTable>
    </Card>
  );
}

function RequestCard({ item, retention, canOpenUser, isSelf }: {
  item: AdminPrivacyRequest; retention: RetentionStatus; canOpenUser: boolean; isSelf: boolean;
}) {
  const { request: r, current, ties } = item;
  const name = `${current.firstName ?? ""} ${current.lastName ?? ""}`.trim();
  const open = r.status === "OPEN";
  const left = daysLeft(r.dueAt);
  const now = new Map(correctionRows(current).map((c) => [c.key, c.value]));
  return (
    <Card title={REQUEST_LABEL[r.type]} actions={open
      ? <StatusBadge tone={left < 0 ? "danger" : left <= 14 ? "warning" : "neutral"}>
          {left < 0 ? `Overdue since ${formatDate(r.dueAt)}` : `Due ${formatDate(r.dueAt)} (${left} days)`}
        </StatusBadge>
      : <StatusBadge tone={REQUEST_STATUS[r.status].tone}>{REQUEST_STATUS[r.status].label}</StatusBadge>}>
      <div className={open ? "grid gap-6 lg:grid-cols-2" : ""}>
        <div className="space-y-3 text-sm">
          <p className="wrap-anywhere">
            {canOpenUser ? <Link href={`/platform/users/${item.userId}`} className="font-medium text-brand hover:underline">{name}</Link>
              : <span className="font-medium">{name}</span>}
            <span className="block text-muted">{item.email} · asked {formatDate(r.createdAt)}</span>
          </p>
          {r.correction && (
            <table className="w-full text-left">
              <thead className="text-xs text-muted"><tr><th className="py-1 font-medium">Detail</th><th className="font-medium">Now</th><th className="font-medium">Correct to</th></tr></thead>
              <tbody>
                {correctionRows(r.correction).filter((c) => c.value).map((c) => (
                  <tr key={c.key} className="border-t border-border">
                    <td className="py-1.5 text-muted">{c.label}</td><td>{now.get(c.key) ?? "—"}</td><td className="font-medium">{c.value}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {r.correction && current.kycStatus && (
            <p className="text-muted">Identity check: {humanize(current.kycStatus).toLowerCase()}. Compare with the Aadhaar and PAN before correcting.</p>
          )}
          {r.details && <p className="whitespace-pre-line wrap-anywhere">{r.details}</p>}
          {r.channel && item.recorded && (
            <p className="rounded-lg bg-background p-3 wrap-anywhere">
              Asked {r.channel === "IN_PERSON" ? "" : "by "}{CHANNEL_LABEL[r.channel]}, recorded by {item.recorded.byName}.
              {item.recorded.identityCheck && <span className="block text-muted">Identity check: {item.recorded.identityCheck}</span>}
            </p>
          )}
          {open && r.type !== "CORRECTION" && r.type !== "COMPLAINT" && (
            <ul className="list-disc space-y-0.5 pl-5 text-muted">
              <li>Running investments: {ties.runningInvestments}</li>
              <li>Withdrawals in progress: {ties.withdrawalsInProgress}</li>
              <li>{ties.walletHasMoney ? "There is money in the account" : "No money in the account"}</li>
            </ul>
          )}
          {open && r.type === "DELETION" && (
            <p className="text-muted">
              {retention.enabled && retention.account && retention.records && retention.support
                ? `Approving closes the account now. Their profile is deleted after ${retention.account}, and records the law has us keep after ${retention.records}.`
                : "Automatic deletion is not switched on, so this can only be declined with a reason, or left open."}
            </p>
          )}
          {r.response && <p className="rounded-lg bg-background p-3 whitespace-pre-line wrap-anywhere">{r.response}</p>}
          {!open && <p className="text-muted">Closed {formatDate(r.closedAt)}{item.closedByName && ` by ${item.closedByName}`}</p>}
        </div>
        {open && (isSelf ? <p className="text-sm text-muted">Someone else must answer your own request.</p>
          : <PrivacyAnswerForm requestId={r.id} type={r.type} />)}
      </div>
    </Card>
  );
}
