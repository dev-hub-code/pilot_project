"use client";

import { ShieldCheck } from "lucide-react";
import Link from "next/link";
import { useActionState } from "react";
import { SubmitButton } from "@/components/ui/submit-button";
import type { FormState } from "@/validators/form-state";
import { agreePrivacyAction } from "./actions";

/** Asks an investor who has not agreed to the privacy notice in force: earlier accounts, and after each new version. */
export function PrivacyBanner({ version }: { version: number }) {
  const [state, action] = useActionState<FormState, FormData>(agreePrivacyAction.bind(null, version), {});
  return (
    <section aria-labelledby="privacy-banner" className="mb-6 flex flex-wrap items-center gap-4 rounded-2xl border border-gold/40 bg-gold/10 p-4 sm:p-5">
      <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-gold/20 text-gold-text">
        <ShieldCheck className="size-5" />
      </span>
      <div className="min-w-0 flex-1 basis-64 text-sm">
        <h2 id="privacy-banner" className="font-semibold">Please read our privacy notice</h2>
        <p className="text-muted">
          It explains what personal data we hold, why, and your rights.{" "}
          <Link href="/privacy" target="_blank" className="font-medium text-foreground underline decoration-gold decoration-2 underline-offset-4">
            Read the privacy notice
          </Link>
        </p>
        {state.error && <p role="alert" className="mt-1 text-rose-600 dark:text-rose-400">{state.error}</p>}
      </div>
      <form action={action}><SubmitButton pendingLabel="Saving…">I have read it and agree</SubmitButton></form>
    </section>
  );
}
