"use client";

import { useState } from "react";
import { Check, Copy } from "lucide-react";
import { Button } from "@/components/ui/button";
import { copyText } from "@/utils/clipboard";

/** What an authenticator app needs to add SeaLease: the QR code to scan, or the key to type in. */
export function AuthenticatorKey({ qrSvg, secret, account }: {
  /** Drawn by the server from the account's setup link. */
  qrSvg?: string;
  secret?: string;
  /** The account name to type in with the key, e.g. "your email". */
  account: string;
}) {
  return (
    <>
      {qrSvg && (
        <div
          role="img"
          aria-label="QR code to add SeaLease to your authenticator app"
          className="mx-auto w-52 rounded-xl border border-border bg-white p-2 [&>svg]:h-auto [&>svg]:w-full"
          dangerouslySetInnerHTML={{ __html: qrSvg }}
        />
      )}
      {secret && <SetupKey secret={secret} account={account} />}
    </>
  );
}

/** The secret as text, for apps that cannot scan (typed in as a "setup key"). */
function SetupKey({ secret, account }: { secret: string; account: string }) {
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
      <p className="mt-2 text-xs text-muted">Choose a time-based key. Account: {account}.</p>
    </details>
  );
}

/** The recovery codes of a newly added authenticator, shown once. The session is already open. */
export function RecoveryCodes({ codes, continueTo }: { codes: string[]; continueTo: string }) {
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
      {/* A full navigation, so the next page loads with the new session and status. */}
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
