import type { Metadata } from "next";
import { Card } from "@/components/ui/card";
import { Notice } from "@/components/ui/notice";
import { ProfileForm } from "@/features/profile/profile-form";
import { isInvestor } from "@/lib/permissions";
import { authFetch, requireSession } from "@/lib/server/auth/session";
import { backendFetch } from "@/lib/server/backend-client";
import { getOnboarding, requireEmailVerified } from "@/lib/server/onboarding";
import type { Country } from "@/types/location";
import type { Profile } from "@/types/user";

export const metadata: Metadata = { title: "Profile" };

export default async function ProfilePage({ searchParams }: PageProps<"/profile">) {
  await requireEmailVerified();
  const fromEmail = (await searchParams).step === "email";
  const investor = isInvestor((await requireSession()).permissions);
  const [profile, countries, onboarding] = await Promise.all([
    authFetch<Profile>("/api/v1/users/me"),
    backendFetch<Country[]>("/api/v1/public/locations/countries"),
    // Only investors go through account setup; saving here leads on to its next step until it is finished.
    investor ? getOnboarding().catch(() => null) : null,
  ]);
  const inSetup = onboarding?.next != null;
  return (
    <div className="space-y-6">
      {fromEmail && <Notice tone="success">Your email address is confirmed. Next, fill in your personal details.</Notice>}
      {/* In account setup the wizard's heading names the step. */}
      <Card title={inSetup ? undefined : "Personal details"}>
        <ProfileForm profile={profile} countries={countries} inSetup={inSetup} />
      </Card>
    </div>
  );
}
