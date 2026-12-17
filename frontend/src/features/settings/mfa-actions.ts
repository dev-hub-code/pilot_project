"use server";

import { redirect } from "next/navigation";
import { renderSVG } from "uqr";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import { BackendError } from "@/lib/server/backend-client";
import type { FormState } from "@/validators/form-state";

/** Turning two-step sign-in on: the password, then the app's first code, then the recovery codes (shown once). */
export type MfaSetupState = FormState & {
  setup?: { token: string; secret: string; qrSvg: string };
  recoveryCodes?: string[];
};

export async function mfaSetupAction(previous: MfaSetupState, formData: FormData): Promise<MfaSetupState> {
  if (formData.get("step") === "cancel") return {};
  return previous.setup ? confirmSetup(previous.setup, formData) : startSetup(formData);
}

async function startSetup(formData: FormData): Promise<MfaSetupState> {
  const password = String(formData.get("password") ?? "");
  if (!password) return { fieldErrors: { password: "Enter your password" } };
  try {
    const setup = await authFetch<{ mfaToken: string; secret: string; otpauthUri: string }>("/api/v1/auth/mfa/enroll", {
      method: "POST",
      json: { password },
    });
    return { setup: { token: setup.mfaToken, secret: setup.secret, qrSvg: renderSVG(setup.otpauthUri, { border: 2 }) } };
  } catch (error) {
    return describe(error);
  }
}

async function confirmSetup(setup: NonNullable<MfaSetupState["setup"]>, formData: FormData): Promise<MfaSetupState> {
  const code = digits(formData);
  if (!/^\d{6}$/.test(code)) return { setup, fieldErrors: { code: "Enter the 6-digit code from the app" } };
  try {
    // The page is not revalidated here: that would take the recovery codes off the screen before they are saved.
    return await authFetch<{ recoveryCodes: string[] }>("/api/v1/auth/mfa/enroll/confirm", {
      method: "POST",
      json: { mfaToken: setup.token, code },
    });
  } catch (error) {
    const failed = describe(error);
    // 422: the setup expired or ran out of attempts, so it starts again from the password.
    return error instanceof BackendError && error.status === 422 ? failed : { ...failed, setup };
  }
}

/** Turns it off, or (step "send-email") emails a code to do so for someone without their phone. */
export async function mfaTurnOffAction(_previous: FormState, formData: FormData): Promise<FormState> {
  if (formData.get("step") === "send-email") {
    try {
      await authFetch<void>("/api/v1/auth/mfa/email-code", { method: "POST" });
      return { success: "A code is on its way to your email. Enter it below with your password. Check your spam folder too." };
    } catch (error) {
      return describe(error);
    }
  }
  const password = String(formData.get("password") ?? "");
  const code = String(formData.get("code") ?? "").trim();
  if (!password || !code) {
    return { fieldErrors: { ...(password ? {} : { password: "Enter your password" }), ...(code ? {} : { code: "Enter a code" }) } };
  }
  try {
    await authFetch<void>("/api/v1/auth/mfa/disable", { method: "POST", json: { password, code } });
  } catch (error) {
    return describe(error);
  }
  redirect("/settings/security?done=off");
}

function digits(formData: FormData): string {
  return String(formData.get("code") ?? "").replace(/\s/g, "");
}

/** Wrong passwords and codes are shown on their fields. */
function describe(error: unknown): FormState {
  if (error instanceof BackendError && error.apiError && !error.apiError.fieldErrors?.length) {
    const { code, message } = error.apiError;
    if (code === "VALIDATION_FAILED") return { fieldErrors: { password: `${message}.` } };
    if (code === "INVALID_VERIFICATION_CODE") return { fieldErrors: { code: `${message}.` } };
    if (code === "TOO_MANY_REQUESTS") return { error: "Too many attempts. Please wait a while and try again." };
  }
  return failureState(error);
}
