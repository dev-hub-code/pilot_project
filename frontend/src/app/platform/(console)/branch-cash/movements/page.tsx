import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { Pagination } from "@/components/ui/pagination";
import { CashMovementCard } from "@/features/admin/cash-movement-card";
import { Permission } from "@/lib/permissions";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import type { PageResponse } from "@/types/api";
import type { CashBankAccount, CashMovement, CashPosition } from "@/types/branch-cash";

export const metadata: Metadata = { title: "Cash movements" };

/** Cash on its way between branches, Head Office and the bank, and what waits for someone. */
export default async function CashMovementsPage({ searchParams }: PageProps<"/platform/branch-cash/movements">) {
  const denied = await deniedUnlessInMenu("/platform/branch-cash/movements");
  if (denied) return denied;
  const session = await requireStaff();
  const params = await searchParams;
  const page = Math.max(0, Number.parseInt(String(params.page ?? "0"), 10) || 0);
  const open = params.view !== "finished";
  const branch = typeof params.branch === "string" && /^[0-9a-f-]{36}$/i.test(params.branch) ? params.branch : undefined;
  const [movements, positions, bankAccounts] = await Promise.all([
    authFetch<PageResponse<CashMovement>>(`/api/v1/admin/branch-cash/movements?open=${open}&page=${page}${branch ? `&branchId=${branch}` : ""}`),
    authFetch<CashPosition[]>("/api/v1/admin/branch-cash"),
    session.permissions.includes(Permission.BRANCH_CASH_MANAGE)
      ? authFetch<CashBankAccount[]>("/api/v1/admin/branch-cash/bank-accounts") : Promise.resolve([]),
  ]);
  const name = positions.find((p) => p.branchId === branch)?.branch;
  const link = (view: string) => `/platform/branch-cash/movements?view=${view}${branch ? `&branch=${branch}` : ""}`;
  const tab = (on: boolean) => `inline-flex min-h-9 items-center rounded-lg px-3 font-medium transition-colors ${on
    ? "bg-ink text-on-ink shadow-sm dark:bg-gold dark:text-on-gold" : "text-muted hover:bg-background hover:text-foreground"}`;
  return (
    <div className="space-y-6">
      <PageHeader title="Cash movements" description="Whoever asks does not approve, and whoever sends does not count." />
      <div className="flex flex-wrap items-center gap-4">
        <nav aria-label="Which" className="inline-flex gap-1 rounded-xl border border-border bg-surface p-1 text-sm shadow-sm">
          <Link href={link("open")} aria-current={open ? "page" : undefined} className={tab(open)}>Open</Link>
          <Link href={link("finished")} aria-current={open ? undefined : "page"} className={tab(!open)}>Finished</Link>
        </nav>
        {name && positions.length > 1 && <p className="text-sm text-muted">
          Only {name}. <Link href={`/platform/branch-cash/movements?view=${open ? "open" : "finished"}`} className="text-gold-text hover:underline">Show all</Link>
        </p>}
      </div>
      {movements.content.length === 0 ? <EmptyState title={open ? "Nothing is waiting" : "Nothing is finished yet"} /> : (
        <ul className="grid items-start gap-4 xl:grid-cols-2">
          {movements.content.map((m) => <CashMovementCard key={m.id} movement={m} bankAccounts={bankAccounts}
            headOfficeId={positions.find((p) => p.headOffice)?.branchId} />)}
        </ul>
      )}
      <Pagination page={movements} basePath="/platform/branch-cash/movements" params={{ view: open ? undefined : "finished", branch }} />
    </div>
  );
}
