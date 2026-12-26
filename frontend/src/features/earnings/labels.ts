import type { StatusTone } from "@/components/ui/status-badge";
import type { AccountType, EarningsBalance, LeaseRent } from "@/types/earning";
import { formatDate, formatDateTime } from "@/utils/format";

/** An early exit ends a lease where it was credited to; one that ran its term is credited to its end. */
function exitedEarly(lease: LeaseRent): boolean {
  return lease.status === "COMPLETED" && new Date(lease.creditedUntil).getTime() < new Date(lease.endsAt).getTime();
}

/** A lease's rent is credited step by step while it runs; COMPLETED once its last has been, or after an early exit. */
export function leaseStatus(lease: LeaseRent): { label: string; tone: StatusTone } {
  if (lease.status === "RUNNING") return { label: "Earning", tone: "success" };
  return { label: exitedEarly(lease) ? "Exited early" : "Completed", tone: "neutral" };
}

/** How much of the lease has been credited, by time: 0-100. */
export function leasePercent(lease: LeaseRent): number {
  const start = new Date(lease.startsAt).getTime();
  const span = new Date(lease.endsAt).getTime() - start;
  return span <= 0 ? 100 : Math.min(100, Math.max(0, ((new Date(lease.creditedUntil).getTime() - start) / span) * 100));
}

/**
 * Where a lease's rent stands: starting (at the full hour after the agreement was accepted), waiting for its first
 * credit, credited up to a time, or ended (on the day of an early exit, if there was one).
 */
export function leaseNote(lease: LeaseRent): string {
  if (lease.status === "COMPLETED") return `Ended ${formatDate(exitedEarly(lease) ? lease.completedAt : lease.endsAt)}`;
  if (new Date(lease.startsAt).getTime() > Date.now()) return `Starts ${formatDateTime(lease.startsAt)}`;
  if (lease.creditedUntil === lease.startsAt) return `Started ${formatDateTime(lease.startsAt)}, waiting for the first credit`;
  return `Credited to ${formatDateTime(lease.creditedUntil)}`;
}

export const ACCOUNT_LABEL: Record<AccountType, string> = {
  RENTAL_CASH: "Client money (cash)",
  INVESTOR_EARNINGS: "Investor returns (bank)",
  INVESTOR_CASH_EARNINGS: "Investor returns (cash)",
  INVESTOR_REFERRAL_EARNINGS: "Investor referral earnings",
  PLATFORM_ADJUSTMENTS: "Adjustments",
  PLATFORM_REFERRAL_EXPENSE: "Referral commissions",
  WITHDRAWALS_IN_TRANSIT: "Withdrawals in transit",
  PLATFORM_RENT_EXPENSE: "Returns paid to investors",
  PLATFORM_CAPITAL_RETURNS: "Capital returned to investors",
  WITHDRAWAL_FEE_INCOME: "Withdrawal charges",
  TAX_WITHHELD: "Tax withheld from withdrawals",
  DEPOSITS_RECEIVED: "Money received for investments",
  INVESTOR_PRINCIPAL: "Investor principal",
  DEPOSITS_TO_REFUND: "Money received to refund",
  BRANCH_CASH: "Cash at branches",
  CASH_IN_TRANSIT: "Cash in transit",
  BRANCH_EXPENSES: "Branch expenses",
  CASH_DIFFERENCES: "Cash differences",
  CASH_TO_CONFIRM: "Cash taken, to be confirmed",
};

export const EARNINGS_BALANCE_LABEL: Record<EarningsBalance, string> = {
  RENT_BANK: "Returns (bank)",
  RENT_CASH: "Returns (cash)",
  REFERRAL: "Referral earnings",
};

/** Adds whole months to an ISO date the way java.time does: the day is clamped to the month's end. */
export function plusMonths(isoDate: string, months: number): string {
  const [y, m, d] = isoDate.split("-").map(Number) as [number, number, number];
  const target = new Date(Date.UTC(y, m - 1 + months, 1));
  const lastDay = new Date(Date.UTC(target.getUTCFullYear(), target.getUTCMonth() + 1, 0)).getUTCDate();
  target.setUTCDate(Math.min(d, lastDay));
  return target.toISOString().slice(0, 10);
}

/** A lease as people read it: first day to last day, inclusive. Backend end dates are exclusive. */
export function formatPeriod(startsOn: string, endsOnExclusive: string): string {
  const last = new Date(`${endsOnExclusive}T00:00:00Z`);
  last.setUTCDate(last.getUTCDate() - 1);
  return `${formatDate(startsOn)} – ${formatDate(last.toISOString())}`;
}

/**
 * When rent next reaches the wallet: credited once each interval (e.g. "every hour") has ended, from the first full
 * hour after the lease agreement is accepted.
 */
export function nextCreditNote(nextCreditAt: string | null, every: string): string {
  if (!nextCreditAt) return `Credited ${every} once your term starts`;
  return new Date(nextCreditAt).getTime() <= Date.now()
    ? "Next credit any minute now"
    : `Next credit ${formatDateTime(nextCreditAt)} (credited ${every})`;
}
