"use client";

import { KeepValues } from "@/components/ui/keep-values";
import Link from "next/link";
import { useActionState, useState } from "react";
import { Check, Copy, KeyRound, ShieldCheck } from "lucide-react";
import { Alert } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { TextField } from "@/components/ui/text-field";
import { copyText } from "@/utils/clipboard";
import { type LoginState, loginAction, mfaVerifyAction } from "./actions";

/**
 * The sign-in form, shared by the investor and staff sign-in pages. Anything that differs comes from the page (rendered
 * on the server), so this script holds nothing about either page that the other could show. Staff sign in in two
 * steps: the password, then a code from their authenticator app (added at their first sign-in).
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
  const [state, formAction, pending] = useActionState<LoginState, FormData>(mfaVerifyAction, initial);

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

  const { enrollment, secret, qrSvg } = state.mfa;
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
          {qrSvg && (
            <div
              role="img"
              aria-label="QR code to add SeaLease to your authenticator app"
              className="mx-auto w-52 rounded-xl border border-border bg-white p-2 [&>svg]:h-auto [&>svg]:w-full"
              dangerouslySetInnerHTML={{ __html: qrSvg }}
            />
          )}
          {secret && <SetupKey secret={secret} />}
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
          No phone? Enter one of your recovery codes instead. Lost both? Ask an administrator to reset your two-step sign-in.
        </p>
      )}
      <Button type="submit" className="w-full" disabled={pending}>
        {pending ? "Checking…" : enrollment ? "Turn on and sign in" : "Verify"}
      </Button>
    </form>
  );
}

/** The secret as text, for apps that cannot scan (typed in as a "setup key"). */
function SetupKey({ secret }: { secret: string }) {
  const [copied, setCopied] = useState(false);
  const grouped = secret.match(/.{1,4}/g)?.join(" ") ?? secret;
  return (
    <details className="rounded-xl border border-border px-4 py-3 text-sm">
      <summary className="cursor-pointer text-muted">Can&apos;t scan? Enter a setup key instead</summary>
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <code className="min-w-0 flex-1 font-mono text-sm tracking-wider break-all select-all">{grouped}</code>
        <Button type="button" variant="secondary" className="gap-2" onClick={async () => {
          if (await copyText(secret)) setCopied(true);
        }}>
          {copied ? <Check aria-hidden="true" className="size-4" /> : <Copy aria-hidden="true" className="size-4" />}
          {copied ? "Copied" : "Copy"}
        </Button>
      </div>
      <p className="mt-2 text-xs text-muted">Choose a time-based key. Account: your work email.</p>
    </details>
  );
}

/** The recovery codes of a newly added authenticator, shown once. The session is already open. */
function RecoveryCodes({ codes, continueTo }: { codes: string[]; continueTo: string }) {
  const [copied, setCopied] = useState(false);
  const [saved, setSaved] = useState(false);
  return (
    <div className="space-y-5">
      <div className="space-y-1 text-sm">
        <p className="font-semibold">Two-step sign-in is on. Save your recovery codes</p>
        <p className="text-muted">
          If you lose your phone, each of these codes signs you in once instead of the app. Keep them somewhere safe,
          such as a password manager. They are shown only now.
        </p>
      </div>
      <ul className="grid grid-cols-2 gap-2 rounded-xl border border-border bg-surface p-4 font-mono text-sm">
        {codes.map((code) => <li key={code} className="select-all">{code}</li>)}
      </ul>
      <Button type="button" variant="secondary" className="w-full gap-2" onClick={async () => {
        if (await copyText(codes.join("\n"))) setCopied(true);
      }}>
        {copied ? <Check aria-hidden="true" className="size-4" /> : <Copy aria-hidden="true" className="size-4" />}
        {copied ? "Copied" : "Copy all codes"}
      </Button>
      <label className="flex items-start gap-2 text-sm">
        <input type="checkbox" className="mt-0.5" checked={saved} onChange={(e) => setSaved(e.target.checked)} />
        I have saved my recovery codes
      </label>
      {/* A full navigation, so the console loads with the new session's cookies. */}
      <a
        href={continueTo}
        aria-disabled={!saved}
        onClick={(e) => { if (!saved) e.preventDefault(); }}
        className={`inline-flex min-h-10 w-full items-center justify-center rounded-lg bg-ink px-4 text-sm font-medium text-on-ink transition-opacity dark:bg-gold dark:text-on-gold ${saved ? "hover:opacity-90" : "pointer-events-none opacity-50"}`}
      >
        Continue
      </a>
    </div>
  );
}
