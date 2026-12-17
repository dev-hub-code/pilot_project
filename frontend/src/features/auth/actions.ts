"use server";

import { revalidatePath } from "next/cache";
import { renderSVG } from "uqr";
import { cookies, headers } from "next/headers";
import { redirect, unstable_rethrow } from "next/navigation";
import { BackendError, backendFetch } from "@/lib/server/backend-client";
import {
  type AuthTokens,
  cookieNames,
  writeSessionCookies,
} from "@/lib/server/auth/cookies";
import { forwardedClientHeaders } from "@/lib/server/request-context";
import { safeRedirectPath } from "@/utils/redirect";
import { hasStaffAccess, isInvestor } from "@/lib/permissions";
import { authFetch } from "@/lib/server/auth/session";
import { verifyAccessToken } from "@/lib/server/auth/tokens";
import { getOnboarding } from "@/lib/server/onboarding";
import { STAFF_ONLY_MESSAGE } from "./portals";
import {
  acceptInvitationSchema,
  changePasswordSchema,
  type FormState,
  firstErrors,
  loginSchema,
  registerSchema,
  forgotPasswordSchema,
  resendVerificationSchema,
  resetPasswordSchema,
  verifyCodeSchema,
} from "@/validators/auth";

/** Messages for backend error codes; anything unexpected gets a generic message. */
const MESSAGES: Record<string, string> = {
  INVALID_CREDENTIALS: "Invalid email or password.",
  ACCOUNT_LOCKED: "Too many failed attempts. Your account is temporarily locked; try again later.",
  ACCOUNT_DISABLED: "This account is not active. Please contact support.",
  TEMPORARY_PASSWORD_EXPIRED: "Your temporary password has expired. Ask an administrator for a new one.",
  EMAIL_ALREADY_REGISTERED: "An account with this email already exists.",
  TOO_MANY_REQUESTS: "Too many attempts. Please wait a moment and try again.",
  MFA_CODE_INVALID: "That code is not right. Enter the newest code from your authenticator app.",
  MFA_CHALLENGE_EXPIRED: "This sign-in expired or had too many wrong codes. Please sign in again.",
};

/** The password was right and a code from the authenticator app is needed (staff, and investors who turned it on). */
interface MfaChallenge {
  mfaRequired: true;
  mfaToken: string;
  expiresAt: string;
  enrollmentRequired: boolean;
  secret: string | null;
  otpauthUri: string | null;
  /** An investor's account: it may be emailed a code when the app is lost. Staff ask an administrator. */
  emailReset: boolean;
}

/** The sign-in form's state: the password step, then the code step, then (after adding an app) the recovery codes. */
export type LoginState = FormState & {
  mfa?: {
    token: string;
    /** No authenticator yet: the user adds one by scanning qrSvg (or typing secret) before entering a code. */
    enrollment: boolean;
    secret?: string;
    qrSvg?: string;
    /** Whether a lost app can be reset by email (investors). */
    emailReset?: boolean;
    /** A reset code was emailed: it is asked for instead of the app's. */
    emailSent?: boolean;
  };
  /** Shown once after an authenticator was added; the session is already open. */
  recoveryCodes?: string[];
  continueTo?: string;
};

/**
 * Investors sign in at /login and staff at /platform/login. Each page refuses the other kind of account: the session the
 * backend just issued is revoked at once, and no cookie is set. /login gives no hint that the staff sign-in exists.
 */
