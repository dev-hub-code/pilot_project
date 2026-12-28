import type { Metadata } from "next";
import { Building2, MapPin, PauseCircle, Pencil, Plus, UserRound, Users } from "lucide-react";
import Link from "next/link";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { PageHeader } from "@/components/ui/page-header";
import { StatusBadge } from "@/components/ui/status-badge";
import { BranchDetailsForm } from "@/features/admin/branch-form";
import { ConfigPanel, HowItWorks } from "@/features/admin/config-ui";
import { ConfirmForm } from "@/features/admin/decision-forms";
import { setBranchActiveAction } from "@/features/admin/branch-actions";
import { authFetch } from "@/lib/server/auth/session";
import type { Branch } from "@/types/branch";

export const metadata: Metadata = { title: "Branches" };

/** Head Office and the company's branches: where employees work, and which investors belong to each. */
export default async function BranchesPage() {
  const denied = await deniedUnlessInMenu("/platform/branches");
  if (denied) return denied;
  const branches = await authFetch<Branch[]>("/api/v1/admin/branches");

  return (
    <div className="space-y-6">
    <PageHeader title="Branches" description="Head Office and your branches. Branch employees see only their own branch's investors and records." />
    <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_320px]">
      <div className="min-w-0 space-y-4">
          <ul className="grid gap-4 xl:grid-cols-2">
            {branches.map((b) => (
              <li key={b.id} className={`flex flex-col rounded-2xl border border-border bg-surface shadow-sm ${b.active ? "" : "border-dashed opacity-80"}`}>
                <div className="flex items-start justify-between gap-3 p-5">
                  <div className="flex min-w-0 items-start gap-3">
                    <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-gold/10 text-gold-text"><MapPin className="size-5" /></span>
                    <div className="min-w-0 text-sm">
                      <p className="text-base font-semibold break-words">{b.name} <span className="font-mono text-xs font-normal text-muted">{b.code}</span></p>
                      <p className="whitespace-pre-line text-muted">{b.address}</p>
                      {(b.city || b.district || b.state) && <p className="text-muted">{[b.city, b.district, b.state].filter(Boolean).join(", ")}</p>}
                      {b.contactPhone && <p className="text-muted">{b.contactPhone}</p>}
                      <p className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted">
                        <span className="inline-flex items-center gap-1"><Users aria-hidden="true" className="size-3.5" /> {b.headOffice ? "All Head Office staff" : `${b.staff} staff`}</span>
                        <Link href={`/platform/users?branch=${b.id}`} className="inline-flex items-center gap-1 text-gold-text hover:underline">
                          <UserRound aria-hidden="true" className="size-3.5" /> {b.investors} {b.investors === 1 ? "investor" : "investors"}
                        </Link>
                      </p>
                    </div>
                  </div>
                  <StatusBadge tone={b.active ? "success" : "neutral"}>{b.active ? "Active" : "Inactive"}</StatusBadge>
                </div>
                  <div className="mt-auto flex flex-wrap items-start gap-3 border-t border-border p-4">
                    <details className="group min-w-0 flex-1 basis-full">
                      <summary className="inline-flex cursor-pointer list-none items-center gap-1.5 text-sm font-medium text-gold-text marker:hidden">
                        <Pencil aria-hidden="true" className="size-4" /> <span className="group-open:hidden">Edit details</span><span className="hidden group-open:inline">Close editing</span>
                      </summary>
                      <div className="pt-4"><BranchDetailsForm branch={b} /></div>
                    </details>
                    {!b.headOffice && <ConfirmForm action={setBranchActiveAction.bind(null, b.id, !b.active)}
                      submitLabel={b.active ? "Deactivate" : "Activate"} variant={b.active ? "secondary" : "primary"}
                      confirm={b.active ? `Deactivate ${b.name}? No one new can be put there; the people already there stay until you move them.`
                        : `Activate ${b.name} again?`} />}
                  </div>
              </li>
            ))}
          </ul>
        <ConfigPanel icon={Plus} title="Add a branch" description="Its name must be different from the other branches'.">
          <BranchDetailsForm />
        </ConfigPanel>
      </div>
      <HowItWorks points={[
        { icon: Building2, text: "Head Office employees see every branch and approve all payments and withdrawals." },
        { icon: Users, text: "Branch employees work at one or several branches, set with their job in Staff Management." },
        { icon: UserRound, text: "Network investors always have a branch: Head Office unless another is chosen. Online investors can be given one." },
        { icon: PauseCircle, text: "Nobody new is put at an inactive branch. The people already there stay until you move them." },
      ]} />
    </div>
    </div>
  );
}
