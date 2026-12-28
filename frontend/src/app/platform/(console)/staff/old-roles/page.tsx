import type { Metadata } from "next";
import Link from "next/link";
import { deniedUnless } from "@/components/layout/page-access";
import { Cell, DataTable } from "@/components/ui/data-table";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { oldRoleHolders, withoutBranch } from "@/features/admin/old-roles";
import { roleName } from "@/features/admin/role-labels";
import { Permission } from "@/lib/permissions";
import { authFetch } from "@/lib/server/auth/session";
import type { StaffMember } from "@/types/admin-portal";
import type { PageResponse } from "@/types/api";
import type { Role } from "@/types/auth";
import { humanize } from "@/utils/format";

export const metadata: Metadata = { title: "Old roles" };

/** Who still has a role that was replaced, with the new role closest to it, and branch employees without a branch. */
export default async function OldRolesPage() {
  const denied = await deniedUnless(Permission.STAFF_ACCOUNT_VIEW) ?? await deniedUnless(Permission.ROLE_VIEW);
  if (denied) return denied;
  const [staff, roles] = await Promise.all([
    authFetch<StaffMember[]>("/api/v1/admin/staff"),
    authFetch<PageResponse<Role>>("/api/v1/admin/roles?size=100").then((r) => r.content),
  ]);
  const holders = oldRoleHolders(staff, roles);
  const unplaced = withoutBranch(staff, roles);
  const who = (s: StaffMember) => (
    <Cell wrap>
      <Link href={`/platform/staff/${s.id}`} className="font-medium text-gold-text hover:underline">{s.name}</Link>
      {s.status !== "ACTIVE" && <span className="ml-2"><StatusBadge tone="neutral">{humanize(s.status)}</StatusBadge></span>}
      <span className="block text-xs break-all text-muted">{s.email}</span>
    </Cell>
  );
  return (
    <div className="space-y-6">
      <PageHeader title="Old roles" description="Old roles keep working, with the access they always had, until you give the person a new one." />
      {holders.length === 0 ? <EmptyState title="Nobody has an old role" description="Every employee is on a current role." /> : (
        <section aria-labelledby="old" className="space-y-3">
          <h2 id="old" className="text-lg font-semibold">Still on an old role <span className="font-normal text-muted">({holders.length})</span></h2>
          <p className="text-sm text-muted">Suggestions are the closest match, not the same access. Open the person and choose the new role to see what they gain and lose before you save.</p>
          <DataTable columns={["Employee", "Old role", "Suggested"]}>
            {holders.map(({ person, old, suggested }) => (
              <tr key={person.id}>
                {who(person)}
                <Cell wrap>{old.map(roleName).join(", ")}</Cell>
                <Cell wrap>{suggested.length > 0 ? suggested.map(roleName).join(" or ") : <span className="text-muted">No close match: choose with their manager</span>}</Cell>
              </tr>
            ))}
          </DataTable>
        </section>
      )}
      {unplaced.length > 0 && (
        <section aria-labelledby="unplaced" className="space-y-3">
          <h2 id="unplaced" className="text-lg font-semibold">Branch employees without a branch <span className="font-normal text-muted">({unplaced.length})</span></h2>
          <p className="text-sm text-muted">They see no investors and no cash until they are put at a branch.</p>
          <DataTable columns={["Employee", "Role"]}>
            {unplaced.map((s) => <tr key={s.id}>{who(s)}<Cell wrap>{s.roles.map(roleName).join(", ")}</Cell></tr>)}
          </DataTable>
        </section>
      )}
    </div>
  );
}
