"use client";

import { KeepValues } from "@/components/ui/keep-values";
import Link from "next/link";
import { useActionState } from "react";
import { KeyRound, MailCheck, ShieldCheck } from "lucide-react";
import { Alert } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { TextField } from "@/components/ui/text-field";
import { Notice } from "@/components/ui/notice";
import { type LoginState, loginAction, mfaStepAction } from "./actions";
import { AuthenticatorKey, RecoveryCodes } from "./mfa-setup";

/**
 * The sign-in form, shared by the investor and staff sign-in pages. Anything that differs comes from the page (rendered
 * on the server), so this script holds nothing about either page that the other could show. Staff, and investors who
 * turned it on, sign in in two steps: the password, then a code from their authenticator app.
 */
export function LoginForm({ next, portal, emailLabel = "Email", footer }: {
  next?: string;
  /** Sent with the sign-in, so the server knows which page it came from; none for investors. */
  portal?: string;
  emailLabel?: string;
  footer?: React.ReactNode;
}) {
  const [state, formAction, pending] = useActionState<LoginState, FormData>(loginAction, {});

  if (state.mfa) {
    // A new step keyed by its challenge, so a fresh sign-in starts the code step afresh.
    return <MfaStep key={state.mfa.token} initial={state} next={next} portal={portal} />;
  }

  return (
    <form action={formAction} className="space-y-4" noValidate>
      <KeepValues state={state} />
      {state.error && (
        <Alert>{state.error}</Alert>
      )}
      {next && <input type="hidden" name="next" value={next} />}
      {portal && <input type="hidden" name="portal" value={portal} />}
      <TextField
        label={emailLabel}
        name="email"
        type="email"
        autoComplete="username"
        required
        defaultValue={state.values?.email}
        error={state.fieldErrors?.email}
      />
      <TextField
        label="Password"
        name="password"
        type="password"
        autoComplete="current-password"
        required
        error={state.fieldErrors?.password}
      />
      <p className="-mt-2 text-right text-sm">
        <Link href="/forgot-password" className="text-muted underline underline-offset-4 hover:text-foreground">
          Forgot password?
        </Link>
      </p>
      <Button type="submit" className="w-full" disabled={pending}>
        {pending ? "Signing in…" : "Sign in"}
      </Button>
      {footer}
    </form>
  );
}

/** The code step: adding the authenticator app first when the account has none, then the 6-digit code. */
function MfaStep({ initial, next, portal }: { initial: LoginState; next?: string; portal?: string }) {
  const [state, formAction, pending] = useActionState<LoginState, FormData>(mfaStepAction, initial);

  if (state.recoveryCodes) {
    return <RecoveryCodes codes={state.recoveryCodes} continueTo={state.continueTo ?? "/platform"} />;
  }
  if (!state.mfa) {
    // The sign-in expired or used up its attempts: start again from the password.
    return (
      <div className="space-y-4">
        {state.error && <Alert>{state.error}</Alert>}
        <Button type="button" className="w-full" onClick={() => window.location.reload()}>Sign in again</Button>
      </div>
    );
  }

  const { enrollment, secret, qrSvg, emailReset, emailSent } = state.mfa;
  if (emailSent) return <EmailedCodeStep state={state} formAction={formAction} pending={pending} />;
  return (
    <form action={formAction} className="space-y-5" noValidate>
      {next && <input type="hidden" name="next" value={next} />}
      {portal && <input type="hidden" name="portal" value={portal} />}
      {state.error && <Alert>{state.error}</Alert>}

      {enrollment ? (
        <div className="space-y-4">
          <div className="flex items-start gap-3">
            <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-gold/10 text-gold-text">
              <ShieldCheck className="size-5" />
            </span>
            <div className="space-y-1 text-sm">
              <p className="font-semibold">Set up two-step sign-in</p>
              <p className="text-muted">
                Staff accounts need a code from an authenticator app (Google Authenticator, Microsoft Authenticator,
                Authy or 1Password) each time they sign in. Scan this code with the app, then enter the 6-digit code it shows.
              </p>
            </div>
          </div>
          <AuthenticatorKey qrSvg={qrSvg} secret={secret} account="your work email" />
        </div>
      ) : (
        <div className="flex items-start gap-3">
          <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-gold/10 text-gold-text">
            <KeyRound className="size-5" />
          </span>
          <div className="space-y-1 text-sm">
            <p className="font-semibold">Enter your sign-in code</p>
            <p className="text-muted">Open your authenticator app and enter the 6-digit code for SeaLease.</p>
          </div>
        </div>
      )}

      <TextField
        label={enrollment ? "Code from the app" : "Authentication code"}
        name="code"
        inputMode={enrollment ? "numeric" : "text"}
        autoComplete="one-time-code"
        autoFocus
        required
        maxLength={20}
        error={state.fieldErrors?.code}
      />
      {!enrollment && (
        <p className="-mt-2 text-xs text-muted">
          No phone? Enter one of your recovery codes instead.
          {!emailReset && " Lost both? Ask an administrator to reset your two-step sign-in."}
        </p>
      )}
      <Button type="submit" className="w-full" disabled={pending}>
        {pending ? "Checking…" : enrollment ? "Turn on and sign in" : "Verify"}
      </Button>
      {emailReset && (
        <div className="space-y-2 border-t border-border pt-4 text-center">
          <p className="text-xs text-muted">Lost your phone and your recovery codes?</p>
          <Button type="submit" name="step" value="send-email" variant="secondary" className="w-full" disabled={pending}>
            Email me a reset code
          </Button>
        </div>
      )}
    </form>
  );
}

/** An investor who cannot use their app: the code emailed to them turns two-step sign-in off and signs them in. */
function EmailedCodeStep({ state, formAction, pending }: {
  state: LoginState;
  formAction: (formData: FormData) => void;
  pending: boolean;
}) {
  return (
    <form action={formAction} className="space-y-5" noValidate>
      {state.error && <Alert>{state.error}</Alert>}
      {state.success && <Notice tone="success">{state.success}</Notice>}
      <div className="flex items-start gap-3">
        <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-gold/10 text-gold-text">
          <MailCheck className="size-5" />
        </span>
        <div className="space-y-1 text-sm">
          <p className="font-semibold">Reset two-step sign-in</p>
          <p className="text-muted">
            Enter the 6-digit code we emailed{state.values?.email ? ` to ${state.values.email}` : " you"}. Two-step sign-in is
            then turned off and you are signed in; you can set it up again straight away.
          </p>
        </div>
      </div>
      <TextField key="email-code" label="Code from the email" name="code" inputMode="numeric" autoComplete="one-time-code" autoFocus
        required maxLength={6} placeholder="6-digit code" error={state.fieldErrors?.code} />
      <Button type="submit" name="step" value="reset" className="w-full" disabled={pending}>
        {pending ? "Checking…" : "Reset and sign in"}
      </Button>
      <div className="flex flex-wrap justify-between gap-2 text-sm">
        <button type="submit" name="step" value="send-email" disabled={pending} className="text-muted underline underline-offset-4 hover:text-foreground">
          Send a new code
        </button>
        <button type="submit" name="step" value="use-app" disabled={pending} className="text-muted underline underline-offset-4 hover:text-foreground">
          Use my app instead
        </button>
      </div>
    </form>
  );
}
