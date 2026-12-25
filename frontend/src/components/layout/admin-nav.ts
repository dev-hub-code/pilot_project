import { Permission, hasPermission } from "@/lib/permissions";
import type { MenuLink, MenuSection } from "@/components/layout/account-menu";

/** One entry of the admin menu. Navigation mirrors permissions for convenience only; the API enforces them. */
export interface NavItem {
  id: string;
  label: string;
  href: string;
  icon: string;
  category: string;
  /** The name in breadcrumbs, when the menu label alone would be unclear there. */
  crumb?: string;
  /** Holding any one of these shows the item. */
  requires: readonly string[];
}

const P = Permission;

/** The whole admin menu, in display order. Items and groups a viewer may not open are left out. */
export const ADMIN_NAV: readonly NavItem[] = [
  { id: "dashboard", label: "Dashboard", href: "/platform", icon: "dashboard", category: "Dashboard", requires: [] },

  { id: "products", label: "Investment Products", href: "/platform/products", icon: "package", category: "Operations", requires: [P.INVESTMENT_VIEW] },
  { id: "orders", label: "Orders & Agreements", href: "/platform/orders", icon: "file", category: "Operations", requires: [P.ORDER_VIEW] },
  { id: "approvals", label: "Approvals", href: "/platform/approvals", icon: "stamp", category: "Operations", requires: [P.APPROVAL_VIEW, P.APPROVAL_DECIDE] },
  { id: "reports", label: "Reports", href: "/platform/reports", icon: "chart", category: "Operations", requires: [P.REPORT_VIEW, P.REPORT_GENERATE, P.BRANCH_REPORT_VIEW] },

  { id: "investors", label: "Investor Management", href: "/platform/users", icon: "users", category: "Investors", requires: [P.USER_VIEW] },
  { id: "invite-investor", label: "Invite Investor", href: "/platform/invite-investor", icon: "mail", category: "Investors", requires: [] },
  { id: "follow-ups", label: "Follow-ups", href: "/platform/follow-ups", icon: "tasks", category: "Investors", requires: [P.INVESTOR_CARE] },
  { id: "maturities", label: "Maturities", href: "/platform/maturities", icon: "history", category: "Investors", requires: [P.INVESTOR_CARE] },
  { id: "verification", label: "KYC & Bank Verification", href: "/platform/verification", icon: "check", category: "Investors", requires: [P.KYC_REVIEW, P.BANK_ACCOUNT_VERIFY] },
  { id: "leads", label: "CRM & Leads", href: "/platform/leads", icon: "target", category: "Investors", requires: [P.LEAD_VIEW] },
  { id: "referrals", label: "Referral Management", href: "/platform/downlines", icon: "network", category: "Investors", requires: [P.REFERRAL_TREE_MANAGE] },

  { id: "payments", label: "Payments", href: "/platform/payments", icon: "card", category: "Finance", requires: [P.FINANCE_VIEW, P.PAYMENT_CONFIRM, P.PAYMENT_SEARCH] },
  // Who only records payouts sees just the Processing stage there.
  { id: "withdrawals", label: "Withdrawals", href: "/platform/withdrawals", icon: "wallet", category: "Finance", requires: [P.WITHDRAWAL_VIEW, P.WITHDRAWAL_PROCESS, P.FINANCE_TASK_PROCESS] },
  { id: "unmatched-receipts", label: "Unmatched Receipts", href: "/platform/payments/unmatched", icon: "inbox", category: "Finance", requires: [P.FINANCE_VIEW, P.PAYMENT_CONFIRM] },
  { id: "payouts", label: "Investor Payouts", href: "/platform/payouts", icon: "coins", category: "Finance", requires: [P.FINANCE_VIEW, P.PAYOUT_PROCESS, P.PAYOUT_VIEW] },
  { id: "commissions", label: "Referral Commissions", href: "/platform/referrals", icon: "percent", category: "Finance", requires: [P.FINANCE_VIEW] },
  { id: "branch-cash", label: "Branch Cash", href: "/platform/branch-cash", icon: "coins", category: "Finance", requires: [P.BRANCH_CASH_VIEW] },
  { id: "branch-days", label: "Branches by Day", href: "/platform/branch-cash/days", icon: "building", category: "Finance", requires: [P.BRANCH_CASH_VIEW] },
  { id: "cash-desk", label: "Cash Desk", href: "/platform/branch-cash/desk", icon: "card", category: "Finance", requires: [P.BRANCH_CASH_DESK] },
  { id: "cash-movements", label: "Cash Movements", href: "/platform/branch-cash/movements", icon: "wallet", category: "Finance", requires: [P.BRANCH_CASH_VIEW] },
  { id: "daily-closing", label: "Daily Closing", href: "/platform/branch-cash/closings", icon: "scale", category: "Finance", requires: [P.BRANCH_CASH_VIEW] },
  { id: "ledger", label: "Financial Ledger", href: "/platform/ledger", icon: "book", category: "Finance", requires: [P.FINANCE_VIEW, P.LEDGER_VIEW] },
  { id: "reconciliation", label: "Reconciliation", href: "/platform/reconciliation", icon: "scale", category: "Finance", requires: [P.FINANCE_VIEW] },

  { id: "staff", label: "Staff Management", href: "/platform/staff", icon: "badge", category: "Team", requires: [P.STAFF_ACCOUNT_VIEW, P.USER_ROLE_ASSIGN] },
  { id: "branches", label: "Branches", href: "/platform/branches", icon: "building", category: "Team", requires: [P.BRANCH_MANAGE] },
  { id: "departments", label: "Departments", href: "/platform/departments", icon: "building", category: "Team", requires: [P.DEPARTMENT_VIEW, P.DEPARTMENT_MANAGE] },
  { id: "roles", label: "Roles", href: "/platform/roles", icon: "shield", category: "Team", requires: [P.ROLE_VIEW] },
  { id: "permissions", label: "Permissions", href: "/platform/permissions", icon: "key", category: "Team", requires: [P.ROLE_VIEW] },
  { id: "demo", label: "Demo Accounts", href: "/platform/demo-accounts", icon: "user", category: "Team", requires: [P.DEMO_ACCOUNT_MANAGE] },

  { id: "support", label: "Support Tickets", href: "/platform/support", icon: "life", category: "Support", requires: [P.SUPPORT_TICKET_VIEW, P.FINANCE_TICKET_HANDLE] },
  // Reached from the support area too. System settings managers may use both pages as well.
  { id: "knowledge-base", label: "Knowledge Base", href: "/platform/support/knowledge-base", icon: "book", category: "Support", requires: [P.KNOWLEDGE_BASE_MANAGE, P.SYSTEM_SETTINGS_MANAGE] },
  { id: "support-settings", label: "Support Settings", href: "/platform/support/settings", icon: "settings", category: "Support", requires: [P.SUPPORT_CONFIG_MANAGE, P.SYSTEM_SETTINGS_MANAGE] },
  { id: "announcements", label: "Announcements", href: "/platform/announcements", icon: "megaphone", category: "Support", requires: [P.ANNOUNCEMENT_MANAGE] },

  // The config pages are in the same order as the tabs of Platform config (configTabs below). The overview shows to
  // anyone who may open any of them.
  { id: "config-overview", label: "Overview", crumb: "Platform Configuration", href: "/platform/platform-config", icon: "dashboard", category: "Settings",
    requires: [P.WITHDRAWAL_PROCESS, P.PAYOUT_PROCESS, P.SYSTEM_SETTINGS_MANAGE, P.FINANCE_VIEW, P.REFERRAL_CONFIG_MANAGE,
      P.COMPANY_BANK_ACCOUNT_MANAGE, P.COMPANY_BANK_ACCOUNT_VIEW, P.TERMS_MANAGE, P.AGREEMENT_TEMPLATE_MANAGE] },
  { id: "config-withdrawals", label: "Withdrawal Configuration", href: "/platform/platform-config/withdrawals", icon: "settings", category: "Settings", requires: [P.WITHDRAWAL_PROCESS] },
  { id: "config-returns", label: "Return Configuration", href: "/platform/platform-config/returns", icon: "settings", category: "Settings",
    requires: [P.PAYOUT_PROCESS, P.SYSTEM_SETTINGS_MANAGE, P.FINANCE_VIEW] },
  { id: "config-referrals", label: "Referral Configuration", href: "/platform/platform-config/referral-rates", icon: "settings", category: "Settings",
    requires: [P.FINANCE_VIEW, P.REFERRAL_CONFIG_MANAGE] },
  { id: "payment-gateway", label: "Payment Gateway", href: "/platform/platform-config/payment-gateway", icon: "card", category: "Settings",
    requires: [P.SYSTEM_SETTINGS_MANAGE, P.FINANCE_VIEW] },
  { id: "bank-accounts", label: "Company Bank Accounts", href: "/platform/platform-config/company-accounts", icon: "bank", category: "Settings",
    requires: [P.FINANCE_VIEW, P.COMPANY_BANK_ACCOUNT_MANAGE, P.COMPANY_BANK_ACCOUNT_VIEW] },
  { id: "terms", label: "Terms & Conditions", href: "/platform/platform-config/terms", icon: "file", category: "Settings", requires: [P.TERMS_MANAGE] },
  { id: "privacy", label: "Privacy Notice", href: "/platform/platform-config/privacy", icon: "shield", category: "Settings", requires: [P.TERMS_MANAGE] },
  { id: "agreement", label: "Agreement Templates", href: "/platform/platform-config/agreement", icon: "file", category: "Settings", requires: [P.AGREEMENT_TEMPLATE_MANAGE] },
  { id: "privacy-requests", label: "Privacy Requests", href: "/platform/privacy-requests", icon: "shield", category: "Settings", requires: [P.PRIVACY_REQUEST_MANAGE] },
  { id: "breach-notices", label: "Breach Notices", href: "/platform/breach-notices", icon: "megaphone", category: "Settings", requires: [P.BREACH_NOTICE_SEND] },
  { id: "security", label: "Security Dashboard", href: "/platform/security", icon: "shield", category: "Settings", requires: [P.AUDIT_VIEW, P.SECURITY_VIEW] },
  { id: "audit", label: "Audit Logs", href: "/platform/audit", icon: "history", category: "Settings", requires: [P.AUDIT_VIEW] },
];

