"use client";

import { useActionState, useState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import { TextField } from "@/components/ui/text-field";
import type { BreachAudience, BreachNotice } from "@/types/privacy";
import type { FormState } from "@/validators/form-state";
import { deleteBreachAction, retryBreachAction, saveBreachAction, sendBreachAction, testBreachAction } from "./breach-actions";

const AUDIENCES: readonly { value: BreachAudience; label: string; note: string }[] = [
  { value: "EVERYONE", label: "Everyone we hold data about", note: "All accounts, open or closed, plus enquiries and invitations." },
  { value: "ACCOUNTS", label: "Everyone with an account", note: "Investors and employees, open or closed." },
  { value: "CHOSEN", label: "Only these people", note: "When you know exactly whose data was affected." },
];

/** "2026-03-01T10:00:00Z" as a datetime-local value in Indian time. */
function indianLocal(iso: string | undefined): string {
  return iso ? new Date(Date.parse(iso) + 5.5 * 3_600_000).toISOString().slice(0, 16) : "";
}

export function BreachForm({ id, notice }: { id: string | null; notice?: BreachNotice }) {
  const [state, action] = useActionState<FormState, FormData>(saveBreachAction.bind(null, id), {});
  const [audience, setAudience] = useState<string>(state.values?.audience || notice?.audience || "");
  const v = (name: keyof BreachNotice) => state.values?.[name] ?? notice?.[name] ?? "";
  const e = state.fieldErrors ?? {};
  return (
    <form action={action} className="space-y-5" noValidate>
      <FormFeedback state={state} />
      <div className="grid gap-4 sm:grid-cols-2">
        <TextField label="Email subject" name="title" maxLength={150} placeholder="Important: your personal data" defaultValue={v("title")} error={e.title} />
        <TextField label="When we found out (IST)" name="discoveredAt" type="datetime-local"
          defaultValue={state.values?.discoveredAt ?? indianLocal(notice?.discoveredAt)} error={e.discoveredAt}
          hint="The Board's 72 hours run from here." />
      </div>
      <TextArea label="What happened" name="whatHappened" rows={4} maxLength={4000} placeholder="What data, how many people, and when"
        defaultValue={v("whatHappened")} error={e.whatHappened} />
      <TextArea label="What it may mean for them" name="consequences" rows={3} maxLength={4000} defaultValue={v("consequences")} error={e.consequences} />
      <TextArea label="What we are doing about it" name="ourMeasures" rows={3} maxLength={4000} defaultValue={v("ourMeasures")} error={e.ourMeasures} />
      <TextArea label="What they can do to protect themselves" name="yourSteps" rows={3} maxLength={4000} defaultValue={v("yourSteps")} error={e.yourSteps} />
      <TextArea label="Who answers questions, and how to reach them" name="contact" rows={2} maxLength={500} defaultValue={v("contact")} error={e.contact} />
      <fieldset className="space-y-3">
        <legend className="mb-1 text-sm font-medium">Who is affected</legend>
        {AUDIENCES.map((a) => (
          <label key={a.value} className="flex items-start gap-3 text-sm">
            <input type="radio" name="audience" value={a.value} checked={audience === a.value} onChange={() => setAudience(a.value)} className="mt-0.5 size-4 shrink-0" />
            <span>{a.label}<span className="block text-xs text-muted">{a.note}</span></span>
          </label>
        ))}
        {e.audience && <p className="text-xs text-rose-600 dark:text-rose-400">{e.audience}</p>}
      </fieldset>
      {audience === "CHOSEN" && (
        <TextArea label="Their email addresses, one a line" name="chosenEmails" rows={5} defaultValue={v("chosenEmails")} error={e.chosenEmails} />
      )}
      <SubmitButton>Save draft</SubmitButton>
    </form>
  );
}

export function BreachSendPanel({ id, recipients }: { id: string; recipients: number }) {
  const [test, sendTest] = useActionState<FormState, FormData>(testBreachAction.bind(null, id), {});
  const [state, send] = useActionState<FormState, FormData>(sendBreachAction.bind(null, id, recipients), {});
  const [removed, remove] = useActionState<FormState, FormData>(deleteBreachAction.bind(null, id), {});
  return (
    <div className="space-y-6">
      <form action={sendTest} className="space-y-3">
        <FormFeedback state={test} />
        <p className="text-sm text-muted">First, send it to yourself. This uses the saved draft.</p>
        <SubmitButton variant="secondary" pendingLabel="Sending…">Email me a test</SubmitButton>
      </form>
      <form action={send} className="space-y-3 border-t border-border pt-5" noValidate>
        <FormFeedback state={state} />
        <p className="text-sm">This goes to <strong>{recipients} {recipients === 1 ? "person" : "people"}</strong>. It cannot be stopped or changed once sent.</p>
        <TextField label={`Type ${recipients} to confirm`} name="count" inputMode="numeric" autoComplete="off" defaultValue={state.values?.count} error={state.fieldErrors?.count} />
        <SubmitButton variant="danger" pendingLabel="Sending…" disabled={recipients === 0}>Send to everyone affected</SubmitButton>
      </form>
      <form action={remove} className="space-y-3 border-t border-border pt-5">
        <FormFeedback state={removed} />
        <SubmitButton variant="quiet" confirm="Delete this draft?">Delete draft</SubmitButton>
      </form>
    </div>
  );
}

export function BreachRetryForm({ id, failed }: { id: string; failed: number }) {
  const [state, action] = useActionState<FormState, FormData>(retryBreachAction.bind(null, id), {});
  return (
    <form action={action} className="space-y-3">
      <FormFeedback state={state} />
      <SubmitButton variant="secondary">{`Try the ${failed} failed again`}</SubmitButton>
    </form>
  );
}
