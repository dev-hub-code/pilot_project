"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import { branchSchema } from "@/validators/branch";
import { type FormState, firstErrors } from "@/validators/form-state";

const BRANCHES = "/platform/branches";

const FIELDS = ["code", "name", "address", "city", "district", "state", "contactPhone", "openedOn"] as const;

/** Adds a branch, or updates {@code branchId} when given. */
export async function saveBranchAction(branchId: string | null, _p: FormState, formData: FormData): Promise<FormState> {
  const input = Object.fromEntries(FIELDS.map((f) => [f, String(formData.get(f) ?? "")]));
  const parsed = branchSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    await authFetch(branchId ? `/api/v1/admin/branches/${encodeURIComponent(branchId)}` : "/api/v1/admin/branches",
      { method: branchId ? "PUT" : "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(BRANCHES);
  return branchId ? { success: "Branch updated.", values: input } : { success: `${parsed.data.name} added.` };
}

export async function setBranchActiveAction(branchId: string, active: boolean): Promise<FormState> {
  try {
    await authFetch(`/api/v1/admin/branches/${encodeURIComponent(branchId)}/${active ? "activate" : "deactivate"}`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(BRANCHES);
  return { success: active ? "Branch activated." : "Branch deactivated." };
}

/** Moves an investor to another branch. */
export async function changeInvestorBranchAction(userId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const branchId = String(formData.get("branchId") ?? "");
  const reason = String(formData.get("reason") ?? "").trim();
  if (!branchId) return { fieldErrors: { branchId: "Choose a branch" }, values: { reason } };
  if (!reason) return { fieldErrors: { reason: "Say why, for their history" }, values: { branchId } };
  try {
    await authFetch(`/api/v1/admin/users/${encodeURIComponent(userId)}/branch`, { method: "PUT", json: { branchId, reason } });
  } catch (error) {
    return failureState(error, { branchId, reason });
  }
  revalidatePath("/platform/users", "layout");
  return { success: "Branch saved.", values: { branchId } };
}
