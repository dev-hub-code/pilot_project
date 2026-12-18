import type { Money } from "./plan";

/**
 * REQUESTED (returns on hold) → OFFERED (finance set a settlement) → ACCEPTED (investment ended, settlement withdrawn)
 * or DECLINED (investor said no or withdrew the request). Staff may turn a request down: REJECTED.
 */
export type EarlyExitStatus = "REQUESTED" | "OFFERED" | "ACCEPTED" | "DECLINED" | "REJECTED";

export interface EarlyExit {
  id: string;
  holdingId: string;
  productTitle: string | null;
  ticketId: string;
  status: EarlyExitStatus;
  reason: string;
  requestedAt: string;
  offer: Money | null;
  offerNote: string | null;
  offeredAt: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
  withdrawalId: string | null;
}

export const EARLY_EXIT_OPEN: readonly EarlyExitStatus[] = ["REQUESTED", "OFFERED"];
