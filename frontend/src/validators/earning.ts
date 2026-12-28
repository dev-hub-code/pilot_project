import { z } from "zod";

/** Client-side mirrors of the backend's ledger validation; the backend is authoritative. */
const amount = z.string().trim().regex(/^\d{1,13}(\.\d{1,2})?$/, "Enter an amount with up to 2 decimals");

export const adjustmentSchema = z.object({
  investor: z.string().trim().min(1, "Enter the investor's ID, e.g. SL03500, or email").max(254),
  currency: z.string().regex(/^[A-Z]{3}$/, "Select a currency"),
  direction: z.enum(["CREDIT", "DEBIT"]),
  balance: z.enum(["RENT_BANK", "RENT_CASH", "REFERRAL"], { error: "Choose a balance" }),
  amount,
  reason: z.string().trim().min(3, "Give a reason").max(250),
});
