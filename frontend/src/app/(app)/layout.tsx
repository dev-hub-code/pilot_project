import { AppShell } from "@/components/layout/app-shell";
import { PrivacyBanner } from "@/features/privacy/privacy-banner";
import { isInvestor } from "@/lib/permissions";
import { authFetch, requireSession } from "@/lib/server/auth/session";

export default async function AppLayout({ children }: LayoutProps<"/">) {
  const session = await requireSession();
  const investor = isInvestor(session.permissions);
  // Investors who have not agreed to the privacy notice in force are asked on every page until they do. If it cannot
  // be checked, the page still shows.
  const privacy = investor
    ? await authFetch<{ version: number | null; agreed: boolean }>("/api/v1/users/me/privacy-consent").catch(() => null)
    : null;
  // Staff use these pages too (profile, settings); their home is the admin dashboard.
  return (
    <AppShell session={session} home={investor ? "/dashboard" : "/platform"}>
      {privacy?.version && !privacy.agreed && <PrivacyBanner version={privacy.version} />}
      {children}
    </AppShell>
  );
}
