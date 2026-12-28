import type { Money } from "./plan";

/** Mirrors of the backend's branch cash DTOs. */
export type CashKind = "FUNDING" | "TRANSFER" | "BANK_DEPOSIT" | "EXPENSE" | "ADJUSTMENT" | DeskKind;
/** Cash an investor pays, is paid, or gets back. */
export type DeskKind = "INVESTOR_IN" | "INVESTOR_OUT" | "INVESTOR_REFUND";
export type CashIdentity = "PAN" | "AADHAAR" | "PASSPORT" | "DRIVING_LICENCE" | "VOTER_ID";
export type CashStatus = "REQUESTED" | "APPROVED" | "IN_TRANSIT" | "MISMATCH" | "COMPLETED" | "RETURNED" | "REJECTED" | "CANCELLED";
export type CashAction = "APPROVE" | "REJECT" | "CANCEL" | "SEND" | "PAY" | "COUNT" | "CONFIRM" | "RESOLVE";

/** A branch's cash now; `free` is what is not promised to anything yet nor counted as missing, below zero when the branch is short. */
export interface CashPosition {
  branchId: string;
  branch: string;
  headOffice: boolean;
  active: boolean;
  onHand: Money;
  reserved: Money;
  /** Approved payouts its investors have not collected, and cash to hand back to them. */
  owed: Money;
  free: Money;
  arriving: Money;
  limit: Money | null;
  overLimit: boolean;
  /** It takes, and pays, its investors' cash; `investorDailyLimit` is per investor. */
  collections: boolean;
  payouts: boolean;
  investorDailyLimit: Money | null;
  openMovements: number;
  /** The day to close next, null once today is closed; no cash moves while it is overdue. */
  closingDay: string | null;
  closingOverdue: boolean;
  /** Counted differences nobody settled yet, below zero when cash is missing. */
  unsettled: Money;
  /** The viewer handles this branch's cash. */
  operates: boolean;
  /** The viewer counts the cash and closes the day here. */
  closes: boolean;
  /** The viewer takes and pays investors' cash here. */
  serves: boolean;
  /** Investors' cash orders and payouts waiting here though the branch no longer does them; Head Office moves them. */
  stranded: number;
}

export interface CashBook {
  position: CashPosition;
  day: string;
  today: string;
  opening: Money;
  cashIn: Money;
  cashOut: Money;
  closing: Money;
  totals: { kind: CashKind; cashIn: boolean; amount: Money }[];
  lines: {
    id: string; kind: CashKind; cashIn: boolean; amount: Money; balance: Money; reference: string; particulars: string;
    by: string; at: string;
  }[];
}

export interface CashStep {
  by: string;
  at: string;
  note: string | null;
}

export interface CashMovement {
  id: string;
  reference: string;
  kind: CashKind;
  status: CashStatus;
  fromBranchId: string | null;
  from: string | null;
  toBranchId: string | null;
  to: string | null;
  amount: Money;
  category: string | null;
  reason: string;
  requested: CashStep;
  decided: CashStep | null;
  sent: CashStep | null;
  sentReference: string | null;
  counted: CashStep | null;
  countedAmount: Money | null;
  resolved: CashStep | null;
  arrived: Money | null;
  can: CashAction[];
}

export interface CashBankAccount {
  id: string;
  label: string;
}

/** Something to do for an investor at the cash desk; `blocked` says why it cannot be done yet. */
export interface DeskItem {
  kind: DeskKind;
  id: string;
  reference: string;
  /** The order, or the receipt the cash was taken on. */
  document: string | null;
  investorId: string;
  investorCode: string;
  investor: string;
  amount: Money;
  since: string;
  blocked: string | null;
}

/** Cash that changed hands with an investor. */
export interface DeskRecord {
  id: string;
  reference: string;
  kind: DeskKind;
  branch: string;
  investorId: string;
  investorCode: string;
  investor: string;
  document: string;
  amount: Money;
  identity: CashIdentity | null;
  note: string | null;
  by: string;
  at: string;
}

export type ClosingStatus = "SUBMITTED" | "ACCEPTED" | "SETTLED" | "REOPENED";
export type ClosingAction = "ACCEPT" | "SETTLE" | "REOPEN";

/** One counted day of a branch; `difference` is below zero when cash is missing. */
export interface DayClosing {
  id: string;
  branchId: string;
  branch: string;
  day: string;
  status: ClosingStatus;
  opening: Money;
  cashIn: Money;
  cashOut: Money;
  expected: Money;
  /** Earlier differences not settled at the time. */
  carried: Money;
  /** How many notes of each of NOTES. */
  notes: number[];
  coins: Money;
  counted: Money;
  difference: Money;
  submitted: CashStep;
  decided: CashStep | null;
  /** The correction in the book that settled the difference. */
  settledBy: string | null;
  reopened: CashStep | null;
  can: ClosingAction[];
}

export type BranchDayStatus = "NO_CASH" | "OPEN" | "MISMATCH" | "CLOSED";

/** One branch's day; what waits for approval or delivery is as things stand now. */
export interface BranchDay {
  branchId: string;
  branch: string;
  state: string | null;
  received: Money;
  paid: Money;
  expenses: Money;
  balance: Money;
  status: BranchDayStatus;
  toApprove: Money;
  toDeliver: Money;
  unsettled: Money;
}

export interface BranchDays {
  day: string;
  today: string;
  branches: BranchDay[];
  /** The figures added up; its branch and status are null. */
  total: Omit<BranchDay, "branchId" | "branch" | "status">;
}
