"use server";

import { revalidatePath } from "next/cache";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import type { StaffCredentials } from "@/types/staff";
import { type FormState, firstErrors } from "@/validators/form-state";
import { investorSchema, investorTypeSchema, inviteInvestorSchema } from "@/validators/investor";
import type { CredentialsState } from "./staff-actions";

/** Makes a network investor; their temporary password comes back once, to show on the page. */
export async function createInvestorAction(_p: CredentialsState, formData: FormData): Promise<CredentialsState> {
  const input = {
    firstName: String(formData.get("firstName") ?? ""),
    lastName: String(formData.get("lastName") ?? ""),
    email: String(formData.get("email") ?? ""),
    phone: String(formData.get("phone") ?? ""),
    phoneCountry: String(formData.get("phoneCountry") ?? ""),
    referralCode: String(formData.get("referralCode") ?? ""),
    branchId: String(formData.get("branchId") ?? ""),
  };
  const parsed = investorSchema.safeParse({ ...input, signupsJoinNetwork: formData.get("signupsJoinNetwork") === "on" });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  try {
    const credentials = await authFetch<StaffCredentials>("/api/v1/admin/investors", { method: "POST", json: parsed.data });
    revalidatePath("/platform/users", "layout");
    return {
      success: credentials.emailed ? "Investor account created and sign-in details emailed." : "Investor account created.",
      credentials,
    };
  } catch (error) {
    return failureState(error, input);
  }
}

/** Emails a client a link to open their own network investor account. For those who look after investors, leads or accounts. */
export async function inviteInvestorAction(_p: FormState, formData: FormData): Promise<FormState> {
  const input = {
    email: String(formData.get("email") ?? ""),
    firstName: String(formData.get("firstName") ?? ""),
    lastName: String(formData.get("lastName") ?? ""),
    branchId: String(formData.get("branchId") ?? ""),
  };
  const signupsJoinNetwork = formData.get("signupsJoinNetwork") === "on";
  const parsed = inviteInvestorSchema.safeParse({ ...input, signupsJoinNetwork });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: { ...input, signupsJoinNetwork: signupsJoinNetwork ? "on" : "" } };
  try {
    const sent = await authFetch<{ email: string; emailed: boolean }>("/api/v1/admin/investor-invitations", {
      method: "POST",
      json: parsed.data,
    });
    if (!sent.emailed) {
      return { error: `The invitation was saved but the email to ${sent.email} could not be sent. Try again in a few minutes.`, values: input };
    }
    // A fresh, empty form for the next client.
    return { success: `Invitation sent to ${sent.email}. The link works once, for 7 days.` };
  } catch (error) {
    return failureState(error, input);
  }
}

/**
 * Switches an investor between online and network, or changes whether a network investor's signups join the network.
 * The backend refuses while they have an order awaiting payment or a withdrawal in progress.
 */
export async function changeInvestorTypeAction(userId: string, _p: FormState, formData: FormData): Promise<FormState> {
  const input = {
    investorType: String(formData.get("investorType") ?? ""),
    reason: String(formData.get("reason") ?? ""),
    branchId: String(formData.get("branchId") ?? ""),
  };
  const parsed = investorTypeSchema.safeParse({ ...input, signupsJoinNetwork: formData.get("signupsJoinNetwork") === "on" });
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  const { investorType, signupsJoinNetwork, branchId, reason } = parsed.data;
  try {
    await authFetch(`/api/v1/admin/users/${encodeURIComponent(userId)}/investor-type`, {
      method: "PUT",
      json: { investorType, signupsJoinNetwork: investorType === "NETWORK" && signupsJoinNetwork, branchId, reason },
    });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(`/platform/users/${userId}`);
  revalidatePath("/platform/users");
  return { success: investorType === "NETWORK" ? "Now a network investor." : "Now an online investor." };
}