export async function loginAction(_previous: LoginState, formData: FormData): Promise<LoginState> {
  const input = { email: formData.get("email"), password: formData.get("password") };
  const values = { email: String(input.email ?? "") };
  const parsed = loginSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values };
  const staffPortal = formData.get("portal") === "staff";

  let target: string;
  try {
    const clientHeaders = forwardedClientHeaders(await headers());
    const result = await backendFetch<AuthTokens | MfaChallenge>("/api/v1/auth/login", {
      method: "POST",
      json: parsed.data,
      headers: clientHeaders,
    });
    if ("mfaRequired" in result) {
      // Each page refuses the other kind of account before its code step, as finishSignIn does after it: the investor
      // page as it would a wrong password. No session was opened, so there is nothing to revoke.
      if (staffPortal === result.emailReset) {
        return { error: staffPortal ? STAFF_ONLY_MESSAGE : MESSAGES.INVALID_CREDENTIALS, values };
      }
      return { values, mfa: mfaStep(result) };
    }
    const finished = await finishSignIn(result, staffPortal, clientHeaders, formData.get("next"));
    if ("error" in finished) return { error: finished.error, values };
    target = finished.target;
  } catch (error) {
    return { error: describe(error), values };
  }
  redirect(target);
}

function mfaStep(challenge: MfaChallenge): NonNullable<LoginState["mfa"]> {
  if (!challenge.enrollmentRequired || !challenge.secret || !challenge.otpauthUri) {
    return { token: challenge.mfaToken, enrollment: false, emailReset: challenge.emailReset };
  }
  return {
    token: challenge.mfaToken,
    enrollment: true,
    secret: challenge.secret,
    qrSvg: renderSVG(challenge.otpauthUri, { border: 2 }),
  };
}

/**
 * Keeps a sign-in only on its own page (staff at /platform/login, investors at /login), writes the session cookies and
 * says where to go. A refused sign-in's session is revoked at once.
 */
async function finishSignIn(tokens: AuthTokens, staffPortal: boolean, clientHeaders: Record<string, string>,
  next: FormDataEntryValue | null): Promise<{ target: string } | { error: string }> {
  const claims = await verifyAccessToken(tokens.accessToken);
  const staff = claims != null && hasStaffAccess(claims.permissions) && !isInvestor(claims.permissions);
  if (staff !== staffPortal) {
    await backendFetch<void>("/api/v1/auth/logout", { method: "POST", json: { refreshToken: tokens.refreshToken }, headers: clientHeaders })
      .catch((error: unknown) => console.error("Could not revoke a refused sign-in", error));
    // The investor page answers a staff account as it would a wrong password, so it reveals nothing about staff.
    return { error: staffPortal ? STAFF_ONLY_MESSAGE : (MESSAGES.INVALID_CREDENTIALS ?? "Invalid email or password.") };
  }
  writeSessionCookies(await cookies(), tokens);
  const home = staff ? "/platform" : "/dashboard";
  const wanted = safeRedirectPath(next, home);
  // A staff sign-in only returns to the staff area, an investor one only to the investor pages.
  return { target: staffPortal === isStaffPath(wanted) ? wanted : home };
}

/** The second step of a sign-in; the button pressed says which part of it ("step", none for the app's code). */
export async function mfaStepAction(previous: LoginState, formData: FormData): Promise<LoginState> {
  switch (formData.get("step")) {
    case "send-email": return sendMfaResetCode(previous);
    case "reset": return resetMfaByEmail(previous, formData);
    case "use-app": return previous.mfa ? { values: previous.values, mfa: { ...previous.mfa, emailSent: false } } : previous;
    default: return verifyMfaCode(previous, formData);
  }
}

/** Emails an investor who lost their authenticator app a code to turn two-step sign-in off with. */
async function sendMfaResetCode(previous: LoginState): Promise<LoginState> {
  if (!previous.mfa) return { error: MESSAGES.MFA_CHALLENGE_EXPIRED, values: previous.values };
  const { values, mfa } = previous;
  try {
    await backendFetch<void>("/api/v1/auth/mfa/reset/request", {
      method: "POST",
      json: { mfaToken: mfa.token },
      headers: forwardedClientHeaders(await headers()),
    });
  } catch (error) {
    if (isExpiredStep(error)) return { error: describe(error), values };
    return { error: describe(error), values, mfa };
  }
  return { success: "A code is on its way. Check your inbox and spam folder.", values, mfa: { ...mfa, emailSent: true } };
}

