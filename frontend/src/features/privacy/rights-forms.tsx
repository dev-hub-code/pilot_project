"use client";

import { useActionState } from "react";
import { DateField } from "@/components/ui/date-field";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SelectField } from "@/components/ui/select-field";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import { TextField } from "@/components/ui/text-field";
import { COUNTRY_OPTIONS } from "@/lib/countries";
import type { Nominee } from "@/types/privacy";
import { latestBirthDate } from "@/utils/format";
import type { FormState } from "@/validators/form-state";
import {
  agreePrivacyAction, cancelRequestAction, complainAction, removeNomineeAction, requestCorrectionAction, requestDeletionAction,
  saveNomineeAction, withdrawConsentAction,
} from "./actions";

export function CorrectionForm() {
  const [state, action] = useActionState<FormState, FormData>(requestCorrectionAction, {});
  const v = state.values ?? {};
  const e = state.fieldErrors ?? {};
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <div className="grid gap-4 sm:grid-cols-2">
        <TextField label="First name" name="firstName" maxLength={100} defaultValue={v.firstName} error={e.firstName} />
        <TextField label="Last name" name="lastName" maxLength={100} defaultValue={v.lastName} error={e.lastName} />
        <DateField label="Date of birth" name="dateOfBirth" max={latestBirthDate()} defaultValue={v.dateOfBirth} error={e.dateOfBirth} />
        <SelectField label="Nationality" name="nationality" options={COUNTRY_OPTIONS} placeholder="No change"
          defaultValue={v.nationality ?? ""} error={e.nationality} />
      </div>
      <TextArea id="correction-details" label="Anything we should know (optional)" name="details" rows={2} maxLength={2000}
        defaultValue={v.details} error={e.details} />
      <SubmitButton pendingLabel="Sending…">Ask for correction</SubmitButton>
    </form>
  );
}

export function DeletionForm() {
  const [state, action] = useActionState<FormState, FormData>(requestDeletionAction, {});
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <TextArea id="deletion-details" label="What should we delete? (optional)" name="details" rows={2} maxLength={2000}
        placeholder="Leave empty for everything" defaultValue={state.values?.details} error={state.fieldErrors?.details} />
      <SubmitButton variant="danger" pendingLabel="Sending…" confirm="Ask us to delete your personal data? You can take the request back while it is open.">
        Request deletion
      </SubmitButton>
    </form>
  );
}

export function ComplaintForm() {
  const [state, action] = useActionState<FormState, FormData>(complainAction, {});
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <TextArea id="complaint-details" label="What went wrong with your personal data?" name="details" rows={3} maxLength={2000} required
        defaultValue={state.values?.details} error={state.fieldErrors?.details} />
      <SubmitButton pendingLabel="Sending…">Send complaint</SubmitButton>
    </form>
  );
}

export function CancelRequestForm({ requestId }: { requestId: string }) {
  const [state, action] = useActionState<FormState, FormData>(cancelRequestAction.bind(null, requestId), {});
  return (
    <form action={action} className="space-y-2">
      <FormFeedback state={state} />
      <SubmitButton variant="quiet" confirm="Take back this request?">Take back</SubmitButton>
    </form>
  );
}

export function ConsentForm({ version, agreed }: { version: number; agreed: boolean }) {
  const [state, action] = useActionState<FormState, FormData>(agreed ? withdrawConsentAction : agreePrivacyAction.bind(null, version), {});
  return (
    <form action={action} className="space-y-3">
      <FormFeedback state={state} />
      {agreed ? (
        <SubmitButton variant="danger" confirm="Withdraw your consent? You will not be able to make new investments until you agree again.">
          Withdraw my consent
        </SubmitButton>
      ) : (
        <SubmitButton>I have read it and agree</SubmitButton>
      )}
    </form>
  );
}

export function NomineeForm({ nominee }: { nominee: Nominee | null }) {
  const [state, action] = useActionState<FormState, FormData>(saveNomineeAction, {});
  const [removed, remove] = useActionState<FormState, FormData>(removeNomineeAction, {});
  const v = (name: keyof Nominee) => state.values?.[name] ?? nominee?.[name] ?? "";
  const e = state.fieldErrors ?? {};
  return (
    <div className="space-y-3">
      <form action={action} className="space-y-4" noValidate>
        <FormFeedback state={state} />
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField label="Full name" name="name" maxLength={200} autoComplete="off" defaultValue={v("name")} error={e.name} />
          <TextField label="Relationship to you" name="relationship" maxLength={100} autoComplete="off" placeholder="e.g. Spouse"
            defaultValue={v("relationship")} error={e.relationship} />
          <TextField label="Phone" name="phone" type="tel" maxLength={30} autoComplete="off" defaultValue={v("phone")} error={e.phone} />
          <TextField label="Email" name="email" type="email" maxLength={254} autoComplete="off" defaultValue={v("email")} error={e.email} />
        </div>
        <p className="text-xs text-muted">Let them know you are giving us their details.</p>
        <SubmitButton>Save nominee</SubmitButton>
      </form>
      {nominee && (
        <form action={remove}>
          <FormFeedback state={removed} />
          <SubmitButton variant="quiet" confirm={`Remove ${nominee.name} as your nominee?`}>Remove nominee</SubmitButton>
        </form>
      )}
    </div>
  );
}
