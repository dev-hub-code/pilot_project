/** Mirrors of the backend's investor care DTOs. */
import type { Money } from "./plan";

export interface InvestorOverview {
  investments: { orderId: string; plan: string; amount: Money; monthlyPercent: number; status: string; startsOn: string | null; endsOn: string | null }[];
  returns: Money[];
  commissions: Money[];
  withdrawn: Money[];
  /** The latest five, as are withdrawals and tickets. */
  payments: { orderId: string; orderNumber: string; amount: Money; method: string; status: string; at: string }[];
  withdrawals: { id: string; reference: string; amount: Money; status: string; at: string }[];
  tickets: { reference: string; subject: string; status: string; at: string }[];
}

export interface InvestorNote {
  id: string;
  body: string;
  author: string;
  at: string;
}

export interface FollowUp {
  id: string;
  investorId: string;
  investor: string;
  userCode: string;
  branch: string | null;
  subject: string;
  dueOn: string;
  overdue: boolean;
  createdBy: string;
  doneBy: string | null;
  doneAt: string | null;
  outcome: string | null;
}

export interface Maturity {
  holdingId: string;
  orderId: string;
  investorId: string;
  investor: string;
  userCode: string;
  branch: string | null;
  plan: string;
  amount: Money;
  endsOn: string;
}
