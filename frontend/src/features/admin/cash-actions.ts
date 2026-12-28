"use server";

import { revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import type { CashAction, ClosingAction, DeskKind, DeskRecord } from "@/types/branch-cash";
import type { FormState } from "@/validators/form-state";
import { idempotencyKeySchema } from "@/validators/order";
import { NOTES } from "./cash-labels";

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

/** The branch's limits, and whether it takes and pays its investors' cash. */
export async function saveCashSettingsAction(branchId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const v = values(formData);
  const collections = v.collections === "on";
  const payouts = v.payouts === "on";
  const fieldErrors: Record<string, string> = {};
  for (const name of ["limit", "investorDailyLimit"]) {
    if (v[name] ? !isAmount(v[name]) : collections || payouts) {
      fieldErrors[name] = v[name] ? "Enter an amount, or leave it empty" : "Needed to take or pay investors' cash";
    }
  }
  if (Object.keys(fieldErrors).length > 0) return { fieldErrors, values: v };
  try {
    await authFetch(`${API}/${encodeURIComponent(branchId)}/settings`, {
      method: "PUT",
      json: { limit: v.limit || null, investorDailyLimit: v.investorDailyLimit || null, collections, payouts },
    });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  return { success: "Settings saved." };
}

const DESK: Record<DeskKind, { path: string; done: string }> = {
  INVESTOR_IN: { path: "payments/$/take", done: "Cash received" },
  INVESTOR_OUT: { path: "withdrawals/$/pay", done: "Cash paid" },
  INVESTOR_REFUND: { path: "payments/$/hand-back", done: "Cash handed back" },
};

/** Takes an investor's cash, pays them, or hands cash back. The backend does each once, so a retry is safe. */
export async function cashDeskAction(branchId: string, kind: DeskKind, itemId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const v = values(formData);
  if (kind === "INVESTOR_IN" && !isAmount(v.amount)) return { fieldErrors: { amount: "Enter the amount you counted" }, values: v };
  if (kind !== "INVESTOR_IN" && !v.identity) return { fieldErrors: { identity: "Choose what the investor showed" }, values: v };
  const step = DESK[kind];
  let record: DeskRecord;
  try {
    record = await authFetch<DeskRecord>(
      `${API}/${encodeURIComponent(branchId)}/desk/${step.path.replace("$", encodeURIComponent(itemId))}`,
      { method: "POST", json: kind === "INVESTOR_IN" ? { amount: v.amount, note: v.note || null } : { identity: v.identity, note: v.note || null } });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  redirect(`/platform/branch-cash/desk?branch=${encodeURIComponent(branchId)}&done=${encodeURIComponent(record.reference)}`);
}

/** Head Office has another branch take or pay an investor's waiting cash. */
export async function moveCashAction(branchId: string, kind: DeskKind, itemId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const v = values(formData);
  const fieldErrors: Record<string, string> = {};
  if (!v.branchId) fieldErrors.branchId = "Choose the branch";
  if (!v.reason) fieldErrors.reason = "Give a reason";
  if (Object.keys(fieldErrors).length > 0) return { fieldErrors, values: v };
  const what = kind === "INVESTOR_IN" ? "payments" : "withdrawals";
  try {
    await authFetch(`${API}/${encodeURIComponent(branchId)}/desk/${what}/${encodeURIComponent(itemId)}/move`, {
      method: "POST", json: { branchId: v.branchId, reason: v.reason },
    });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  redirect(`/platform/branch-cash/desk?branch=${encodeURIComponent(branchId)}&moved=1`);
}

/** Closes the branch's day with the notes counted; the backend refuses it if the book moved on since `expected` was shown. */
export async function closeDayAction(branchId: string, day: string, expected: string, _p: FormState, formData: FormData): Promise<FormState> {
  const v = values(formData);
  const fieldErrors: Record<string, string> = {};
  for (const note of NOTES) if (!/^\d{0,7}$/.test(v[`n${note}`] ?? "")) fieldErrors[`n${note}`] = "Enter how many";
  if (v.coins && !/^\d{1,9}(\.\d{1,2})?$/.test(v.coins)) fieldErrors.coins = "Enter an amount";
  if (NOTES.every((note) => !v[`n${note}`]) && !v.coins) fieldErrors.coins = "Count the cash first; enter 0 if there is none";
  if (Object.keys(fieldErrors).length > 0) return { fieldErrors, values: v };
  try {
    await authFetch(`${API}/${encodeURIComponent(branchId)}/closings`, {
      method: "POST",
      json: { day, expected, notes: NOTES.map((note) => Number(v[`n${note}`] || 0)), coins: v.coins || "0", explanation: v.explanation || null },
    });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  redirect(`/platform/branch-cash/closings?view=all&branch=${encodeURIComponent(branchId)}`);
}

/** Head Office's decision on a closing. */
export async function decideClosingAction(closingId: string, step: ClosingAction, _p: FormState, formData: FormData): Promise<FormState> {
  const v = values(formData);
  if (step !== "ACCEPT" && !v.note) return { fieldErrors: { note: step === "SETTLE" ? "Say what was found" : "Give a reason" }, values: v };
  try {
    await authFetch(`${API}/closings/${encodeURIComponent(closingId)}/${step.toLowerCase()}`, { method: "POST", json: { note: v.note || null } });
  } catch (error) {
    return failureState(error, v);
  }
  refresh();
  return { success: "Done." };
}
