import type { PlanAudience } from "@/types/plan";
import { formatPercent } from "@/utils/money";

/**
 * A plan's return as its investors read it: network plans by the month, online plans by the year. Plans store the
 * yearly rate; a month is a twelfth of it, shown to 2 decimals or, when that would round, up to 4 ("2.0833%").
 */
export function planRate(annualReturnPercent: number, audience: PlanAudience | undefined) {
  if (audience !== "NETWORK") return { value: formatPercent(annualReturnPercent), per: "a year", perShort: "p.a." };
  const monthly = annualReturnPercent / 12;
  const exact = Math.abs(monthly * 100 - Math.round(monthly * 100)) < 1e-9;
  const value = exact ? formatPercent(monthly) : `${Number(monthly.toFixed(4))}%`;
  return { value, per: "a month", perShort: "a month" };
}
