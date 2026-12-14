import type { Metadata } from "next";
import { RegisterForm } from "@/features/auth/register-form";
import { getPhoneCountries } from "@/lib/server/phone-countries";
import { getPrivacyNotice } from "@/lib/server/privacy-notice";

export const metadata: Metadata = { title: "Create account" };

export default async function RegisterPage({ searchParams }: PageProps<"/register">) {
  const ref = (await searchParams).ref;
  const referralCode = typeof ref === "string" ? ref.slice(0, 8).toUpperCase() : undefined;
  const [countries, privacy] = await Promise.all([getPhoneCountries(), getPrivacyNotice()]);
  return (
    <div className="space-y-5">
      <div className="space-y-1.5">
        <h1 className="text-3xl font-semibold tracking-tight">Create your account</h1>
        <p className="text-sm text-muted">Start investing with SeaLease.</p>
      </div>
      <RegisterForm referralCode={referralCode} countries={countries} privacyVersion={privacy?.version ?? null} />
    </div>
  );
}