/** The emailed code: two-step sign-in is turned off, and the investor lands where they can set it up again. */
async function resetMfaByEmail(previous: LoginState, formData: FormData): Promise<LoginState> {
  if (!previous.mfa) return { error: MESSAGES.MFA_CHALLENGE_EXPIRED, values: previous.values };
  const { values, mfa } = previous;
  const code = String(formData.get("code") ?? "").replace(/\s/g, "");
  if (!/^\d{6}$/.test(code)) return { values, mfa, fieldErrors: { code: "Enter the 6-digit code from the email" } };
  try {
    const clientHeaders = forwardedClientHeaders(await headers());
    const tokens = await backendFetch<AuthTokens>("/api/v1/auth/mfa/reset/confirm", {
      method: "POST",
      json: { mfaToken: mfa.token, code },
      headers: clientHeaders,
    });
    const finished = await finishSignIn(tokens, false, clientHeaders, null);
    if ("error" in finished) return { error: finished.error, values };
  } catch (error) {
    if (error instanceof BackendError && error.apiError?.code === "INVALID_RESET_CODE") {
      return { values, mfa, fieldErrors: { code: `${error.apiError.message}.` } };
    }
    if (isExpiredStep(error)) return { error: describe(error), values };
    return { error: describe(error), values, mfa };
  }
  redirect("/settings/security?done=reset");
}

function isExpiredStep(error: unknown): boolean {
  return error instanceof BackendError && error.apiError?.code === "MFA_CHALLENGE_EXPIRED";
}

/**
 * A code from the authenticator app (or a recovery code). After adding an app the recovery codes are shown once before
 * continuing; otherwise it goes straight on.
 */
async function verifyMfaCode(previous: LoginState, formData: FormData): Promise<LoginState> {
  const code = String(formData.get("code") ?? "").trim();
  if (!previous.mfa) return { error: MESSAGES.MFA_CHALLENGE_EXPIRED };
  if (!code) return { ...previous, error: undefined, success: undefined, fieldErrors: { code: "Enter the code from your authenticator app." } };
  const staffPortal = formData.get("portal") === "staff";

  let target: string;
  try {
    const clientHeaders = forwardedClientHeaders(await headers());
    const result = await backendFetch<AuthTokens & { recoveryCodes: string[] | null }>("/api/v1/auth/mfa/verify", {
      method: "POST",
      json: { mfaToken: previous.mfa.token, code },
      headers: clientHeaders,
    });
    const finished = await finishSignIn(result, staffPortal, clientHeaders, formData.get("next"));
    if ("error" in finished) return { error: finished.error, values: previous.values };
    if (result.recoveryCodes?.length) return { recoveryCodes: result.recoveryCodes, continueTo: finished.target };
    target = finished.target;
  } catch (error) {
    // A wrong code may be tried again; an expired sign-in goes back to the password.
    if (error instanceof BackendError && error.apiError?.code === "MFA_CODE_INVALID") {
      return { ...previous, fieldErrors: undefined, success: undefined, error: describe(error) };
    }
    return { error: describe(error), values: previous.values };
  }
  redirect(target);
}

function isStaffPath(path: string): boolean {
  return path === "/platform" || path.startsWith("/platform/");
}

