"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import type { Nominee } from "@/types/privacy";
import { type FormState, firstErrors } from "@/validators/form-state";
import { answerSchema, recordDeletionSchema } from "@/validators/privacy";

/** Answers a privacy request; which button was pressed ("complete" or "decline") says how. */
export async function answerPrivacyRequestAction(requestId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const how = formData.get("how") === "decline" ? "decline" : "complete";
  const input = { response: String(formData.get("response") ?? "") };
  const parsed = answerSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(`/api/v1/admin/privacy-requests/${encodeURIComponent(requestId)}/${how}`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath("/platform/privacy-requests");
  return { success: "Answered." };
}

/** Records a deletion request that came by email, phone, letter or in person. */
export async function recordDeletionAction(userId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = Object.fromEntries(["channel", "receivedOn", "identityCheck"].map((name) => [name, String(formData.get(name) ?? "")]));
  const parsed = recordDeletionSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(`/api/v1/admin/users/${encodeURIComponent(userId)}/deletion-request`, { method: "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(`/platform/users/${userId}`);
  revalidatePath("/platform/privacy-requests");
  return { success: "Recorded." };
}

export interface NomineeState {
  error?: string;
  /** Null when the person named no one; undefined until looked up. */
  nominee?: Nominee | null;
}

/** Looks up someone's nominee. Only on request, because each look is written to the audit log. */
export async function viewNomineeAction(userId: string, _p: NomineeState): Promise<NomineeState> {
  try {
    return { nominee: (await authFetch<Nominee | undefined>(`/api/v1/admin/users/${encodeURIComponent(userId)}/nominee`)) ?? null };
  } catch (error) {
    return { error: failureState(error).error };
  }
}
