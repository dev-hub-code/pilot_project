"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import type { FormState } from "@/validators/form-state";

const text = (formData: FormData, name: string) => String(formData.get(name) ?? "").trim();

export async function addNoteAction(investorId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const body = text(formData, "body");
  if (!body) return { fieldErrors: { body: "Write something" } };
  try {
    await authFetch(`/api/v1/admin/users/${encodeURIComponent(investorId)}/notes`, { method: "POST", json: { body } });
  } catch (error) {
    return failureState(error, { body });
  }
  revalidatePath(`/platform/users/${investorId}`);
  return { success: "Note added." };
}

export async function addFollowUpAction(investorId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const values = { subject: text(formData, "subject"), dueOn: text(formData, "dueOn") };
  if (!values.subject) return { fieldErrors: { subject: "Say what to do" }, values };
  if (!/^\d{4}-\d{2}-\d{2}$/.test(values.dueOn)) return { fieldErrors: { dueOn: "Choose a day" }, values };
  try {
    await authFetch(`/api/v1/admin/users/${encodeURIComponent(investorId)}/follow-ups`, { method: "POST", json: values });
  } catch (error) {
    return failureState(error, values);
  }
  refresh(investorId);
  return { success: "Follow-up added." };
}

export async function completeFollowUpAction(investorId: string, followUpId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const outcome = text(formData, "outcome");
  if (!outcome) return { fieldErrors: { outcome: "Say how it went" } };
  try {
    await authFetch(`/api/v1/admin/follow-ups/${encodeURIComponent(followUpId)}/complete`, { method: "POST", json: { outcome } });
  } catch (error) {
    return failureState(error, { outcome });
  }
  refresh(investorId);
  return { success: "Done." };
}

function refresh(investorId: string) {
  revalidatePath(`/platform/users/${investorId}`);
  revalidatePath("/platform/follow-ups");
  revalidatePath("/platform");
}
