import type { StaffMember } from "@/types/admin-portal";
import type { Role } from "@/types/auth";

/** The new role closest to each retired one. Only a suggestion: whoever changes the role compares the access first. */
const SUGGESTED: Record<string, string> = {
  FINANCE_MANAGER: "HO_FINANCE_MANAGER",
  FINANCE_APPROVER: "HO_FINANCE_MANAGER",
  PAYMENT_EXECUTIVE: "HO_PAYMENT_EXECUTIVE",
  WITHDRAWAL_OFFICER: "HO_WITHDRAWAL_EXECUTIVE",
  WITHDRAWAL_EXECUTIVE: "HO_WITHDRAWAL_EXECUTIVE",
  PAYOUT_EXECUTIVE: "HO_FINANCE_EXECUTIVE",
  ACCOUNTS_EXECUTIVE: "HO_ACCOUNTS_EXECUTIVE",
  FINANCIAL_ANALYST: "HO_ACCOUNTS_EXECUTIVE",
  KYC_EXECUTIVE: "HO_COMPLIANCE_EXECUTIVE",
  BANK_VERIFICATION_EXECUTIVE: "HO_COMPLIANCE_EXECUTIVE",
  COMPLIANCE_MANAGER: "HO_COMPLIANCE_EXECUTIVE",
  COMPLIANCE_AUDITOR: "HO_AUDITOR",
  BI_MANAGER: "HO_AUDITOR",
  BUSINESS_ANALYST: "HO_AUDITOR",
  SUPPORT_EXECUTIVE: "HO_SUPPORT_EXECUTIVE",
  SENIOR_SUPPORT_EXECUTIVE: "HO_SUPPORT_EXECUTIVE",
  SUPPORT_MANAGER: "HO_OPERATIONS_MANAGER",
  INVESTOR_RELATIONS_MANAGER: "HO_OPERATIONS_MANAGER",
  INVESTOR_RELATIONS_SUPERVISOR: "HO_OPERATIONS_MANAGER",
  INVESTMENT_MANAGER: "HO_OPERATIONS_MANAGER",
  SALES_MANAGER: "HO_OPERATIONS_MANAGER",
  CRM_ADMINISTRATOR: "HO_OPERATIONS_MANAGER",
  PARTNER_MANAGER: "HO_OPERATIONS_MANAGER",
  INVESTOR_ONBOARDING_EXECUTIVE: "BRANCH_RELATIONSHIP_MANAGER",
  INVESTOR_RELATIONS_EXECUTIVE: "BRANCH_RELATIONSHIP_MANAGER",
  SALES_EXECUTIVE: "BRANCH_RELATIONSHIP_MANAGER",
};

export interface OldRoleHolder {
  person: StaffMember;
  old: string[];
  /** The roles to consider instead; empty when no new role does the same work. */
  suggested: string[];
}

/** Everyone who still has a retired role. */
export function oldRoleHolders(staff: readonly StaffMember[], roles: readonly Role[]): OldRoleHolder[] {
  const retired = new Set(roles.filter((r) => r.retired).map((r) => r.name));
  const existing = new Set(roles.map((r) => r.name));
  return staff.map((person) => {
    const old = person.roles.filter((r) => retired.has(r));
    const suggested = old.flatMap((r) => SUGGESTED[r] ?? []).filter((r) => existing.has(r));
    return { person, old, suggested: [...new Set(suggested)] };
  }).filter((h) => h.old.length > 0);
}

/** Branch employees who were given no branch, so they see nothing. */
export function withoutBranch(staff: readonly StaffMember[], roles: readonly Role[]): StaffMember[] {
  const branchRoles = new Set(roles.filter((r) => r.branchRole).map((r) => r.name));
  return staff.filter((s) => s.branches.length === 0 && s.roles.some((r) => branchRoles.has(r)));
}
