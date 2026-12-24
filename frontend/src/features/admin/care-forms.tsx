"use client";

import { useActionState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import { TextField } from "@/components/ui/text-field";
import type { FormState } from "@/validators/form-state";
import { addFollowUpAction, addNoteAction, completeFollowUpAction } from "./care-actions";

export function NoteForm({ investorId }: { investorId: string }) {
  const [state, action] = useActionState<FormState, FormData>(addNoteAction.bind(null, investorId), {});
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <TextArea label="New note" name="body" rows={3} maxLength={2000} defaultValue={state.values?.body} error={state.fieldErrors?.body} />
      <SubmitButton variant="secondary">Add note</SubmitButton>
    </form>
  );
}

/** @param today the earliest day, YYYY-MM-DD */
export function FollowUpForm({ investorId, today }: { investorId: string; today: string }) {
  const [state, action] = useActionState<FormState, FormData>(addFollowUpAction.bind(null, investorId), {});
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <TextField label="What to do" name="subject" placeholder="Call about renewing" maxLength={200} defaultValue={state.values?.subject}
        error={state.fieldErrors?.subject} />
      <TextField label="By" name="dueOn" type="date" min={today} defaultValue={state.values?.dueOn} error={state.fieldErrors?.dueOn} />
      <SubmitButton variant="secondary">Add follow-up</SubmitButton>
    </form>
  );
}

export function CompleteFollowUpForm({ investorId, followUpId }: { investorId: string; followUpId: string }) {
  const [state, action] = useActionState<FormState, FormData>(completeFollowUpAction.bind(null, investorId, followUpId), {});
  return (
    <details open={Boolean(state.error || state.fieldErrors) || undefined}>
      <summary className="inline-flex min-h-8 cursor-pointer items-center text-sm font-medium text-gold-text">Mark done…</summary>
      <form action={action} className="mt-2 space-y-3" noValidate>
        <FormFeedback state={state} />
        <TextField id={`outcome-${followUpId}`} label="How did it go?" name="outcome" maxLength={500} defaultValue={state.values?.outcome}
          error={state.fieldErrors?.outcome} />
        <SubmitButton variant="secondary">Mark done</SubmitButton>
      </form>
    </details>
  );
}
