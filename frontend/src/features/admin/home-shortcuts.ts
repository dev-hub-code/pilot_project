import { Permission as P } from "@/lib/permissions";

/** What people open first in their job; each shows to whoever holds its permission. */
const SHORTCUTS: readonly { label: string; href: string; needs: string }[] = [
  { label: "Cash desk", href: "/platform/branch-cash/desk", needs: P.BRANCH_CASH_DESK },
  { label: "Cash book", href: "/platform/branch-cash", needs: P.BRANCH_CASH_MANAGE },
  { label: "Record an expense or transfer", href: "/platform/branch-cash/movements", needs: P.BRANCH_CASH_MANAGE },
  { label: "Daily closing", href: "/platform/branch-cash/closings", needs: P.BRANCH_CASH_MANAGE },
  { label: "Branches by day", href: "/platform/branch-cash/days", needs: P.BRANCH_DAY_REVIEW },
  { label: "Payments", href: "/platform/payments", needs: P.PAYMENT_CONFIRM },
  { label: "Withdrawals", href: "/platform/withdrawals", needs: P.WITHDRAWAL_REVIEW },
  { label: "Withdrawals", href: "/platform/withdrawals", needs: P.WITHDRAWAL_APPROVE },
  { label: "Approvals", href: "/platform/approvals", needs: P.APPROVAL_DECIDE },
  { label: "Payouts", href: "/platform/withdrawals?stage=ready", needs: P.WITHDRAWAL_PROCESS },
  { label: "KYC and bank accounts", href: "/platform/verification", needs: P.KYC_REVIEW },
  { label: "Follow-ups", href: "/platform/follow-ups", needs: P.INVESTOR_CARE },
  { label: "Maturities", href: "/platform/maturities", needs: P.INVESTOR_CARE },
  { label: "Branches", href: "/platform/branches", needs: P.BRANCH_MANAGE },
  { label: "Support tickets", href: "/platform/support", needs: P.SUPPORT_TICKET_MANAGE },
  { label: "Audit logs", href: "/platform/audit", needs: P.AUDIT_VIEW },
  { label: "Reports", href: "/platform/reports", needs: P.REPORT_VIEW },
  { label: "Branch reports", href: "/platform/reports", needs: P.BRANCH_REPORT_VIEW },
];

/** At most eight, each page once. */
export function shortcutsFor(permissions: readonly string[]) {
  const mine = SHORTCUTS.filter((s) => permissions.includes(s.needs));
  return mine.filter((s, i) => mine.findIndex((other) => other.href === s.href) === i).slice(0, 8);
}
