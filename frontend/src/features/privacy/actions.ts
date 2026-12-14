"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import { type FormState, firstErrors } from "@/validators/form-state";
import { complaintSchema, correctionSchema, deletionSchema, nomineeSchema } from "@/validators/privacy";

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

const PAGE = "/settings/privacy";
const MINE = "/api/v1/users/me/privacy";

const fields = (formData: FormData, names: readonly string[]) =>
  Object.fromEntries(names.map((name) => [name, String(formData.get(name) ?? "")]));

export async function requestCorrectionAction(_p: FormState, formData: FormData): Promise<FormState> {
  const input = fields(formData, ["firstName", "lastName", "dateOfBirth", "nationality", "details"]);
  const parsed = correctionSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  const { details, ...correction } = parsed.data;
  return send({ type: "CORRECTION", details, correction }, input);
}

export async function requestDeletionAction(_p: FormState, formData: FormData): Promise<FormState> {
  const input = fields(formData, ["details"]);
  const parsed = deletionSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  return send({ type: "DELETION", ...parsed.data }, input);
}

export async function complainAction(_p: FormState, formData: FormData): Promise<FormState> {
  const input = fields(formData, ["details"]);
  const parsed = complaintSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  return send({ type: "COMPLAINT", ...parsed.data }, input);
}

async function send(json: object, input: Record<string, string>): Promise<FormState> {
  try {
    await authFetch(`${MINE}/requests`, { method: "POST", json });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(PAGE);
  return { success: "Sent. We will answer within 90 days." };
}

export async function cancelRequestAction(requestId: string, _p: FormState): Promise<FormState> {
  try {
    await authFetch(`${MINE}/requests/${encodeURIComponent(requestId)}/cancel`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(PAGE);
  return {};
}

export async function withdrawConsentAction(_p: FormState): Promise<FormState> {
  try {
    await authFetch(`${MINE}/withdraw-consent`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath("/", "layout");
  return {};
}

export async function saveNomineeAction(_p: FormState, formData: FormData): Promise<FormState> {
  const input = fields(formData, ["name", "relationship", "phone", "email"]);
  const parsed = nomineeSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(`${MINE}/nominee`, { method: "PUT", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(PAGE);
  return { success: "Nominee saved." };
}

export async function removeNomineeAction(_p: FormState): Promise<FormState> {
  try {
    await authFetch(`${MINE}/nominee`, { method: "DELETE" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(PAGE);
  return {};
}
