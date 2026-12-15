"use client";

import { useActionState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SelectField } from "@/components/ui/select-field";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import { TextField } from "@/components/ui/text-field";
import type { FormState } from "@/validators/form-state";
import { recordDeletionAction } from "./privacy-request-actions";

const CHANNELS = [
  { value: "EMAIL", label: "By email" }, { value: "PHONE", label: "By phone" },
  { value: "LETTER", label: "By letter" }, { value: "IN_PERSON", label: "In person" },
];

/** For someone who asked for deletion outside the app, for instance because they are suspended. */
export function RecordDeletionForm({ userId, email }: { userId: string; email: string }) {
  const [state, action] = useActionState<FormState, FormData>(recordDeletionAction.bind(null, userId), {});
  const e = state.fieldErrors ?? {};
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <SelectField label="How they asked" name="channel" options={CHANNELS} placeholder="Choose" defaultValue={state.values?.channel ?? ""} error={e.channel} />
      <TextField label="Day they asked" name="receivedOn" type="date" defaultValue={state.values?.receivedOn} error={e.receivedOn}
        hint="We must answer within 90 days of this." />
      <TextArea label="How you checked it was them" name="identityCheck" rows={3} maxLength={1000} defaultValue={state.values?.identityCheck}
        error={e.identityCheck} placeholder="Called back on the registered number" />
      <p className="text-xs text-muted">Only staff see this. They are emailed that the request was recorded, in case it was not them.</p>
      <SubmitButton variant="secondary" confirm={`Record a deletion request for ${email}? They are emailed now. Nothing is closed or deleted until the request is approved.`}>
        Record request
      </SubmitButton>
    </form>
  );
}
