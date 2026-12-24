import type { Money } from "./plan";

/** Mirrors of the backend's branch cash DTOs. */
export type CashKind = "FUNDING" | "TRANSFER" | "BANK_DEPOSIT" | "EXPENSE" | "ADJUSTMENT" | DeskKind;
/** Cash an investor pays, is paid, or gets back. */
export type DeskKind = "INVESTOR_IN" | "INVESTOR_OUT" | "INVESTOR_REFUND";
export type CashIdentity = "PAN" | "AADHAAR" | "PASSPORT" | "DRIVING_LICENCE" | "VOTER_ID";
export type CashStatus = "REQUESTED" | "APPROVED" | "IN_TRANSIT" | "MISMATCH" | "COMPLETED" | "RETURNED" | "REJECTED" | "CANCELLED";
export type CashAction = "APPROVE" | "REJECT" | "CANCEL" | "SEND" | "PAY" | "COUNT" | "CONFIRM" | "RESOLVE";

/** A branch's cash now; `free` is what is not promised to anything yet, below zero when the branch is short. */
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
  /** The viewer handles this branch's cash. */
  operates: boolean;
  /** The viewer takes and pays investors' cash here. */
  serves: boolean;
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
