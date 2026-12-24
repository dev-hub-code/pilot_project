import type { Money } from "./plan";

/** Mirrors of the backend's branch cash DTOs. */
export type CashKind = "FUNDING" | "TRANSFER" | "BANK_DEPOSIT" | "EXPENSE" | "ADJUSTMENT";
export type CashStatus = "REQUESTED" | "APPROVED" | "IN_TRANSIT" | "MISMATCH" | "COMPLETED" | "RETURNED" | "REJECTED" | "CANCELLED";
export type CashAction = "APPROVE" | "REJECT" | "CANCEL" | "SEND" | "PAY" | "COUNT" | "CONFIRM" | "RESOLVE";

/** A branch's cash now; `free` is what is not promised to anything yet. */
export interface CashPosition {
  branchId: string;
  branch: string;
  headOffice: boolean;
  active: boolean;
  onHand: Money;
  reserved: Money;
  free: Money;
  arriving: Money;
  limit: Money | null;
  overLimit: boolean;
  openMovements: number;
  /** The viewer handles this branch's cash. */
  operates: boolean;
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
