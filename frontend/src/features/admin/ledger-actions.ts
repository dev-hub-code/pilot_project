"use server";

import { revalidatePath } from "next/cache";
import { authFetch } from "@/lib/server/auth/session";
import { failureState } from "@/lib/server/action-errors";
import { BackendError } from "@/lib/server/backend-client";
import { adjustmentSchema } from "@/validators/earning";
import { type FormState, firstErrors } from "@/validators/form-state";
import { idempotencyKeySchema } from "@/validators/order";

function values(formData: FormData): Record<string, string> {
  const out: Record<string, string> = {};
  formData.forEach((value, key) => {
    if (typeof value === "string" && !key.startsWith("$")) out[key] = value;
  });
  return out;
}

/** One idempotency key per form render, so a double submit or retry posts the adjustment once. */
export async function adjustBalanceAction(idempotencyKey: string, _p: FormState, formData: FormData): Promise<FormState> {
  if (!idempotencyKeySchema.safeParse(idempotencyKey).success) return { error: "Reload the page and try again." };
  const input = values(formData);
  const parsed = adjustmentSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  const { investor, ...adjustment } = parsed.data;
  try {
    const { id: userId } = await authFetch<{ id: string }>(`/api/v1/admin/ledger/investors?q=${encodeURIComponent(investor)}`);
    await authFetch("/api/v1/admin/approvals", {
      method: "POST",
      json: { type: "LEDGER_ADJUSTMENT", reason: adjustment.reason, adjustment: { ...adjustment, userId } },
    });
  } catch (error) {
    if (error instanceof BackendError && error.status === 404) {
      return { fieldErrors: { investor: "No investor has this ID or email" }, values: input };
    }
    return failureState(error, input);
  }
  revalidatePath("/platform/approvals");
  // Stays on the ledger: those who prepare adjustments may not open Approvals. Refreshing gives the form a new key.
  revalidatePath("/platform/ledger");
  return { success: "Sent for approval: a second person must approve this adjustment." };
}

/** Credits every day of rent that has ended now, instead of waiting for the next automatic run. */
export async function runPayoutsAction(): Promise<FormState> {
  let result: { credited: number };
  try {
    result = await authFetch<{ credited: number }>("/api/v1/admin/payouts/run", { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath("/platform/payouts");
  revalidatePath("/platform/ledger", "layout");
  return { success: result.credited === 0 ? "Nothing was due." : `Credited ${result.credited} day(s) of returns to investors' wallets.` };
}
