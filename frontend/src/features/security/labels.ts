import type { AuditCategory, UserRef } from "@/types/security";
import { humanize } from "@/utils/format";

export const CATEGORY_LABEL: Record<AuditCategory, string> = {
  SIGN_IN: "Sign-in & passwords",
  ACCESS_CONTROL: "Access control",
  SENSITIVE_DATA: "Sensitive data access",
  VERIFICATION: "KYC & bank verification",
  MONEY: "Money",
  OPERATIONS: "Operations",
};

/**
 * The actions in each category, mirroring AuditAction and AuditCategory in the backend (which decides
 * the category; this list only fills the action filter).
 */
export const ACTIONS_BY_CATEGORY: Record<AuditCategory, readonly string[]> = {
  SIGN_IN: ["USER_REGISTERED", "EMAIL_VERIFIED", "EMAIL_VERIFICATION_SENT", "PASSWORD_RESET_REQUESTED", "PASSWORD_RESET",
    "LOGIN", "LOGIN_FAILED", "ACCOUNT_LOCKED", "LOGOUT", "LOGOUT_ALL", "TOKEN_REFRESH_REUSE_DETECTED", "PASSWORD_CHANGE",
    "TEMPORARY_PASSWORD_ISSUED", "MFA_ENROLLED", "MFA_VERIFICATION_FAILED", "MFA_RECOVERY_CODE_USED",
    "MFA_RESET_REQUESTED", "MFA_DISABLED"],
  ACCESS_CONTROL: ["ROLE_CREATED", "ROLE_UPDATED", "ROLE_DELETED", "USER_ROLES_CHANGED", "STAFF_BRANCHES_CHANGED", "STAFF_MANAGER_CHANGED", "STAFF_ACCOUNT_CREATED",
    "USER_SUSPENDED", "USER_REACTIVATED", "USER_DISABLED", "USER_ENABLED", "INVESTOR_CLASSIFIED", "MFA_RESET"],
  SENSITIVE_DATA: ["KYC_DOCUMENT_VIEWED", "KYC_SUBMISSION_VIEWED", "BANK_ACCOUNT_PROOF_VIEWED", "TICKET_ATTACHMENT_VIEWED",
    "USER_PROFILE_VIEWED", "LEAD_VIEWED", "NOMINEE_VIEWED", "PERSONAL_DATA_EXPORTED", "REPORT_GENERATED", "AUDIT_LOG_EXPORTED", "AUDIT_LOG_PURGED"],
  VERIFICATION: ["KYC_SUBMITTED", "KYC_DOCUMENT_UPLOADED", "KYC_APPROVED", "KYC_REJECTED", "BANK_ACCOUNT_ADDED",
    "BANK_ACCOUNT_REMOVED", "BANK_ACCOUNT_PRIMARY_CHANGED", "BANK_ACCOUNT_VERIFIED", "BANK_ACCOUNT_REJECTED",
    "BANK_ACCOUNT_CHANGE_REQUESTED", "BANK_ACCOUNT_CHANGED", "KYC_ASSIGNED", "KYC_UNASSIGNED", "BANK_ACCOUNT_ASSIGNED",
    "BANK_ACCOUNT_UNASSIGNED"],
  MONEY: ["PAYMENT_STARTED", "PAYMENT_DETAILS_SUBMITTED", "PAYMENT_SUCCEEDED", "PAYMENT_FAILED", "PAYMENT_REJECTED",
    "PAYMENT_REFUND_REQUIRED", "PAYMENT_REFUNDED", "PAYMENT_UNMATCHED_RECEIVED", "PAYMENT_UNMATCHED_RESOLVED",
    "PAYMENT_GATEWAY_SETTINGS_CHANGED", "INVOICE_ISSUED", "PAYOUT_PAID", "PAYOUT_DAY_CHANGED", "RENT_CREDIT_INTERVAL_CHANGED",
    "RENT_RATE_TIERS_CHANGED", "MINIMUM_ORDER_CHANGED",
    "COMPANY_BANK_ACCOUNT_CREATED", "COMPANY_BANK_ACCOUNT_UPDATED", "COMPANY_BANK_ACCOUNT_ACTIVATED",
    "COMPANY_BANK_ACCOUNT_DEACTIVATED", "RENTAL_RECORDED", "RENTAL_DISTRIBUTED", "RENTAL_REJECTED",
    "LEDGER_ADJUSTMENT_POSTED", "REFERRAL_RATES_SCHEDULED", "REFERRAL_RATES_CANCELLED", "REFERRAL_COMMISSIONS_PAID",
    "REFERRAL_MOVED", "INVESTOR_TYPE_CHANGED", "EARLY_EXIT_REQUESTED", "EARLY_EXIT_OFFERED", "EARLY_EXIT_ACCEPTED", "EARLY_EXIT_DECLINED",
    "EARLY_EXIT_REJECTED", "HOLDING_EXITED", "BRANCH_CASH_REQUESTED", "BRANCH_CASH_APPROVED", "BRANCH_CASH_REJECTED", "BRANCH_CASH_CANCELLED",
    "BRANCH_CASH_SENT", "BRANCH_CASH_RECEIVED", "BRANCH_CASH_MISMATCH", "BRANCH_CASH_SETTLED",
    "BRANCH_EXPENSE_PAID", "BRANCH_CASH_LIMIT_CHANGED", "INVESTOR_CASH_MOVED", "BRANCH_DAY_CLOSED", "BRANCH_DAY_ACCEPTED",
    "BRANCH_DAY_SETTLED", "BRANCH_DAY_REOPENED", "INVESTOR_CASH_RECEIVED",
    "INVESTOR_CASH_PAID", "INVESTOR_CASH_REFUNDED", "PAYMENT_REFUND_AUTHORIZED",
    "WITHDRAWAL_REQUESTED", "WITHDRAWAL_CANCELLED", "WITHDRAWAL_APPROVED", "WITHDRAWAL_REJECTED", "WITHDRAWAL_PAID",
    "WITHDRAWAL_FAILED", "WITHDRAWAL_BATCH_CREATED", "WITHDRAWAL_BATCH_CANCELLED", "WITHDRAWAL_BATCH_EXPORTED",
    "WITHDRAWAL_BATCH_SENT", "WITHDRAWAL_BATCH_CLOSED", "WITHDRAWAL_BATCH_RECONCILED", "WITHDRAWAL_DAY_CHANGED",
    "SCHEDULED_WITHDRAWALS_RUN", "WITHDRAWAL_RUN_APPROVED", "WITHDRAWAL_RUN_REJECTED", "WITHDRAWAL_RETURNED", "WITHDRAWAL_SETTINGS_CHANGED", "WITHDRAWAL_REVIEW_STARTED",
    "WITHDRAWAL_REVIEW_RELEASED", "WITHDRAWAL_REVIEWED", "WITHDRAWAL_SENT_BACK", "WITHDRAWAL_ON_HOLD", "WITHDRAWAL_INFO_REQUESTED", "WITHDRAWAL_INFO_PROVIDED",
    "WITHDRAWAL_RESUMED", "WITHDRAWAL_PAYMENT_INITIATED", "WITHDRAWAL_NOTE_ADDED", "WITHDRAWAL_RECEIPT_DOWNLOADED",
    "PAYOUT_WEBHOOK_RECEIVED", "REFERRAL_PAYOUT_MODE_CHOSEN"],
  OPERATIONS: ["PROFILE_UPDATED", "TAX_INFO_UPDATED", "PRODUCT_CREATED", "PRODUCT_UPDATED",
    "PRODUCT_PUBLISHED", "PRODUCT_CANCELLED", "PRODUCT_CLOSED", "PRODUCT_REOPENED", "PRODUCT_LEASE_ACTIVATED", "PRODUCT_MATURED",
    "HOLDING_MATURED", "AGREEMENT_TEMPLATE_UPDATED", "LEASE_AGREEMENT_ISSUED", "LEASE_AGREEMENT_ACCEPTED",
    "AGREEMENT_REVIEW_ASSIGNED", "AGREEMENT_REVIEW_UNASSIGNED", "AGREEMENT_REVIEW_COMPLETED",
    "PLAN_PHOTO_ADDED", "PLAN_PHOTO_REMOVED", "ORDER_PLACED",
    "ORDER_CANCELLED", "ORDER_EXPIRED", "ORDER_CONFIRMED", "REFERRAL_LINKED", "LEAD_CREATED", "LEAD_ASSIGNED", "LEAD_WON", "TICKET_OPENED",
    "TICKET_ASSIGNED", "TICKET_STATUS_CHANGED", "TICKET_REOPENED", "TICKET_PRIORITY_CHANGED",
    "PRIVACY_NOTICE_UPDATED", "PRIVACY_CONSENT_GIVEN", "PRIVACY_CONSENT_WITHDRAWN", "PRIVACY_REQUEST_CREATED",
    "PRIVACY_REQUEST_CANCELLED", "PRIVACY_REQUEST_CLOSED", "FIXED_DETAILS_CORRECTED", "NOMINEE_CHANGED",
    "PERSONAL_DATA_ERASED", "BREACH_NOTICE_SENT",
    "BRANCH_CREATED", "BRANCH_UPDATED", "BRANCH_ACTIVATED", "BRANCH_DEACTIVATED", "INVESTOR_BRANCH_CHANGED",
    "INVESTOR_NOTE_ADDED", "INVESTOR_FOLLOW_UP_ADDED", "INVESTOR_FOLLOW_UP_DONE"],
};

