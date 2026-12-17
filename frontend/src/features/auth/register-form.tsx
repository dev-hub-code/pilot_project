"use client";

import { KeepValues } from "@/components/ui/keep-values";
import Link from "next/link";
import { useActionState } from "react";
import { Alert } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { PhoneField } from "@/components/ui/phone-field";
import { TextField } from "@/components/ui/text-field";
import { DEFAULT_PHONE_COUNTRY } from "@/lib/phone";
import { PrivacyConsent } from "@/features/privacy/privacy-consent";
import type { Country } from "@/types/location";
import type { FormState } from "@/validators/auth";
import { registerAction } from "./actions";
import { NewPasswordFields } from "./new-password-fields";

/**
 * @param countries      the country codes the mobile number can be in
 * @param privacyVersion the privacy notice in force; null while none is published
 */
export function RegisterForm({ referralCode, countries, privacyVersion }: {
  referralCode?: string;
  countries: Country[];
  privacyVersion: number | null;
}) {
  const [state, formAction, pending] = useActionState<FormState, FormData>(registerAction, {});
  const errors = state.fieldErrors ?? {};

  return (
    // A container: from 28rem wide, fields sit in pairs (the auth card widens for data-wide-form).
    <form action={formAction} data-wide-form className="@container space-y-4" noValidate>
      <KeepValues state={state} />
      {state.error && <Alert>{state.error}</Alert>}
      <div className="grid gap-4 @md:grid-cols-2">
        <TextField
          label="First name"
          name="firstName"
          autoComplete="given-name"
          required
          defaultValue={state.values?.firstName}
          error={errors.firstName}
        />
        <TextField
          label="Last name"
          name="lastName"
          autoComplete="family-name"
          required
          defaultValue={state.values?.lastName}
          error={errors.lastName}
        />
      </div>
      <div className="grid gap-4 @md:grid-cols-2">
        <TextField
          label="Email"
          name="email"
          type="email"
          autoComplete="email"
          required
          defaultValue={state.values?.email}
          error={errors.email}
        />
        <PhoneField
          label="Mobile number"
          countries={countries}
          placeholder="98765 43210"
          required
          defaultNumber={state.values?.phone}
          defaultCountry={state.values?.phoneCountry || DEFAULT_PHONE_COUNTRY}
          error={errors.phone ?? errors.phoneCountry}
        />
      </div>
      <NewPasswordFields errors={errors} />
      {/* Optional, so folded away unless a referral link filled it in or it needs fixing. Closed, it still posts. */}
      <details open={Boolean(referralCode || state.values?.referralCode || errors.referralCode)} className="group">
        <summary className="w-fit cursor-pointer list-none rounded text-sm font-medium text-gold-text underline-offset-4 hover:underline focus-visible:ring-2 focus-visible:ring-gold focus-visible:outline-none group-open:mb-3 [&::-webkit-details-marker]:hidden">
          Have a referral code?
        </summary>
        <TextField
          label="Referral code (optional)"
          name="referralCode"
          autoComplete="off"
          autoCapitalize="characters"
          maxLength={8}
          onInput={(event) => {
            const input = event.currentTarget;
            const caret = input.selectionStart;
            input.value = input.value.toUpperCase();
            input.setSelectionRange(caret, caret);
          }}
          defaultValue={state.values?.referralCode ?? referralCode}
          error={errors.referralCode}
        />
      </details>
      <div className="space-y-1">
        <label className="flex items-start gap-3 text-sm">
          <input type="checkbox" name="acceptTerms" className="mt-1 size-4 accent-gold"
            defaultChecked={state.values?.acceptTerms === "on"}
            aria-invalid={errors.acceptTerms ? true : undefined}
            aria-describedby={errors.acceptTerms ? "accept-terms-error" : undefined} />
          <span>
            I have read and accept the{" "}
            <Link href="/terms" target="_blank" className="font-medium underline decoration-gold decoration-2 underline-offset-4 hover:text-gold-text">
              Terms & conditions
            </Link>
          </span>
        </label>
        {errors.acceptTerms && <p id="accept-terms-error" className="text-xs text-rose-600 dark:text-rose-400">{errors.acceptTerms}</p>}
      </div>
      {privacyVersion !== null && (
        <PrivacyConsent id="agree-privacy" version={privacyVersion} checked={state.values?.agreePrivacy === "on"} error={errors.agreePrivacy}>
          I agree to SeaLease using my personal data to open and run my account, as described in the
        </PrivacyConsent>
      )}
      <Button type="submit" className="w-full" disabled={pending}>
        {pending ? "Creating account…" : "Create account"}
      </Button>
      <p className="text-center text-sm text-muted">
        Already have an account?{" "}
        <Link href="/login" className="font-medium text-foreground underline decoration-gold decoration-2 underline-offset-4 hover:text-gold-text">
          Sign in
        </Link>
      </p>
    </form>
  );
}
