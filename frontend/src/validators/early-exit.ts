import { z } from "zod";

/** Client-side mirrors; the backend is authoritative. */
export const earlyExitRequestSchema = z.object({
  reason: z.string().trim().min(3, "Tell us why you want to exit").max(1000),
});

export const settlementAcceptSchema = z.object({
  password: z.string().min(1, "Enter your password").max(200),
});

export const declineSchema = z.object({
  note: z.string().trim().max(1000),
});

export const settlementOfferSchema = z.object({
  amount: z.string().trim()
    .regex(/^\d+(\.0{1,2})?$/, "Enter whole rupees, e.g. 45000: it may be paid in cash")
    .refine((v) => Number(v) >= 1, "The settlement amount must be at least ₹1"),
  note: z.string().trim().max(1000),
});

export const exitRejectSchema = z.object({
  reason: z.string().trim().min(3, "Give a reason").max(500),
});
