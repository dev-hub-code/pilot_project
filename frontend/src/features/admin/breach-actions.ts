"use server";

import { revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { failureState } from "@/lib/server/action-errors";
import { authFetch } from "@/lib/server/auth/session";
import type { BreachView } from "@/types/privacy";
import { type FormState, firstErrors } from "@/validators/form-state";
import { breachSchema } from "@/validators/privacy";

const API = "/api/v1/admin/breach-notices";
const PAGE = "/platform/breach-notices";
const FIELDS = ["title", "discoveredAt", "whatHappened", "consequences", "ourMeasures", "yourSteps", "contact", "audience", "chosenEmails"];
const one = (id: string) => `${API}/${encodeURIComponent(id)}`;

/** Saves a draft: a new one (then opened), or changes to an existing one. */
export async function saveBreachAction(id: string | null, _p: FormState, formData: FormData): Promise<FormState> {
  const input = Object.fromEntries(FIELDS.map((name) => [name, String(formData.get(name) ?? "")]));
  const parsed = breachSchema.safeParse(input);
  if (!parsed.success) return { fieldErrors: firstErrors(parsed.error), values: input };
  let saved: BreachView;
  try {
    saved = await authFetch<BreachView>(id ? one(id) : API, { method: id ? "PUT" : "POST", json: parsed.data });
  } catch (error) {
    return failureState(error, input);
  }
  revalidatePath(PAGE, "layout");
  if (!id) redirect(`${PAGE}/${saved.id}`);
  return { success: "Draft saved." };
}

export async function deleteBreachAction(id: string, _p: FormState): Promise<FormState> {
  try {
    await authFetch(one(id), { method: "DELETE" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(PAGE, "layout");
  redirect(PAGE);
}

export async function testBreachAction(id: string, _p: FormState): Promise<FormState> {
  try {
    await authFetch(`${one(id)}/test`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  return { success: "Sent to your own email address. Read it as the people affected would." };
}

/** Sends the notice to everyone affected. The number typed has to be the number of people it goes to. */
export async function sendBreachAction(id: string, recipients: number, _p: FormState, formData: FormData): Promise<FormState> {
  const typed = String(formData.get("count") ?? "").trim();
  if (typed !== String(recipients)) return { fieldErrors: { count: `Type ${recipients} to confirm` }, values: { count: typed } };
  try {
    await authFetch(`${one(id)}/send`, { method: "POST", json: { recipients } });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(PAGE, "layout");
  return {};
}

export async function retryBreachAction(id: string, _p: FormState): Promise<FormState> {
  try {
    await authFetch(`${one(id)}/retry`, { method: "POST" });
  } catch (error) {
    return failureState(error);
  }
  revalidatePath(PAGE, "layout");
  return {};
}