const visible = (item: NavItem, permissions: readonly string[]) =>
  item.requires.length === 0 || item.requires.some((p) => hasPermission(permissions, p));

/** The menu for a viewer, grouped by category; empty categories are left out. */
export function adminNavSections(permissions: readonly string[]): MenuSection[] {
  const sections = new Map<string, MenuLink[]>();
  for (const item of ADMIN_NAV) {
    if (!visible(item, permissions)) continue;
    const links = sections.get(item.category) ?? [];
    links.push({ href: item.href, label: item.label, icon: item.icon });
    sections.set(item.category, links);
  }
  return [...sections].map(([label, links]) => ({ label, links }));
}

/** The tabs of Platform config the viewer may open. */
export function configTabs(permissions: readonly string[]): MenuLink[] {
  const can = (permission: string) => hasPermission(permissions, permission);
  return [
    { href: "/platform/platform-config/withdrawals", label: "Withdrawals", show: can(P.WITHDRAWAL_PROCESS) },
    { href: "/platform/platform-config/returns", label: "Returns credit",
      show: can(P.PAYOUT_PROCESS) || can(P.SYSTEM_SETTINGS_MANAGE) || can(P.FINANCE_VIEW) },
    { href: "/platform/platform-config/referral-rates", label: "Referral rates",
      show: can(P.FINANCE_VIEW) || can(P.REFERRAL_CONFIG_MANAGE) },
    { href: "/platform/platform-config/payment-gateway", label: "Payment gateway",
      show: can(P.SYSTEM_SETTINGS_MANAGE) || can(P.FINANCE_VIEW) },
    { href: "/platform/platform-config/company-accounts", label: "Company accounts",
      show: can(P.FINANCE_VIEW) || can(P.COMPANY_BANK_ACCOUNT_MANAGE) || can(P.COMPANY_BANK_ACCOUNT_VIEW) },
    { href: "/platform/platform-config/terms", label: "Terms", show: can(P.TERMS_MANAGE) },
    { href: "/platform/platform-config/privacy", label: "Privacy", show: can(P.TERMS_MANAGE) },
    { href: "/platform/platform-config/agreement", label: "Agreement", show: can(P.AGREEMENT_TEMPLATE_MANAGE) },
  ].filter((item) => item.show).map(({ href, label }) => ({ href, label }));
}
