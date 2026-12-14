"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import type { FormState } from "@/validators/form-state";

/** A signed-in person agrees to the version of the privacy notice they were shown. */
export async function agreePrivacyAction(version: number, _p: FormState): Promise<FormState> {
  try {
    await authFetch("/api/v1/users/me/privacy-consent", { method: "POST", json: { version } });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath("/", "layout");
  return {};
}
