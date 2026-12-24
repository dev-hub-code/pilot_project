"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import type { CashAction } from "@/types/branch-cash";
import type { FormState } from "@/validators/form-state";
import { idempotencyKeySchema } from "@/validators/order";

const API = "/api/v1/admin/branch-cash";

function values(formData: FormData): Record<string, string> {
  const out: Record<string, string> = {};
  formData.forEach((value, key) => {
    if (typeof value === "string" && !key.startsWith("$")) out[key] = value.trim();
  });
  return out;
}

const isAmount = (text: string | undefined) => /^\d{1,13}(\.\d{1,2})?$/.test(text ?? "");

function refresh() {
  revalidatePath("/platform/branch-cash", "layout");
  revalidatePath("/platform");
}

/** One idempotency key per form shown, so a double submit or retry asks once. */
export async function requestCashAction(branchId: string, idempotencyKey: string, _p: FormState, formData: FormData): Promise<FormState> {
  if (!idempotencyKeySchema.safeParse(idempotencyKey).success) return { error: "Reload the page and try again." };
  const v = values(formData);
  const fieldErrors: Record<string, string> = {};
  if (!isAmount(v.amount) || Number(v.amount) === 0) fieldErrors.amount = "Enter an amount, like 5000";
  if (!v.reason) fieldErrors.reason = "Say what it is for";
  if (v.kind === "TRANSFER" && !v.otherBranchId) fieldErrors.otherBranchId = "Choose where it goes";
  if (v.kind === "BANK_DEPOSIT" && !v.bankAccountId) fieldErrors.bankAccountId = "Choose the account";
  if (v.kind === "BANK_DEPOSIT" && !v.reference) fieldErrors.reference = "Enter the slip number";
  if (v.kind === "EXPENSE" && !v.category) fieldErrors.category = "Choose a category";
  if (v.kind === "ADJUSTMENT" && !v.cashIn) fieldErrors.cashIn = "Choose one";
  if (Object.keys(fieldErrors).length > 0) return { fieldErrors, values: v };
  try {
    await authFetch(`${API}/movements`, {
      method: "POST",
      idempotencyKey,
      json: {
        kind: v.kind, branchId, amount: v.amount, reason: v.reason, otherBranchId: v.otherBranchId || null,
        bankAccountId: v.bankAccountId || null, category: v.category || null, reference: v.reference || null,
        cashIn: v.cashIn ? v.cashIn === "true" : null,
      },
    });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  return { success: v.kind === "BANK_DEPOSIT" ? "Deposit recorded. Accounts will confirm it reached the bank." : "Sent to Head Office for approval." };
}

const ENDPOINT: Record<CashAction, string> = {
  APPROVE: "approve", REJECT: "reject", CANCEL: "cancel", SEND: "send", PAY: "send", COUNT: "count", CONFIRM: "count", RESOLVE: "resolve",
};

export async function cashMovementAction(movementId: string, action: CashAction, _p: FormState, formData: FormData): Promise<FormState> {
  const v = values(formData);
  let json: Record<string, unknown> | undefined;
  if (action === "APPROVE" || action === "REJECT") {
    if (action === "REJECT" && !v.note) return { fieldErrors: { note: "Give a reason" }, values: v };
    json = { note: v.note };
  } else if (action === "SEND" || action === "PAY") {
    if (action === "PAY" && !v.reference) return { fieldErrors: { reference: "Enter the bill or voucher number" }, values: v };
    if ("source" in v && !v.source) return { fieldErrors: { source: "Choose where the cash comes from" }, values: v };
    json = { bankAccountId: !v.source || v.source === "OFFICE" ? null : v.source, reference: v.reference || null };
  } else if (action === "COUNT" || action === "CONFIRM") {
    if (!isAmount(v.amount)) return { fieldErrors: { amount: "Enter the amount, or 0" }, values: v };
    json = { amount: v.amount, note: v.note || null };
  } else if (action === "RESOLVE") {
    const returned = v.outcome === "RETURNED";
    if (!returned && !isAmount(v.amount)) return { fieldErrors: { amount: "Enter how much arrived" }, values: v };
    if (!v.note) return { fieldErrors: { note: "Say what was found" }, values: v };
    json = { returned, arrived: returned ? null : v.amount, note: v.note };
  }
  try {
    await authFetch(`${API}/movements/${encodeURIComponent(movementId)}/${ENDPOINT[action]}`, { method: "POST", json });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  return { success: "Done." };
}

export async function setCashLimitAction(branchId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const v = values(formData);
  if (v.limit && !isAmount(v.limit)) return { fieldErrors: { limit: "Enter an amount, or leave it empty" }, values: v };
  try {
    await authFetch(`${API}/${encodeURIComponent(branchId)}/limit`, { method: "PUT", json: { limit: v.limit || null } });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  return { success: v.limit ? "Limit saved." : "Limit removed: no cash can be sent here." };
}