export async function registerAction(_previous: FormState, formData: FormData): Promise<FormState> {
  const input = Object.fromEntries(
    ["firstName", "lastName", "email", "phone", "phoneCountry", "password", "confirmPassword", "referralCode", "acceptTerms", "privacyNoticeVersion", "agreePrivacy"]
      .map((k) => [k, formData.get(k) ?? ""]),
  );
  const values = {
    firstName: String(input.firstName),
    lastName: String(input.lastName),
    email: String(input.email),
    phone: String(input.phone),
    phoneCountry: String(input.phoneCountry),
    referralCode: String(input.referralCode),
    acceptTerms: String(input.acceptTerms),
    agreePrivacy: String(input.agreePrivacy),
  };
  const parsed = registerSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values };

  const { firstName, lastName, email, phone, phoneCountry, password, referralCode, privacyNoticeVersion } = parsed.data;
  const body = { firstName, lastName, email, phone, phoneCountry, password, acceptTerms: true, privacyNoticeVersion, ...(referralCode ? { referralCode } : {}) };
  let verifyEmail: string | null = null;
  try {
    const result = await backendFetch<AuthTokens | RegistrationPending>("/api/v1/auth/register", {
      method: "POST",
      json: body,
      headers: forwardedClientHeaders(await headers()),
    });
    if ("emailVerificationRequired" in result) verifyEmail = result.email;
    else writeSessionCookies(await cookies(), result);
  } catch (error) {
    if (error instanceof BackendError && error.apiError?.fieldErrors?.length) {
      const fieldErrors = Object.fromEntries(error.apiError.fieldErrors.map((f) => [f.field, f.message]));
      return { fieldErrors, values };
    }
    // A number already on another account is shown next to the field.
    if (error instanceof BackendError && error.apiError?.message?.includes("mobile number is already registered")) {
      return { fieldErrors: { phone: error.apiError.message }, values };
    }
    return { error: describe(error), values };
  }
  // No session yet: the account is activated by the link emailed to the user.
  if (verifyEmail) redirect(`/verify-email?email=${encodeURIComponent(verifyEmail)}`);
  redirect("/dashboard");
}

/** What the sign-up page shows for an invitation link, or why the link no longer works. */
export type InvitationLookup =
  | { ok: true; email: string; firstName: string; lastName: string; invitedBy: string; expiresAt: string }
  | { ok: false; message: string };

export async function lookupInvitation(token: string): Promise<InvitationLookup> {
  try {
    const details = await backendFetch<Omit<Extract<InvitationLookup, { ok: true }>, "ok">>(
      "/api/v1/auth/invitations/lookup", { method: "POST", json: { token } });
    return { ok: true, ...details };
  } catch (error) {
    if (error instanceof BackendError && error.status === 400) {
      return { ok: false, message: "This invitation link is invalid, has expired or has already been used. Ask SeaLease for a new one." };
    }
    return { ok: false, message: describe(error) };
  }
}

/** Opens the network investor account the client was invited to, and signs them in. */
export async function acceptInvitationAction(token: string, _previous: FormState, formData: FormData): Promise<FormState> {
  const input = Object.fromEntries(
    ["firstName", "lastName", "phone", "phoneCountry", "password", "confirmPassword", "acceptTerms", "privacyNoticeVersion", "agreePrivacy"]
      .map((k) => [k, formData.get(k) ?? ""]),
  );
  const values = {
    firstName: String(input.firstName),
    lastName: String(input.lastName),
    phone: String(input.phone),
    phoneCountry: String(input.phoneCountry),
    acceptTerms: String(input.acceptTerms),
    agreePrivacy: String(input.agreePrivacy),
  };
  const parsed = acceptInvitationSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values };

  const { firstName, lastName, phone, phoneCountry, password, privacyNoticeVersion } = parsed.data;
  try {
    const tokens = await backendFetch<AuthTokens>("/api/v1/auth/invitations/accept", {
      method: "POST",
      json: { token, firstName, lastName, phone, phoneCountry, password, acceptTerms: true, privacyNoticeVersion },
      headers: forwardedClientHeaders(await headers()),
    });
    writeSessionCookies(await cookies(), tokens);
  } catch (error) {
    if (error instanceof BackendError && error.apiError?.fieldErrors?.length) {
      const fieldErrors = Object.fromEntries(error.apiError.fieldErrors.map((f) => [f.field, f.message]));
      return { fieldErrors, values };
    }
    if (error instanceof BackendError && error.apiError?.message?.includes("mobile number is already registered")) {
      return { fieldErrors: { phone: error.apiError.message }, values };
    }
    if (error instanceof BackendError && error.apiError?.code === "INVALID_VERIFICATION_TOKEN") {
      return { error: error.apiError.message, values };
    }
    return { error: describe(error), values };
  }
  redirect("/dashboard");
}

/** The backend's answer to a sign-up that must confirm its email address before signing in. */
interface RegistrationPending {
  emailVerificationRequired: true;
  email: string;
}

