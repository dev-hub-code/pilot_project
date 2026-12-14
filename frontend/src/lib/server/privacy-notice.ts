import "server-only";
import { backendFetch } from "./backend-client";
import type { TermsVersion } from "@/types/terms";

/**
 * The privacy notice in force. Null until the first is published, and then nothing about it is shown or asked. Also
 * null when it cannot be loaded: the API still refuses a sign-up that did not agree to the notice in force.
 */
export async function getPrivacyNotice(): Promise<TermsVersion | null> {
  return backendFetch<{ notice: TermsVersion | null }>("/api/v1/public/privacy-notice").then((r) => r.notice, () => null);
}
