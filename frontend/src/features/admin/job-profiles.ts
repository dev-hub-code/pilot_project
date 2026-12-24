import type { Role } from "@/types/auth";

/**
 * What people are hired to do, as sets of existing roles. Access still comes only from the roles: a profile is a
 * shorter way to pick them, and what it can do is read from the roles as they are now.
 */
export interface JobProfile {
  key: string;
  title: string;
  summary: string;
  roles: readonly string[];
}

export const JOB_PROFILES: readonly JobProfile[] = [
  { key: "support", title: "Customer support", summary: "Answers investors' tickets", roles: ["SUPPORT_EXECUTIVE"] },
  { key: "payments", title: "Payment officer", summary: "Checks and confirms investors' payments", roles: ["PAYMENT_EXECUTIVE"] },
  { key: "withdrawals", title: "Withdrawal officer", summary: "Reviews and approves withdrawals", roles: ["WITHDRAWAL_OFFICER"] },
  { key: "payouts", title: "Payout operator", summary: "Pays approved withdrawals and payouts", roles: ["WITHDRAWAL_EXECUTIVE", "PAYOUT_EXECUTIVE"] },
  { key: "finance", title: "Finance manager", summary: "Oversees money and company accounts", roles: ["FINANCE_MANAGER"] },
  { key: "compliance", title: "Compliance manager", summary: "Verifies identities and bank accounts", roles: ["COMPLIANCE_MANAGER"] },
  { key: "administrator", title: "Administrator", summary: "Manages staff, roles and settings", roles: ["PLATFORM_ADMIN"] },
];

/** The abilities worth naming, each by the permission that gives it. */
const ABILITIES: readonly (readonly [permission: string, ability: string])[] = [
  ["SUPPORT_TICKET_MANAGE", "Answer support tickets"],
  ["USER_VIEW", "See investors' accounts"],
  ["KYC_REVIEW", "Verify identities"],
  ["BANK_ACCOUNT_VERIFY", "Verify investors' bank accounts"],
  ["PAYMENT_CONFIRM", "Confirm payments"],
  ["WITHDRAWAL_VIEW", "See withdrawals"],
  ["WITHDRAWAL_APPROVE", "Approve withdrawals"],
  ["WITHDRAWAL_PROCESS", "Pay withdrawals"],
  ["PAYOUT_PROCESS", "Run investor payouts"],
  ["FINANCE_VIEW", "See finance figures"],
  ["FINANCE_ADJUST", "Adjust the ledger"],
  ["COMPANY_BANK_ACCOUNT_MANAGE", "Change company bank accounts"],
  ["USER_ROLE_ASSIGN", "Give staff their access"],
  ["SYSTEM_SETTINGS_MANAGE", "Change platform settings"],
];

/** The profiles whose roles all exist here. */
export function availableProfiles(roles: readonly Role[]): JobProfile[] {
  const names = new Set(roles.map((r) => r.name));
  return JOB_PROFILES.filter((p) => p.roles.every((r) => names.has(r)));
}

/** The profile that is exactly these roles, if any. */
export function profileOf(profiles: readonly JobProfile[], roles: readonly string[]): JobProfile | undefined {
  return profiles.find((p) => p.roles.length === roles.length && p.roles.every((r) => roles.includes(r)));
}

export function abilities(profile: JobProfile, roles: readonly Role[]): { can: string[]; cannot: string[] } {
  const held = new Set(roles.filter((r) => profile.roles.includes(r.name)).flatMap((r) => r.permissions));
  return {
    can: ABILITIES.filter(([p]) => held.has(p)).map(([, a]) => a),
    cannot: ABILITIES.filter(([p]) => !held.has(p)).map(([, a]) => a),
  };
}
