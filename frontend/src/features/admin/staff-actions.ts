"use server";

import { revalidatePath } from "next/cache";
import { authFetch } from "@/lib/server/auth/session";
import { failureState } from "@/lib/server/action-errors";
import type { StaffCredentials } from "@/types/staff";
import { type FormState, firstErrors } from "@/validators/form-state";
import { staffSchema } from "@/validators/staff";

/** Form state that can carry freshly issued credentials back to the page (never stored). */
export type CredentialsState = FormState & { credentials?: StaffCredentials };

/** The office type, and the branches when it is a branch. */
function place(formData: FormData) {
  const office = String(formData.get("office") ?? "HEAD_OFFICE");
  return { office, branches: office === "BRANCH" ? formData.getAll("branches").map(String) : [] };
}

export async function createStaffAction(_p: CredentialsState, formData: FormData): Promise<CredentialsState> {
  const input = {
    email: String(formData.get("email") ?? ""),
    firstName: String(formData.get("firstName") ?? ""),
    lastName: String(formData.get("lastName") ?? ""),
    managerId: String(formData.get("managerId") ?? ""),
  };
  const roles = formData.getAll("roles").map(String);
  const parsed = staffSchema.safeParse({ ...input, roles, ...place(formData) });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    const { email, firstName, lastName, managerId, branches } = parsed.data;
    const credentials = await authFetch<StaffCredentials>("/api/v1/admin/staff",
      { method: "POST", json: { email, firstName, lastName, managerId, branches, roles } });
    revalidatePath("/platform/staff", "layout");
    return {
      success: credentials.emailed ? "Employee account created and sign-in details emailed." : "Employee account created.",
      credentials,
    };
  } catch (error) {
    return failureState(error, input);
  }
}

export async function resetStaffPasswordAction(userId: string): Promise<CredentialsState> {
  try {
    const credentials = await authFetch<StaffCredentials>(
      `/api/v1/admin/users/${encodeURIComponent(userId)}/temporary-password`, { method: "POST" });
    revalidatePath(`/platform/users/${userId}`);
    return {
      success: `New temporary password issued${credentials.emailed ? " and emailed" : ""}. They have been signed out everywhere.`,
      credentials,
    };
  } catch (error) {
    return failureState(error);
  }
}

/** Who an employee reports to; empty for nobody. */
export async function updateManagerAction(userId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const managerId = String(formData.get("managerId") ?? "");
  try {
    await authFetch(`/api/v1/admin/staff/${encodeURIComponent(userId)}/manager`, { method: "PUT", json: { managerId: managerId || null } });
  } catch (error) {
    return failureState(error, { managerId });
  }
  revalidatePath("/platform/staff", "layout");
  return { success: "Saved.", values: { managerId } };
}

/** Changes someone's job: their roles, then their branches. In between they see nothing, never too much. */
export async function updateRolesAction(userId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const roles = formData.getAll("roles").map(String);
  const { office, branches } = place(formData);
  if (roles.length === 0) return { fieldErrors: { roles: "Choose their job" } };
  if (office === "BRANCH" && branches.length === 0) return { fieldErrors: { branches: "Choose at least one branch" } };
  try {
    await authFetch(`/api/v1/admin/users/${encodeURIComponent(userId)}/roles`, { method: "PUT", json: { roles } });
    if (office === "BRANCH") {
      await authFetch(`/api/v1/admin/staff/${encodeURIComponent(userId)}/branches`, { method: "PUT", json: { branches } });
    }
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(`/platform/users/${userId}`);
  revalidatePath("/platform/staff", "layout");
  return { success: "Job saved. If their access changed, they sign in again." };
}