/** Sends a fresh verification link. The answer is the same whether or not the address is registered. */
export async function resendVerificationAction(_previous: FormState, formData: FormData): Promise<FormState> {
  const email = String(formData.get("email") ?? "").trim();
  const values = { email };
  const parsed = resendVerificationSchema.safeParse({ email });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values };
  try {
    await backendFetch<void>("/api/v1/auth/verify-email/resend", {
      method: "POST",
      json: parsed.data,
      headers: forwardedClientHeaders(await headers()),
    });
  } catch (error) {
    return { error: describe(error), values };
  }
  return {
    success: "If that address belongs to an account waiting for confirmation, a new code and link are on their way. Check your inbox and spam folder.",
    values,
  };
}

/**
 * Confirms an email address with the 6-digit code from the verification email, then sends the user to sign in.
 * From the dashboard's reminder (stay=1) the user is already signed in: the dashboard is re-rendered instead. As the
 * first step of account setup (then=onboarding) it leads on to the next step.
 */
export async function verifyCodeAction(_previous: FormState, formData: FormData): Promise<FormState> {
  const email = String(formData.get("email") ?? "").trim();
  const values = { email };
  const parsed = verifyCodeSchema.safeParse({ email, code: formData.get("code") ?? "" });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values };
  try {
    await backendFetch<void>("/api/v1/auth/verify-email/code", {
      method: "POST",
      json: parsed.data,
      headers: forwardedClientHeaders(await headers()),
    });
  } catch (error) {
    // The backend says whether the code was wrong or the email has used up its attempts.
    if (error instanceof BackendError && error.apiError?.code === "INVALID_VERIFICATION_CODE" && error.apiError.message) {
      return { fieldErrors: { code: `${error.apiError.message}.` }, values };
    }
    return { error: describe(error), values };
  }
  if (formData.get("stay") === "1") {
    revalidatePath("/dashboard");
    return { success: "Your email address is confirmed.", values };
  }
  if (formData.get("then") === "onboarding") {
    // The steps above every profile page drop this one.
    revalidatePath("/profile", "layout");
    const next = await getOnboarding().then((o) => o.next, () => null);
    redirect(next ? `${next.href}?step=email` : "/profile");
  }
  redirect("/login?verified=1");
}

/**
 * Forgot password, step 1: emails a reset code and takes the user on to enter it. An address with no account is
 * reported on the email field.
 */
export async function requestPasswordResetAction(_previous: FormState, formData: FormData): Promise<FormState> {
  const email = String(formData.get("email") ?? "").trim();
  const values = { email };
  const parsed = forgotPasswordSchema.safeParse({ email });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values };
  try {
    await backendFetch<void>("/api/v1/auth/password-reset/request", {
      method: "POST",
      json: parsed.data,
      headers: forwardedClientHeaders(await headers()),
    });
  } catch (error) {
    if (error instanceof BackendError && error.apiError?.code === "EMAIL_NOT_REGISTERED") {
      return { fieldErrors: { email: "No account uses this email address. Check it, or create an account." }, values };
    }
    return { error: describe(error), values };
  }
  if (formData.get("stay") === "1") {
    return { success: "A new code is on its way. Check your inbox and spam folder.", values };
  }
  redirect(`/reset-password?email=${encodeURIComponent(parsed.data.email)}`);
}

