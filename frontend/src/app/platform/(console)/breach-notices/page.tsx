import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { LinkButton } from "@/components/ui/link-button";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { authFetch } from "@/lib/server/auth/session";
import type { BreachView } from "@/types/privacy";
import { formatDateTime } from "@/utils/format";

export const metadata: Metadata = { title: "Breach notices" };

export default async function BreachNoticesPage() {
  const denied = await deniedUnlessInMenu("/platform/breach-notices");
  if (denied) return denied;
  const notices = await authFetch<BreachView[]>("/api/v1/admin/breach-notices");
  return (
    <div className="space-y-6">
      <PageHeader title="Breach notices"
        description="If personal data is lost, leaked or opened by someone who should not have, tell the people affected from here without delay." />
      <div className="space-y-2 rounded-2xl border border-amber-300/60 bg-surface p-5 text-sm dark:border-amber-500/30">
        <p className="font-semibold">The Data Protection Board has to be told separately</p>
        <p className="text-muted">Tell the Board as soon as you know of a breach, and send it the detailed report within 72 hours. This page only writes to the people affected.</p>
      </div>
      <LinkButton href="/platform/breach-notices/new">Write a notice</LinkButton>
      {notices.length === 0 ? <EmptyState title="No breach notices" description="None has been written." /> : (
        <DataTable columns={["Notice", "Found out", "People", "Status"]}>
          {notices.map((b) => (
            <tr key={b.id} className="hover:bg-background">
              <Cell><Link href={`/platform/breach-notices/${b.id}`} className="font-medium text-brand hover:underline">{b.notice.title}</Link></Cell>
              <Cell className="text-muted">{formatDateTime(b.notice.discoveredAt)}</Cell>
              <Cell className="tabular-nums">{b.recipients}</Cell>
              <Cell><BreachStatus breach={b} /></Cell>
            </tr>
          ))}
        </DataTable>
      )}
    </div>
  );
}

function BreachStatus({ breach: b }: { breach: BreachView }) {
  if (!b.sentAt) return <StatusBadge tone="warning">Draft</StatusBadge>;
  if (b.failed > 0) return <StatusBadge tone="danger">{`${b.failed} failed`}</StatusBadge>;
  return b.sent === b.recipients ? <StatusBadge tone="success">Sent</StatusBadge> : <StatusBadge tone="warning">Sending</StatusBadge>;
}
