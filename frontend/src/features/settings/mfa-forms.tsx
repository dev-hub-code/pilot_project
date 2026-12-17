"use client";

import { useActionState, useState } from "react";
import { Button } from "@/components/ui/button";
import { FormFeedback } from "@/components/ui/form-feedback";
import { TextField } from "@/components/ui/text-field";
import { AuthenticatorKey, RecoveryCodes } from "@/features/auth/mfa-setup";
import type { FormState } from "@/validators/form-state";
import { type MfaSetupState, mfaDisableAction, mfaSetupAction } from "./mfa-actions";

/** Turns two-step sign-in on, in steps: the password, the app's first code, and the recovery codes. */
export function MfaTurnOn() {
  const [state, formAction, pending] = useActionState<MfaSetupState, FormData>(mfaSetupAction, {});
  const errors = state.fieldErrors ?? {};

  if (state.recoveryCodes) {
    return <RecoveryCodes codes={state.recoveryCodes} continueTo="/settings/security?done=on" />;
  }
  if (state.setup) {
    return (
      <form key={state.setup.token} action={formAction} className="space-y-4" noValidate>
        <FormFeedback state={state} />
        <p className="text-muted">
          Scan this code with an authenticator app (Google Authenticator, Microsoft Authenticator, Authy or 1Password),
          then enter the 6-digit code it shows.
        </p>
        <AuthenticatorKey qrSvg={state.setup.qrSvg} secret={state.setup.secret} account="your email" />
        <TextField label="Code from the app" name="code" inputMode="numeric" autoComplete="one-time-code" autoFocus required
          maxLength={7} error={errors.code} />
        <div className="flex flex-wrap gap-3">
          <Button type="submit" disabled={pending}>{pending ? "Checking…" : "Turn on"}</Button>
          <Button type="submit" name="step" value="cancel" variant="quiet" disabled={pending}>Cancel</Button>
        </div>
      </form>
    );
  }
  return (
    <form key="password" action={formAction} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <p className="text-muted">
        Optional, and recommended: someone who learns your password still can&apos;t sign in without your phone. Enter your
        password to set it up.
      </p>
      <TextField label="Password" name="password" type="password" autoComplete="current-password" required error={errors.password} />
      <Button type="submit" disabled={pending}>{pending ? "Checking…" : "Set up two-step sign-in"}</Button>
    </form>
  );
}

/** Disable, then the password to confirm: a browser left open is not enough to turn it off. */
export function MfaDisable() {
  const [asking, setAsking] = useState(false);
  return (
    <div className="space-y-4 border-t border-border pt-5">
      <p className="text-muted">New phone? Disable two-step sign-in here, then set it up again with the new one.</p>
      {asking
        ? <DisableForm cancel={() => setAsking(false)} />
        : <Button type="button" variant="danger" onClick={() => setAsking(true)}>Disable</Button>}
    </div>
  );
}

/** Its own component, so that cancelling also clears an earlier wrong-password error. */
function DisableForm({ cancel }: { cancel: () => void }) {
  const [state, formAction, pending] = useActionState<FormState, FormData>(mfaDisableAction, {});
  return (
    <form action={formAction} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <TextField label="Enter your password to disable it" name="password" type="password" autoComplete="current-password"
        autoFocus required error={state.fieldErrors?.password} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" variant="danger" disabled={pending}>{pending ? "Disabling…" : "Disable"}</Button>
        <Button type="button" variant="quiet" disabled={pending} onClick={cancel}>Cancel</Button>
      </div>
    </form>
  );
}
