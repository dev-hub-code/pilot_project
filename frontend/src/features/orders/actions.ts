"use server";

import { revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { authFetch } from "@/lib/server/auth/session";
import { failureState } from "@/lib/server/action-errors";
import type { Order, Payment, PaymentMethod } from "@/types/order";
import { type FormState, firstErrors } from "@/validators/form-state";
import { depositSchema, idempotencyKeySchema, payFromBalanceSchema, receiptSchema, unitsSchema } from "@/validators/order";

const id = (value: string) => encodeURIComponent(value);

/** The backend waits up to 15 seconds for the payment gateway: wait a little longer than it does. */
const gatewayTimeout = () => AbortSignal.timeout(20_000);

// --------------------------------------------------------------------------------- buying

/**
 * Buys units of a plan. The idempotency key is generated when the plan page renders, so a double submit or a retried
 * request places one order, never two.
 */
export async function placeOrderAction(productId: string, idempotencyKey: string, _p: FormState, formData: FormData): Promise<FormState> {
  if (!idempotencyKeySchema.safeParse(idempotencyKey).success) return { error: "Reload the page and try again." };
  const input = { units: String(formData.get("units") ?? "") };
  const units = unitsSchema.safeParse(input.units);
  if (!units.success) return { fieldErrors: { units: firstErrors(units.error)[""] ?? "Enter the number of units" }, values: input };
  if (formData.get("accept") !== "on") return { error: "Read and accept the plan's terms to invest.", values: input };
  let order: Order;
  try {
    order = await authFetch<Order>("/api/v1/orders", {
      method: "POST",
      json: { productId, units: units.data, acceptTerms: true },
      idempotencyKey,
    });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath("/orders");
  redirect(`/orders/${order.id}`);
}

// -------------------------------------------------------------------------------- orders

export async function cancelOrderAction(orderId: string): Promise<FormState> {
  try {
    await authFetch(`/api/v1/orders/${id(orderId)}/cancel`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(`/orders/${orderId}`);
  revalidatePath("/orders");
  return { success: "Order cancelled." };
}

export async function startPaymentAction(orderId: string, method: PaymentMethod, idempotencyKey: string): Promise<FormState> {
  if (!idempotencyKeySchema.safeParse(idempotencyKey).success) return { error: "Reload the page and try again." };
  try {
    await authFetch<Payment>(`/api/v1/orders/${id(orderId)}/payments`, {
      method: "POST", json: { method }, idempotencyKey, signal: gatewayTimeout(),
    });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(`/orders/${orderId}`);
  return {};
}

/**
 * Pays the order from the investor's available balance, confirmed with their password. The backend checks the balance
 * (under its lock) and confirms the order at once; nothing about the amount comes from here.
 */
export async function payFromBalanceAction(orderId: string, idempotencyKey: string, _p: FormState, formData: FormData): Promise<FormState> {
  if (!idempotencyKeySchema.safeParse(idempotencyKey).success) return { error: "Reload the page and try again." };
  const parsed = payFromBalanceSchema.safeParse({ password: String(formData.get("password") ?? "") });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error) };
  try {
    await authFetch<Payment>(`/api/v1/orders/${id(orderId)}/payments/balance`, {
      method: "POST", json: parsed.data, idempotencyKey,
    });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(`/orders/${orderId}`);
  revalidatePath("/orders");
  revalidatePath("/dashboard");
  return { success: "Paid from your balance. Your investment is confirmed." };
}

/**
 * The gateway's checkout finished: its signed result goes to the API, which checks it with the gateway before the
 * order is confirmed.
 */
export async function verifyCheckoutAction(orderId: string, paymentId: string, result: {
  gatewayOrderId: string; gatewayPaymentId: string; signature: string;
}): Promise<FormState> {
  try {
    await authFetch<Payment>(`/api/v1/payments/${id(paymentId)}/checkout`, { method: "POST", json: result, signal: gatewayTimeout() });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(`/orders/${orderId}`);
  revalidatePath("/orders");
  return { success: "Payment received. Your investment is confirmed." };
}

/** The investor tells us how they paid a bank payment, for finance to verify. */
export async function submitDepositAction(orderId: string, paymentId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = {
    companyBankAccountId: String(formData.get("companyBankAccountId") ?? ""),
    mode: String(formData.get("mode") ?? ""),
    reference: String(formData.get("reference") ?? ""),
  };
  const parsed = depositSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch<Payment>(`/api/v1/payments/${id(paymentId)}/deposit`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(`/orders/${orderId}`);
  return { success: "Thank you. We will confirm your order once the payment is verified.", values: input };
}

/** The investor gives the receipt number the office handed them for their cash, for finance to confirm. */
export async function submitReceiptAction(orderId: string, paymentId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = { receiptNumber: String(formData.get("receiptNumber") ?? "") };
  const parsed = receiptSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch<Payment>(`/api/v1/payments/${id(paymentId)}/receipt`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(`/orders/${orderId}`);
  return { success: "Thank you. We will confirm your order once our finance team records the cash.", values: input };
}