const ACTION_LABEL: Record<string, string> = {
  LOGIN: "Signed in",
  LOGIN_FAILED: "Failed sign-in",
  LOGOUT: "Signed out",
  LOGOUT_ALL: "Signed out everywhere",
  ACCOUNT_LOCKED: "Account locked",
  TOKEN_REFRESH_REUSE_DETECTED: "Stolen sign-in token detected",
  PASSWORD_CHANGE: "Password changed",
  PASSWORD_RESET: "Password reset",
  MFA_ENROLLED: "Two-step sign-in turned on",
  MFA_VERIFICATION_FAILED: "Wrong two-step sign-in code",
  MFA_RECOVERY_CODE_USED: "Signed in with a recovery code",
  MFA_RESET: "Two-step sign-in reset",
  MFA_RESET_REQUESTED: "Two-step sign-in reset code emailed",
  MFA_DISABLED: "Two-step sign-in turned off",
  PASSWORD_RESET_REQUESTED: "Password reset requested",
  USER_ROLES_CHANGED: "Roles changed",
  REFERRAL_MOVED: "Referrer changed",
  INVESTOR_TYPE_CHANGED: "Investor type changed",
  EARLY_EXIT_REQUESTED: "Early exit requested",
  EARLY_EXIT_OFFERED: "Early exit settlement offered",
  EARLY_EXIT_ACCEPTED: "Early exit accepted",
  EARLY_EXIT_DECLINED: "Early exit declined",
  EARLY_EXIT_REJECTED: "Early exit turned down",
  HOLDING_EXITED: "Investment exited early",
  KYC_DOCUMENT_VIEWED: "KYC document opened",
  KYC_SUBMISSION_VIEWED: "KYC submission opened",
  BANK_ACCOUNT_PROOF_VIEWED: "Bank proof opened",
  KYC_ASSIGNED: "KYC review taken",
  KYC_UNASSIGNED: "KYC review returned to the queue",
  BANK_ACCOUNT_ASSIGNED: "Bank verification taken",
  BANK_ACCOUNT_UNASSIGNED: "Bank verification returned to the queue",
  TICKET_ATTACHMENT_VIEWED: "Ticket attachment opened",
  PRIVACY_NOTICE_UPDATED: "Privacy notice published",
  PRIVACY_CONSENT_GIVEN: "Agreed to the privacy notice",
  PRIVACY_CONSENT_WITHDRAWN: "Withdrew consent to the privacy notice",
  PRIVACY_REQUEST_CREATED: "Privacy request made",
  PRIVACY_REQUEST_CANCELLED: "Privacy request taken back",
  PRIVACY_REQUEST_CLOSED: "Privacy request answered",
  FIXED_DETAILS_CORRECTED: "Name, date of birth or nationality corrected",
  PERSONAL_DATA_EXPORTED: "Own data downloaded",
  NOMINEE_CHANGED: "Nominee changed",
  NOMINEE_VIEWED: "Nominee looked up",
  USER_SUSPENDED: "Account suspended",
  USER_REACTIVATED: "Account reactivated",
  USER_DISABLED: "Account closed",
  USER_ENABLED: "Account reopened",
  PERSONAL_DATA_ERASED: "Personal data deleted (retention period over)",
  BREACH_NOTICE_SENT: "Breach notice sent",
  USER_PROFILE_VIEWED: "Account page opened",
  LEAD_VIEWED: "Lead opened",
  REPORT_GENERATED: "Report downloaded",
  AUDIT_LOG_EXPORTED: "Audit log exported",
  AUDIT_LOG_PURGED: "Old sign-in records deleted",
  AGREEMENT_TEMPLATE_UPDATED: "Agreement wording changed",
  LEASE_AGREEMENT_ISSUED: "Investment agreement issued",
  LEASE_AGREEMENT_ACCEPTED: "Investment agreement accepted",
  AGREEMENT_REVIEW_ASSIGNED: "Agreement review taken",
  AGREEMENT_REVIEW_UNASSIGNED: "Agreement review returned to the queue",
  AGREEMENT_REVIEW_COMPLETED: "Agreement review completed",
};

