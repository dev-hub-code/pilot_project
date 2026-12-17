import { Card } from "@/components/ui/card";
import { resetMfaAction } from "@/features/admin/actions";
import { ReasonForm } from "@/features/admin/decision-forms";
import type { MfaStatus } from "@/types/staff";
import { formatDateTime } from "@/utils/format";

/**
 * An employee's two-step sign-in: whether it is set up, and the reset for a lost phone. The reset shows only to someone
 * who may reset it and never on their own account; the server checks both again.
 */
export function MfaCard({ userId, email, status, canReset }: {
  userId: string;
  email: string;
  /** From the MFA status endpoint; only `enabled` is known on pages that read the account alone. */
  status: Pick<MfaStatus, "enabled"> & Partial<MfaStatus>;
  canReset: boolean;
}) {
  return (
    <Card title="Two-step sign-in"
      description="Employees sign in with a code from an authenticator app, set up at their first sign-in.">
      <div className="space-y-4 text-sm">
        <p>
          Status: <span className="font-medium">{status.enabled ? "On" : "Not set up yet"}</span>
          {!status.enabled && <span className="text-muted"> (they will set it up at their next sign-in)</span>}
        </p>
        {status.enabled && (status.enrolledAt || status.recoveryCodesLeft !== undefined) && (
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1">
            {status.enrolledAt && <><dt className="text-muted">Set up</dt><dd>{formatDateTime(status.enrolledAt)}</dd></>}
            {status.recoveryCodesLeft !== undefined && (
              <><dt className="text-muted">Recovery codes left</dt><dd>{status.recoveryCodesLeft} of 10</dd></>
            )}
          </dl>
        )}
        {status.enabled && canReset && (
          <>
            <p className="text-muted">
              Lost phone and no recovery codes? Reset it after confirming who is asking: they are signed out everywhere and
              set up a new app at their next sign-in.
            </p>
            <ReasonForm action={resetMfaAction.bind(null, userId)} label="Reason" submitLabel="Reset two-step sign-in"
              variant="secondary"
              confirm={`Reset two-step sign-in for ${email}? Their authenticator app and recovery codes stop working, they are signed out everywhere, and they set up a new app at their next sign-in. Do this only after confirming who is asking.`} />
          </>
        )}
      </div>
    </Card>
  );
}
