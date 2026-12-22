"use client";

import Link from "next/link";
import { useActionState, useEffect, useRef } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { PhoneField } from "@/components/ui/phone-field";
import { SelectField } from "@/components/ui/select-field";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextField } from "@/components/ui/text-field";
import { COUNTRY_OPTIONS } from "@/lib/countries";
import { splitPhone } from "@/lib/phone";
import type { Country } from "@/types/location";
import type { Profile } from "@/types/user";
import type { FormState } from "@/validators/form-state";
import { DEFAULT_COUNTRY } from "@/validators/profile";
import { AddressLocationFields } from "./address-location-fields";
import { updateProfileAction } from "./actions";
import { DateField } from "@/components/ui/date-field";
import { formatDayMonthYear, latestBirthDate } from "@/utils/format";
import { ArrowRight, MapPin, UserRound } from "lucide-react";

/**
 * @param countries for the mobile number's country code, and the address: picking one loads its states, then its cities
 * @param inSetup account setup is not finished: saving leads on to its next step, so the button says so
 */
export function ProfileForm({ profile, countries, inSetup = false }: {
  profile: Profile;
  countries: Country[];
  inSetup?: boolean;
}) {
  const [state, action] = useActionState<FormState, FormData>(updateProfileAction, {});
  const form = useRef<HTMLFormElement>(null);
  const e = state.fieldErrors ?? {};

  // The form is long on a phone and the Save button far below its first fields: after a save, bring the first field
  // to fix (or else the message) into view, so a problem is never off-screen.
  useEffect(() => {
    const element = form.current;
    if (!element || (!state.error && !state.fieldErrors && !state.success)) return;
    const invalid = element.querySelector<HTMLElement>("[aria-invalid=true]");
    if (invalid) {
      invalid.scrollIntoView({ block: "center" });
      invalid.focus({ preventScroll: true });
    } else {
      element.scrollIntoView({ block: "start" });
    }
  }, [state]);
  const v = (name: string, fallback: string | null) => state.values?.[name] ?? fallback ?? "";
  const phone = splitPhone(profile.phone, profile.phoneCountry);

  return (
    <form ref={form} action={action} className="scroll-mt-24 space-y-6" noValidate>
      <FormFeedback state={state} />
      <fieldset className="grid gap-4 rounded-2xl border border-border/70 bg-background/40 p-4 sm:grid-cols-2 sm:p-5">
        <legend className="float-left mb-1 flex w-full items-center gap-2.5 text-sm font-semibold sm:col-span-2">
          <span aria-hidden="true" className="flex size-8 items-center justify-center rounded-lg bg-gold/10 text-gold-text"><UserRound className="size-4" /></span> Personal
        </legend>
        <TextField label="First name" name="firstName" defaultValue={v("firstName", profile.firstName)}
          readOnly error={e.firstName} autoComplete="given-name" />
        <TextField label="Last name" name="lastName" defaultValue={v("lastName", profile.lastName)}
          readOnly error={e.lastName} autoComplete="family-name" />
        {/* Given once, then fixed: disabled fields are not submitted, so the saved value stands. */}
        {profile.dateOfBirth
          ? <TextField label="Date of birth" name="dateOfBirth" value={formatDayMonthYear(profile.dateOfBirth)} readOnly disabled />
          : <DateField label="Date of birth" name="dateOfBirth" autoComplete="bday" max={latestBirthDate()}
            defaultValue={v("dateOfBirth", null)} error={e.dateOfBirth} />}
        {profile.nationality
          ? <TextField label="Nationality" name="nationality" value={COUNTRY_OPTIONS.find((c) => c.value === profile.nationality)?.label ?? profile.nationality}
            readOnly disabled />
          : <SelectField label="Nationality" name="nationality" options={COUNTRY_OPTIONS} placeholder="Select…"
            defaultValue={v("nationality", DEFAULT_COUNTRY)} error={e.nationality} />}
        <PhoneField label="Mobile phone" countries={countries} placeholder="98765 43210"
          defaultNumber={state.values?.phone ?? phone.national} defaultCountry={state.values?.phoneCountry || phone.country}
          error={e.phone ?? e.phoneCountry} />
        <TextField label="Email" name="email" value={profile.email} readOnly disabled />
        <p className="text-xs leading-relaxed text-muted sm:col-span-2">
          Your name is as given at registration, and your date of birth and nationality cannot be changed once saved.
          If one is wrong, <Link href="/settings/privacy" className="underline underline-offset-2">ask us to correct it</Link>.
        </p>
      </fieldset>

      <fieldset className="grid gap-4 rounded-2xl border border-border/70 bg-background/40 p-4 sm:grid-cols-2 sm:p-5">
        <legend className="float-left mb-1 flex w-full items-center gap-2.5 text-sm font-semibold sm:col-span-2">
          <span aria-hidden="true" className="flex size-8 items-center justify-center rounded-lg bg-gold/10 text-gold-text"><MapPin className="size-4" /></span> Address
        </legend>
        <TextField label="Address line 1" name="line1" defaultValue={v("line1", profile.address.line1)}
          error={e.line1} autoComplete="address-line1" />
        <TextField label="Address line 2 (optional)" name="line2" defaultValue={v("line2", profile.address.line2)}
          error={e.line2} autoComplete="address-line2" />
        <AddressLocationFields
          countries={countries}
          defaults={{
            country: v("country", profile.address.country ?? DEFAULT_COUNTRY),
            stateRegion: v("stateRegion", profile.address.stateRegion),
            city: v("city", profile.address.city),
          }}
          errors={{ country: e.country, stateRegion: e.stateRegion, city: e.city }} />
        <TextField label="Postal code" name="postalCode" defaultValue={v("postalCode", profile.address.postalCode)}
          error={e.postalCode} autoComplete="postal-code" inputMode="numeric" maxLength={6} placeholder="400001"
          onInput={(event) => {
            // Digits only: drop anything else as it is typed or pasted.
            const input = event.currentTarget;
            input.value = input.value.replace(/\D/g, "").slice(0, 6);
          }} />
      </fieldset>

      {/* In account setup the button leads on, at the bottom right as in a wizard. */}
      {inSetup ? (
        <div className="flex justify-end border-t border-border pt-5">
          <SubmitButton pendingLabel="Saving…">Next step <ArrowRight aria-hidden="true" className="size-4" /></SubmitButton>
        </div>
      ) : <SubmitButton>Save profile</SubmitButton>}
    </form>
  );
}
