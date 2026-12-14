import type { Metadata } from "next";
import { LegalPage } from "@/features/legal/legal-page";
import { getPrivacyNotice } from "@/lib/server/privacy-notice";

export const metadata: Metadata = {
  title: "Privacy Notice",
  description: "What personal data SeaLease collects, why, and your rights over it.",
};

// Super admins publish new versions at any time: always show the one in force.
export const dynamic = "force-dynamic";

/** The privacy notice in force; linked from sign-up, the enquiry form, identity verification and the footer. */
export default async function PrivacyPage() {
  return <LegalPage label="Privacy Notice" version={await getPrivacyNotice()}
    unavailable="The privacy notice is not available right now. Please try again later." />;
}