/** Forgot password, step 2: the emailed code and a new password; then the user signs in with it. */
export async function resetPasswordAction(_previous: FormState, formData: FormData): Promise<FormState> {
  const email = String(formData.get("email") ?? "").trim();
  const values = { email };
  const parsed = resetPasswordSchema.safeParse({
    email,
    code: formData.get("code") ?? "",
    newPassword: formData.get("newPassword") ?? "",
    confirmPassword: formData.get("confirmPassword") ?? "",
  });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values };
  try {
    await backendFetch<void>("/api/v1/auth/password-reset/confirm", {
      method: "POST",
      json: { email: parsed.data.email, code: parsed.data.code, newPassword: parsed.data.newPassword },
      headers: forwardedClientHeaders(await headers()),
    });
  } catch (error) {
    if (error instanceof BackendError && error.apiError?.code === "INVALID_RESET_CODE" && error.apiError.message) {
      return { fieldErrors: { code: `${error.apiError.message}.` }, values };
    }
    if (error instanceof BackendError && error.apiError?.fieldErrors?.length) {
      return { fieldErrors: Object.fromEntries(error.apiError.fieldErrors.map((f) => [f.field, f.message])), values };
    }
    if (error instanceof BackendError && error.apiError?.code === "VALIDATION_FAILED" && error.apiError.message) {
      return { fieldErrors: { newPassword: error.apiError.message }, values };
    }
    return { error: describe(error), values };
  }
  redirect("/login?reset=1");
}

/** Confirms an email address with the token from the emailed link. */
export async function verifyEmailToken(token: string): Promise<{ ok: true } | { ok: false; message: string }> {
  try {
    await backendFetch<void>("/api/v1/auth/verify-email", { method: "POST", json: { token } });
    return { ok: true };
  } catch (error) {
    if (error instanceof BackendError && (error.apiError?.code === "INVALID_VERIFICATION_TOKEN" || error.status === 400)) {
      return { ok: false, message: "This link is invalid or has expired. Request a new one below." };
    }
    return { ok: false, message: describe(error) };
  }
}

function describe(error: unknown): string {
  if (error instanceof BackendError) {
    const code = error.apiError?.code;
    if (code && MESSAGES[code]) return MESSAGES[code];
    if (code === "VALIDATION_FAILED" && error.apiError?.message) return error.apiError.message;
    return `Something went wrong (reference ${error.correlationId}).`;
  }
  // Next.js navigation (e.g. a redirect for an ended session) is signalled by throwing; never swallow it.
  unstable_rethrow(error);
  console.error("Backend unreachable", error);
  return "The service is temporarily unavailable. Please try again.";
}

/**
 * Replaces the password (a temporary one, or any time from the profile). The backend ends the user's
 * other sessions; this one is renewed so its token no longer requires a password change.
 */
export async function changePasswordAction(_previous: FormState, formData: FormData): Promise<FormState> {
  const parsed = changePasswordSchema.safeParse({
    currentPassword: formData.get("currentPassword") ?? "",
    newPassword: formData.get("newPassword") ?? "",
    confirmPassword: formData.get("confirmPassword") ?? "",
  });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error) };
  try {
    await authFetch("/api/v1/auth/password", {
      method: "POST",
      json: { currentPassword: parsed.data.currentPassword, newPassword: parsed.data.newPassword },
    });
  } catch (error) {
    if (error instanceof BackendError && error.apiError?.code === "INVALID_CREDENTIALS") {
      return { fieldErrors: { currentPassword: "Current password is incorrect" } };
    }
    if (error instanceof BackendError && error.apiError?.fieldErrors?.length) {
      return { fieldErrors: Object.fromEntries(error.apiError.fieldErrors.map((f) => [f.field, f.message])) };
    }
    if (error instanceof BackendError && error.status < 500 && error.apiError?.message) {
      return { error: error.apiError.message };
    }
    return { error: describe(error) };
  }
  const jar = await cookies();
  const refreshToken = jar.get(cookieNames().refresh)?.value;
  let destination = "/dashboard";
  if (refreshToken) {
    try {
      const tokens = await backendFetch<AuthTokens>("/api/v1/auth/refresh", {
        method: "POST",
        json: { refreshToken },
        headers: forwardedClientHeaders(await headers()),
      });
      writeSessionCookies(jar, tokens);
      const claims = await verifyAccessToken(tokens.accessToken);
      if (claims && hasStaffAccess(claims.permissions)) destination = "/platform";
      // Only a path in Settings: never an open redirect.
      const returnTo = String(formData.get("returnTo") ?? "");
      if (returnTo.startsWith("/settings/")) destination = returnTo;
    } catch {
      destination = "/login";
    }
  }
  redirect(destination);
}
