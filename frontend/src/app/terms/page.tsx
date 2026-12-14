import type { Metadata } from "next";
import { LegalPage } from "@/features/legal/legal-page";
import { backendFetch } from "@/lib/server/backend-client";
import type { TermsVersion } from "@/types/terms";

export const metadata: Metadata = {
  title: "Terms & Conditions",
  description: "The terms of using SeaLease, which everyone accepts when they create an account.",
};

// Super admins change the terms at any time: always show the version in force.
export const dynamic = "force-dynamic";

/** The terms and conditions in force, as super admins wrote them; linked from sign-up and the landing page footer. */
export default async function TermsPage() {
  const terms = await backendFetch<TermsVersion>("/api/v1/public/terms").catch(() => null);
  return <LegalPage label="Terms & Conditions" version={terms}
    unavailable="The terms and conditions could not be loaded. Please try again shortly." />;
}
