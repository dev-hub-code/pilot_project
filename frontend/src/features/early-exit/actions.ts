"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import { type FormState, firstErrors } from "@/validators/form-state";
import {
  declineSchema, earlyExitRequestSchema, exitRejectSchema, settlementAcceptSchema, settlementOfferSchema,
} from "@/validators/early-exit";

const id = (value: string) => encodeURIComponent(value);

function refreshInvestor(holdingId: string) {
  revalidatePath("/portfolio");
  revalidatePath(`/portfolio/${holdingId}/early-exit`);
  revalidatePath("/withdrawals");
  revalidatePath("/support", "layout");
}

// ------------------------------------------------------------------------------------------------ investor

/** Asks to exit the investment early: a ticket is opened and its returns are put on hold. */
export async function requestEarlyExitAction(holdingId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = { reason: String(formData.get("reason") ?? "") };
  const parsed = earlyExitRequestSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(`/api/v1/holdings/${id(holdingId)}/early-exit`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  refreshInvestor(holdingId);
  return { success: "Request sent. Our team will be in touch on your support ticket." };
}

/** Accepts the settlement, confirmed with the password (never echoed back). */
export async function acceptSettlementAction(exitId: string, holdingId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const parsed = settlementAcceptSchema.safeParse({ password: formData.get("password") ?? "" });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error) };
  try {
    await authFetch(`/api/v1/early-exits/${id(exitId)}/accept`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error);
  }
  refreshInvestor(holdingId);
  return { success: "Accepted. The settlement is being paid as a withdrawal." };
}

/** Declines the offer, or withdraws the request before one is made: the investment carries on. */
export async function declineEarlyExitAction(exitId: string, holdingId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = { note: String(formData.get("note") ?? "") };
  const parsed = declineSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(`/api/v1/early-exits/${id(exitId)}/decline`, {
      method: "POST", json: { note: parsed.data.note || null },
    });
  } catch (error) {
    return failureState(error, input);
  }
  refreshInvestor(holdingId);
  return { success: "Done. Your investment carries on, and the returns held back are credited at the next run." };
}

// ------------------------------------------------------------------------------------------------ staff

/** Finance sets or revises the settlement amount; the investor is told on the ticket. */
export async function offerSettlementAction(exitId: string, ticketId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = { amount: String(formData.get("amount") ?? ""), note: String(formData.get("note") ?? "") };
  const parsed = settlementOfferSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(`/api/v1/admin/early-exits/${id(exitId)}/offer`, {
      method: "POST", json: { amount: parsed.data.amount, note: parsed.data.note || null },
    });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(`/platform/support/${ticketId}`);
  return { success: "Offer sent to the investor." };
}

/** Turns the request down: the investment carries on. */
export async function rejectEarlyExitAction(exitId: string, ticketId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = { reason: String(formData.get("reason") ?? "") };
  const parsed = exitRejectSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(`/api/v1/admin/early-exits/${id(exitId)}/reject`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(`/platform/support/${ticketId}`);
  return { success: "Request turned down. The investor has been told." };
}