export function actionLabel(action: string): string {
  return ACTION_LABEL[action] ?? humanize(action);
}

/** The events that call for a look: shown in red or amber. */
export function actionTone(action: string): "danger" | "warning" | "neutral" {
  if (action === "TOKEN_REFRESH_REUSE_DETECTED" || action === "ACCOUNT_LOCKED") return "danger";
  if (action === "LOGIN_FAILED" || action === "USER_SUSPENDED" || action === "USER_DISABLED" || action === "ROLE_DELETED") return "warning";
  return "neutral";
}

export const PERIODS = [
  { hours: 24, label: "24 hours" },
  { hours: 168, label: "7 days" },
  { hours: 720, label: "30 days" },
  { hours: 2160, label: "90 days" },
] as const;

/** Where a logged entity is shown in the admin area, if anywhere. */
export function entityHref(entityType: string, entityId: string | null): string | null {
  if (!entityId) return null;
  // Bank accounts have no page of their own; they are reviewed in a list.
  if (entityType === "BANK_ACCOUNT") return "/platform/verification";
  const base: Record<string, string> = {
    USER: "/platform/users",
    KYC_SUBMISSION: "/platform/kyc",
    INVESTMENT_PRODUCT: "/platform/products",
    ORDER: "/platform/orders",
    SUPPORT_TICKET: "/platform/support",
    LEAD: "/platform/leads",
    LEDGER_TRANSACTION: "/platform/ledger",
    WITHDRAWAL: "/platform/withdrawals",
    WITHDRAWAL_BATCH: "/platform/withdrawals/batches",
  };
  return base[entityType] ? `${base[entityType]}/${encodeURIComponent(entityId)}` : null;
}

/** "Name (email)", or what is known of a person. */
export function personLabel(person: UserRef | null, fallback = "System"): string {
  if (!person) return fallback;
  if (!person.email) return "Deleted account";
  return person.name ? `${person.name} (${person.email})` : person.email;
}
