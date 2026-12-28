"use server";

import { revalidatePath } from "next/cache";
import { authFetch } from "@/lib/server/auth/session";
import { failureState } from "@/lib/server/action-errors";
import type { BatchResults, InitiatePaymentPreview, WithdrawalKind, WithdrawalRun } from "@/types/withdrawal";
import { type FormState, firstErrors } from "@/validators/form-state";
import { financeTaskSchema, referralModeSchema, resolveSchema, withdrawalReasonSchema, withdrawalSettingsSchema } from "@/validators/withdrawal";

const id = (value: string) => encodeURIComponent(value);

function refresh() {
  revalidatePath("/platform/withdrawals", "layout");
  revalidatePath("/platform/platform-config/withdrawals");
  revalidatePath("/platform/ledger", "layout");
}

/** Finance's update of a task: paid (with the bank reference or cash receipt), or failed (with the reason). */
/** Takes a finance task (only the member who took it may mark it), or gives it back to the queue. */
export async function financeTaskAssignmentAction(withdrawalId: string, take: boolean): Promise<FormState> {
  try {
    await authFetch(`/api/v1/admin/finance-tasks/${encodeURIComponent(withdrawalId)}/${take ? "take" : "release"}`,
      { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath("/platform/withdrawals");
  return { success: take ? "Assigned to you." : "Returned to the queue." };
}

export async function updateFinanceTaskAction(withdrawalId: string, outcome: "PAID" | "FAILED", _p: FormState,
  formData: FormData): Promise<FormState> {
  const parsed = financeTaskSchema.safeParse({
    outcome,
    reference: formData.get("reference") ?? "",
    reason: formData.get("reason") ?? "",
  });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error) };
  // The form says which it is; the API refuses a bank transfer without its reference whatever the form says.
  if (outcome === "PAID" && formData.get("bank") === "true" && !parsed.data.reference) {
    return { fieldErrors: { reference: "Enter the bank's reference (UTR)" } };
  }
  if (outcome === "FAILED" && !parsed.data.reason) return { fieldErrors: { reason: "Say why it could not be paid" } };
  try {
    await authFetch(`/api/v1/admin/finance-tasks/${id(withdrawalId)}`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  return {
    success: outcome === "PAID"
      ? "Marked as paid: it is in the investor's total withdrawn."
      : "Marked as failed. The amount is held and a support ticket was opened for you to resolve it.",
  };
}

const MAX_SHEET_BYTES = 2 * 1024 * 1024;

/** The bank sheet to send on, or why it cannot be. */
function resultsSheet(formData: FormData): { upload?: FormData; error?: string } {
  const file = formData.get("file");
  if (!(file instanceof File) || file.size === 0) return { error: "Choose the filled-in bank sheet." };
  if (!file.name.toLowerCase().endsWith(".xlsx")) return { error: "Upload the bank sheet as an Excel (.xlsx) file." };
  if (file.size > MAX_SHEET_BYTES) return { error: "The sheet must be 2 MB or smaller." };
  const upload = new FormData();
  upload.append("file", file, file.name);
  return { upload };
}

/** What a filled-in bank sheet would record for its batch, and the rows to correct first. Changes nothing. */
export async function previewBatchResultsAction(batchId: string, formData: FormData): Promise<{ results?: BatchResults; error?: string }> {
  const { upload, error } = resultsSheet(formData);
  if (!upload) return { error };
  try {
    return {
      results: await authFetch<BatchResults>(`/api/v1/admin/withdrawal-batches/${id(batchId)}/results/preview`,
        { method: "POST", formData: upload }),
    };
  } catch (e) {
    return { error: failureState(e).error ?? "The sheet could not be checked. Try again." };
  }
}

/** Marks a batch's withdrawals paid or failed from its bank sheet: every row of it, or none. */
export async function recordBatchResultsAction(batchId: string, formData: FormData): Promise<FormState> {
  const { upload, error } = resultsSheet(formData);
  if (!upload) return { error };
  let results: BatchResults;
  try {
    results = await authFetch<BatchResults>(`/api/v1/admin/withdrawal-batches/${id(batchId)}/results`,
      { method: "POST", formData: upload });
  } catch (e) {
    return failureState(e);
  }
  refresh();
  return { success: `Recorded: ${results.paid} paid, ${results.failed} failed.` };
}

/**
 * Generates rent or referral withdrawals: every eligible investor's balance of that kind moves to "in progress", in a
 * bank sheet for finance to pay and a cash batch handed over at the office. The other kind is left for its own run.
 */
export async function generateWithdrawalsAction(kind: WithdrawalKind): Promise<FormState> {
  let run: WithdrawalRun;
  try {
    run = await authFetch<WithdrawalRun>(`/api/v1/admin/withdrawal-runs?kind=${kind}`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  if (run.id == null) {
    return { success: `No ${kind === "RENT" ? "returns" : "referral commission"} to withdraw this time${run.skipped.length > 0 ? `; ${run.skipped.length} investor(s) left out` : ""}.` };
  }
  return {
    success: `${run.reference}: ${run.bankInvestors} investor(s) by bank, ${run.cashInvestors} in cash`
      + `${run.skipped.length > 0 ? `; ${run.skipped.length} left out` : ""}. It is paid once someone else approves it.`,
  };
}

/** Approves a payout run someone else made: finance can then pay it. */
export async function approveRunAction(runId: string): Promise<FormState> {
  try {
    await authFetch(`/api/v1/admin/withdrawal-runs/${id(runId)}/approve`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  return { success: "Approved. Finance can pay it now." };
}

/** Rejects a payout run someone else made: every amount goes back to its wallet. */
export async function rejectRunAction(runId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const reason = String(formData.get("reason") ?? "").trim();
  if (!reason) return { fieldErrors: { reason: "Say why this is rejected" } };
  try {
    await authFetch(`/api/v1/admin/withdrawal-runs/${id(runId)}/reject`, { method: "POST", json: { reason } });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  return { success: "Rejected. The money is back in the investors' wallets." };
}

/** A failed bank payment, settled: paid by hand (with the bank reference), or returned to the investor's balance. */
export async function resolveFailedAction(withdrawalId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const parsed = resolveSchema.safeParse({ outcome: formData.get("outcome") ?? "", note: formData.get("note") ?? "" });
  if (!parsed.success) return { error: "Choose how it was resolved." };
  if (parsed.data.outcome === "PAID" && !parsed.data.note) return { fieldErrors: { note: "Enter the bank reference of the payment" } };
  try {
    await authFetch(`/api/v1/admin/withdrawals/${id(withdrawalId)}/resolve`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  return {
    success: parsed.data.outcome === "PAID"
      ? "Marked as paid. The ticket is resolved and the investor told."
      : "Returned to the investor's balance; it will be paid with next month's withdrawal. The ticket is resolved.",
  };
}

/** Changes an investor's referral payout mode for this year, at their request. */
export async function setReferralModeAction(userId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const parsed = referralModeSchema.safeParse({ mode: formData.get("mode") ?? "" });
  if (!parsed.success) return { error: "Choose how to pay referral earnings." };
  try {
    await authFetch(`/api/v1/admin/users/${id(userId)}/referral-mode`, { method: "PUT", json: parsed.data });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(`/platform/users/${userId}`);
  return { success: "Referral payout mode saved for this year." };
}

/** Review steps with no input: take for review, give back, approve, resume from hold. */
export async function withdrawalReviewAction(withdrawalId: string, step: "review" | "review/release" | "approve" | "resume",
  _p: FormState): Promise<FormState> {
  try {
    await authFetch(`/api/v1/admin/withdrawals/${id(withdrawalId)}/${step}`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  return {
    success: { review: "Taken for review.", "review/release": "Returned to the queue.", approve: "Approval recorded.", resume: "Resumed." }[step],
  };
}

/** The reviewer forwards it for approval, with an optional note to the approver. */
export async function forwardWithdrawalAction(withdrawalId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const note = String(formData.get("note") ?? "").trim();
  if (note.length > 1000) return { fieldErrors: { note: "Use at most 1000 characters" }, values: { note } };
  try {
    await authFetch(`/api/v1/admin/withdrawals/${id(withdrawalId)}/review/forward`, { method: "POST", json: { note } });
  } catch (error) {
    return failureState(error, { note });
  }
  refresh();
  return { success: "Forwarded for approval." };
}

/**
 * Decisions that need a reason: reject, hold, ask for more information (the investor sees it), and sending it back to
 * review (staff only). And an internal note.
 */
export async function withdrawalDecisionAction(withdrawalId: string, step: "reject" | "hold" | "request-info" | "send-back" | "notes",
  _p: FormState, formData: FormData): Promise<FormState> {
  const parsed = withdrawalReasonSchema.safeParse({ reason: formData.get("reason") ?? "" });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error) };
  try {
    await authFetch(`/api/v1/admin/withdrawals/${id(withdrawalId)}/${step}`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, { reason: parsed.data.reason });
  }
  refresh();
  return {
    success: { reject: "Rejected. The amount is back in the investor's wallet.", hold: "Put on hold.",
      "request-info": "The investor has been asked for more information.", "send-back": "Sent back to be reviewed again.", notes: "Note added." }[step],
  };
}

/** Hands approved requests to the payout provider; they become finance tasks, paid only with the bank's reference. */
export async function initiatePaymentAction(withdrawalIds: string[], _p: FormState): Promise<FormState> {
  let result: InitiatePaymentResult;
  try {
    result = await authFetch<InitiatePaymentResult>("/api/v1/admin/withdrawals/initiate-payment",
      { method: "POST", json: { withdrawalIds } });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  return { success: `Payment initiated: ${result.batches.map((b) => b.reference).join(", ")}. Pay it at the bank, then upload its sheet with the results under Withdrawal files, or record it under Processing with the bank's reference.` };
}

interface InitiatePaymentResult {
  provider: string;
  batches: { id: string; reference: string; items: number }[];
}

/** Every withdrawal setting: minimum, charges, tax, the second-approval threshold and the processing time shown. */
export async function saveWithdrawalSettingsAction(_p: FormState, formData: FormData): Promise<FormState> {
  const parsed = withdrawalSettingsSchema.safeParse(Object.fromEntries(
    ["minimumAmount", "feeFlat", "feePercent", "taxPercent", "dualApprovalThreshold", "processingDays"]
      .map((k) => [k, String(formData.get(k) ?? "")])));
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error) };
  try {
    await authFetch("/api/v1/admin/settings/withdrawals", { method: "PUT", json: parsed.data });
  } catch (error) {
    return failureState(error);
  }
  refresh();
  revalidatePath("/withdrawals");
  return { success: "Withdrawal settings saved. New requests use them from now on." };
}

/** What paying these would do: totals, and which cannot be paid and why. Changes nothing. */
export async function previewPaymentAction(withdrawalIds: string[]): Promise<{ preview?: InitiatePaymentPreview; error?: string }> {
  if (withdrawalIds.length === 0) return { error: "Tick the withdrawals to pay." };
  try {
    return {
      preview: await authFetch<InitiatePaymentPreview>("/api/v1/admin/withdrawals/initiate-payment/preview",
        { method: "POST", json: { withdrawalIds } }),
    };
  } catch (error) {
    return { error: failureState(error).error ?? "The preview could not be worked out. Try again." };
  }
}
