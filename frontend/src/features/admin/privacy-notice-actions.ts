"use server";

import { revalidatePath } from "next/cache";
import { authFetch } from "@/lib/server/auth/session";
import { failureState } from "@/lib/server/action-errors";
import { termsSchema } from "@/validators/terms";
import { type FormState, firstErrors } from "@/validators/form-state";

/** Publishes the privacy notice as a new version, which everyone is asked to agree to. */
export async function publishPrivacyNoticeAction(_p: FormState, formData: FormData): Promise<FormState> {
  const input = { title: String(formData.get("title") ?? ""), body: String(formData.get("body") ?? "") };
  const parsed = termsSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch("/api/v1/admin/privacy-notice", { method: "PUT", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath("/platform/platform-config/privacy");
  revalidatePath("/privacy");
  return { success: "Published. The Privacy notice page shows this now, and everyone is asked to agree to it." };
}
