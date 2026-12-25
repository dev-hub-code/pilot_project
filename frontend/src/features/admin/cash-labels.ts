import type { StatusTone } from "@/components/ui/status-badge";
import type { BranchDayStatus, CashIdentity, CashKind, CashStatus, ClosingStatus } from "@/types/branch-cash";

export const CASH_KIND: Record<CashKind, string> = {
  FUNDING: "Cash from Head Office",
  TRANSFER: "Transfer",
  BANK_DEPOSIT: "Bank deposit",
  EXPENSE: "Expense",
  ADJUSTMENT: "Correction",
  INVESTOR_IN: "Received from an investor",
  INVESTOR_OUT: "Paid to an investor",
  INVESTOR_REFUND: "Handed back to an investor",
};

export const CASH_STATUS: Record<CashStatus, { label: string; tone: StatusTone }> = {
  REQUESTED: { label: "Needs approval", tone: "warning" },
  APPROVED: { label: "Approved", tone: "success" },
  IN_TRANSIT: { label: "In transit", tone: "warning" },
  MISMATCH: { label: "Count differs", tone: "danger" },
  COMPLETED: { label: "Completed", tone: "success" },
  RETURNED: { label: "Came back", tone: "neutral" },
  REJECTED: { label: "Rejected", tone: "danger" },
  CANCELLED: { label: "Cancelled", tone: "neutral" },
};

export const EXPENSE_CATEGORIES = ["OFFICE", "UTILITIES", "MAINTENANCE", "TRAVEL", "ADMINISTRATION", "OTHER"] as const;

export const IDENTITY_LABEL: Record<CashIdentity, string> = {
  PAN: "PAN card",
  AADHAAR: "Aadhaar card",
  PASSPORT: "Passport",
  DRIVING_LICENCE: "Driving licence",
  VOTER_ID: "Voter ID",
};

/** The notes counted at closing, in the order the backend keeps them. */
export const NOTES = [500, 200, 100, 50, 20, 10] as const;

export const CLOSING_STATUS: Record<ClosingStatus, { label: string; tone: StatusTone }> = {
  SUBMITTED: { label: "Waiting for Head Office", tone: "warning" },
  ACCEPTED: { label: "Accepted", tone: "success" },
  SETTLED: { label: "Difference settled", tone: "success" },
  REOPENED: { label: "Reopened", tone: "neutral" },
};

export const DAY_STATUS: Record<BranchDayStatus, { label: string; tone: StatusTone }> = {
  NO_CASH: { label: "Nothing to close", tone: "neutral" },
  OPEN: { label: "Not closed", tone: "warning" },
  MISMATCH: { label: "Mismatch", tone: "danger" },
  CLOSED: { label: "Closed", tone: "success" },
};
