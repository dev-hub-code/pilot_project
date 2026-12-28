import type { Role } from "@/types/auth";
import { readableCode } from "./role-labels";

export type Office = "HEAD_OFFICE" | "BRANCH";

/** One of the company's employee roles, as offered when hiring. What it can do is read from the role as it is now. */
export interface Job {
  role: string;
  title: string;
  summary: string;
  office: Office;
}

const JOBS: readonly Job[] = [
  { role: "HO_OPERATIONS_MANAGER", title: "Operations Manager", summary: "Runs branches, investors, leads and support", office: "HEAD_OFFICE" },
  { role: "HO_FINANCE_MANAGER", title: "Finance Manager", summary: "Approves withdrawals, branch cash and corrections", office: "HEAD_OFFICE" },
  { role: "HO_PAYMENT_EXECUTIVE", title: "Payment Executive", summary: "Checks and confirms investors' payments", office: "HEAD_OFFICE" },
  { role: "HO_WITHDRAWAL_EXECUTIVE", title: "Withdrawal Executive", summary: "Reviews withdrawal requests and forwards them for approval", office: "HEAD_OFFICE" },
  { role: "HO_FINANCE_EXECUTIVE", title: "Finance Executive", summary: "Pays approved withdrawals and sends cash to branches", office: "HEAD_OFFICE" },
  { role: "HO_ACCOUNTS_EXECUTIVE", title: "Accounts Executive", summary: "Keeps the books and confirms branch deposits", office: "HEAD_OFFICE" },
  { role: "HO_COMPLIANCE_EXECUTIVE", title: "Compliance Executive", summary: "Verifies identities and bank accounts", office: "HEAD_OFFICE" },
  { role: "HO_SUPPORT_EXECUTIVE", title: "Support Executive", summary: "Answers investors' tickets", office: "HEAD_OFFICE" },
  { role: "HO_AUDITOR", title: "Auditor", summary: "Sees records across the company", office: "HEAD_OFFICE" },
  { role: "SUPER_ADMIN", title: "Super Admin", summary: "Manages staff, branches, products and settings", office: "HEAD_OFFICE" },
  { role: "BRANCH_MANAGER", title: "Branch Manager", summary: "Looks after the branch, its people and its cash", office: "BRANCH" },
  { role: "BRANCH_FINANCE_EXECUTIVE", title: "Branch Finance Executive", summary: "Looks up the branch's investors, withdrawals and cash", office: "BRANCH" },
  { role: "BRANCH_RELATIONSHIP_MANAGER", title: "Branch Relationship Manager", summary: "Looks after the branch's investors and leads", office: "BRANCH" },
];

/** The abilities worth naming, each by the permission that gives it. */
const ABILITIES: readonly (readonly [permission: string, ability: string])[] = [
  ["USER_VIEW", "See investors' accounts"],
  ["INVESTOR_CARE", "Follow up with investors and write notes"],
  ["LEAD_UPDATE", "Work on leads"],
  ["ORDER_VIEW", "See orders and agreements"],
  ["WITHDRAWAL_VIEW", "See withdrawals"],
  ["STAFF_ACCOUNT_VIEW", "See employees"],
  ["SUPPORT_TICKET_MANAGE", "Answer support tickets"],
  ["KYC_REVIEW", "Verify identities"],
  ["BANK_ACCOUNT_VERIFY", "Verify investors' bank accounts"],
  ["PAYMENT_CONFIRM", "Confirm payments"],
  ["WITHDRAWAL_REVIEW", "Review withdrawals"],
  ["WITHDRAWAL_APPROVE", "Approve withdrawals"],
  ["WITHDRAWAL_PROCESS", "Pay withdrawals"],
  ["BRANCH_CASH_MANAGE", "Handle their own office's cash"],
  ["BRANCH_CASH_DESK", "Take and pay investors' cash at their own office"],
  ["BRANCH_CASH_APPROVE", "Approve branch cash and set limits"],
  ["BRANCH_DAY_CLOSE", "Count the cash and close the day at their own office"],
  ["BRANCH_DAY_REVIEW", "Accept branches' daily closings"],
  ["BRANCH_REPORT_VIEW", "See the reports of their own branches"],
  ["BRANCH_DEPOSIT_CONFIRM", "Confirm branches' bank deposits"],
  ["PAYOUT_PROCESS", "Run investor payouts"],
  ["FINANCE_VIEW", "See finance figures"],
  ["FINANCE_ADJUST", "Adjust the ledger"],
  ["COMPANY_BANK_ACCOUNT_MANAGE", "Change company bank accounts"],
  ["INVESTOR_BRANCH_ASSIGN", "Move investors between branches"],
  ["BRANCH_MANAGE", "Add and change branches"],
  ["USER_ROLE_ASSIGN", "Give staff their access"],
  ["SYSTEM_SETTINGS_MANAGE", "Change platform settings"],
];

/** The jobs whose role exists here. */
export function availableJobs(roles: readonly Role[]): Job[] {
  const names = new Set(roles.map((r) => r.name));
  return JOBS.filter((j) => names.has(j.role));
}

/** The job these roles are, if they are exactly one. */
export function jobOf(jobs: readonly Job[], roles: readonly string[]): Job | undefined {
  return roles.length === 1 ? jobs.find((j) => j.role === roles[0]) : undefined;
}

function permissionsOf(names: readonly string[], roles: readonly Role[]): Set<string> {
  return new Set(roles.filter((r) => names.includes(r.name)).flatMap((r) => r.permissions));
}

export function abilities(job: Job, roles: readonly Role[]): { can: string[]; cannot: string[] } {
  const held = permissionsOf([job.role], roles);
  return {
    can: ABILITIES.filter(([p]) => held.has(p)).map(([, a]) => a),
    cannot: ABILITIES.filter(([p]) => !held.has(p)).map(([, a]) => a),
  };
}

/** Every permission someone gains and loses by going from one set of roles to another. */
export function accessChange(from: readonly string[], to: readonly string[], roles: readonly Role[]): { gains: string[]; loses: string[] } {
  const before = permissionsOf(from, roles);
  const after = permissionsOf(to, roles);
  const names = new Map(ABILITIES);
  const label = (p: string) => names.get(p) ?? readableCode(p);
  return {
    gains: [...after].filter((p) => !before.has(p)).map(label).sort(),
    loses: [...before].filter((p) => !after.has(p)).map(label).sort(),
  };
}
