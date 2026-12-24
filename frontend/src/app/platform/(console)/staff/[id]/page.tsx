import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { Card } from "@/components/ui/card";
import { EmptyState } from "@/components/ui/empty-state";
import { LinkButton } from "@/components/ui/link-button";
import { PageHeader } from "@/components/ui/page-header";
import { MfaCard } from "@/features/admin/mfa-card";
import { ManagerForm } from "@/features/admin/staff-forms";
import { roleName } from "@/features/admin/role-labels";
import { Permission, hasPermission } from "@/lib/permissions";
import { BackendError } from "@/lib/server/backend-client";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import { myBranches } from "@/lib/server/my-branches";
import type { StaffMember } from "@/types/admin-portal";
import type { MfaStatus } from "@/types/staff";

export const metadata: Metadata = { title: "Employee" };

export default async function StaffMemberPage({ params }: PageProps<"/platform/staff/[id]">) {
  const session = await requireStaff();
  if (!hasPermission(session.permissions, Permission.STAFF_ACCOUNT_VIEW)) {
    return <EmptyState title="Not available" description="Staff accounts need the staff permission." />;
  }
  const { id } = await params;
  let member: StaffMember;
  try {
    member = await authFetch<StaffMember>(`/api/v1/admin/staff/${encodeURIComponent(id)}`);
  } catch (error) {
    if (error instanceof BackendError && error.status === 404) notFound();
    throw error;
  }
  const mfa = await authFetch<MfaStatus>(`/api/v1/admin/users/${encodeURIComponent(id)}/mfa`);
  const canResetMfa = hasPermission(session.permissions, Permission.USER_MFA_RESET) && session.userId !== member.id;

  const canAssign = hasPermission(session.permissions, Permission.USER_ROLE_ASSIGN);
  const colleagues = canAssign ? (await authFetch<StaffMember[]>("/api/v1/admin/staff")).filter((s) => s.id !== member.id) : [];
  const atBranch = member.roles.some((r) => r.startsWith("BRANCH_"));

  return (
    <div className="space-y-6">
      <PageHeader title={member.name} description={member.email}
        // Branch employees see their colleagues here only.
        actions={(await myBranches()).headOffice && hasPermission(session.permissions, Permission.USER_VIEW)
          ? <LinkButton href={`/platform/users/${member.id}`} variant="secondary">Account and roles</LinkButton> : undefined} />
      <div className="grid gap-6 lg:grid-cols-2">
        <Card title="Roles" description="Roles decide what this employee may do.">
          <ul className="space-y-1 text-sm">{member.roles.map((r) => <li key={r}>{roleName(r)}</li>)}</ul>
        </Card>
        <Card title="Departments" description="Departments organise staff and grant nothing.">
          {member.departments.length === 0 ? <p className="text-sm text-muted">Not in a department yet.</p> : (
            <ul className="space-y-1 text-sm">
              {member.departments.map((d) => (
                <li key={d.id}>
                  <Link href={`/platform/departments/${d.id}`} className="inline-flex min-h-6 items-center text-gold-text hover:underline">{d.name}</Link>
                  {d.primary && <span className="text-muted"> · Primary</span>}
                </li>
              ))}
            </ul>
          )}
        </Card>
        <Card title="Works at" description={atBranch ? "They see only these branches." : "They see every branch."}>
          {!atBranch ? <p className="text-sm">Head Office</p> : member.branches.length === 0 ? (
            <p className="text-sm text-amber-700 dark:text-amber-300">No branch yet, so they see nobody. Choose one under Account and roles.</p>
          ) : (
            <ul className="space-y-1 text-sm">
              {member.branches.map((b) => <li key={b.id}>{b.name}{!b.active && <span className="text-muted"> (inactive)</span>}</li>)}
            </ul>
          )}
        </Card>
        <Card title="Reports to">
          {canAssign ? <ManagerForm userId={member.id} staff={colleagues.map(({ id, name }) => ({ id, name }))} current={member.manager?.id} />
            : <p className="text-sm">{member.manager?.name ?? <span className="text-muted">Nobody</span>}</p>}
        </Card>
        <MfaCard userId={member.id} email={member.email} status={mfa} canReset={canResetMfa} />
      </div>
    </div>
  );
}
