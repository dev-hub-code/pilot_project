import type { Metadata } from "next";
import { Card } from "@/components/ui/card";
import { Notice } from "@/components/ui/notice";
import { StatusBadge } from "@/components/ui/status-badge";
import { ChangePasswordForm } from "@/features/auth/change-password-form";
import { MfaDisable, MfaTurnOn } from "@/features/settings/mfa-forms";
import { authFetch } from "@/lib/server/auth/session";
import type { MfaStatus } from "@/types/staff";
import { formatDateTime } from "@/utils/format";

export const metadata: Metadata = { title: "Security" };

const DONE: Record<string, string> = {
  on: "Two-step sign-in is on. You will need a code from your app each time you sign in.",
  off: "Two-step sign-in is off. You sign in with your password alone.",
  reset: "Two-step sign-in was reset and is now off. Set it up again below with your new phone or app.",
};

/** The password, and two-step sign-in: an investor's choice, and always on for staff (who reset it through an administrator). */
export default async function SecuritySettingsPage({ searchParams }: PageProps<"/settings/security">) {
  const [{ done, changed }, mfa] = await Promise.all([searchParams, authFetch<MfaStatus>("/api/v1/auth/mfa")]);
  const message = typeof done === "string" && (done === "on") === mfa.enabled ? DONE[done] : undefined;
  return (
    <div className="space-y-4">
      {message && <Notice tone="success">{message}</Notice>}
      {changed === "1" && <Notice tone="success">Password changed. Other devices have been signed out.</Notice>}
      <Card title="Password" description="Use a long passphrase you don&apos;t use anywhere else.">
        <ChangePasswordForm temporary={false} returnTo="/settings/security?changed=1" />
      </Card>
      <Card title="Two-step sign-in" description="A code from an authenticator app on your phone, as well as your password."
        actions={<StatusBadge tone={mfa.enabled ? "success" : "neutral"}>{mfa.enabled ? "On" : "Off"}</StatusBadge>}>
        <div className="space-y-5 text-sm">
          {mfa.enabled && (
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1">
              {mfa.enrolledAt && <><dt className="text-muted">Turned on</dt><dd>{formatDateTime(mfa.enrolledAt)}</dd></>}
              <dt className="text-muted">Recovery codes left</dt><dd>{mfa.recoveryCodesLeft} of 10</dd>
            </dl>
          )}
          {mfa.required
            ? <p className="text-muted">Two-step sign-in is required for staff accounts. Lost your phone? Ask an administrator to reset it.</p>
            : mfa.enabled ? <MfaDisable /> : <MfaTurnOn />}
        </div>
      </Card>
    </div>
  );
}
