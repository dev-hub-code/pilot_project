"use client";

import { useActionState, useState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import type { PrivacyRequestType } from "@/types/privacy";
import type { FormState } from "@/validators/form-state";
import { answerPrivacyRequestAction } from "./privacy-request-actions";

type How = "complete" | "decline";

/** The answers each kind of request can be given; the backend refuses the others. */
interface Choice { how: How; label: string }
const CHOICES: Record<PrivacyRequestType, readonly [Choice, ...Choice[]]> = {
  CORRECTION: [{ how: "complete", label: "Correct the account" }, { how: "decline", label: "Decline" }],
  DELETION: [{ how: "complete", label: "Approve deletion" }, { how: "decline", label: "Decline" }],
  CONSENT_WITHDRAWAL: [{ how: "complete", label: "Done" }],
  COMPLAINT: [{ how: "complete", label: "Resolved" }, { how: "decline", label: "Decline" }],
};

const CLOSE = "Send this answer and close the request? This cannot be undone.";
const CONFIRM: Partial<Record<PrivacyRequestType, string>> = {
  CORRECTION: "Put the corrected details on the account? Check them against the person's documents first.",
  DELETION: "Approve this deletion? The account is closed and the person emailed now. Their data is deleted later, when its retention periods end.",
};

export function PrivacyAnswerForm({ requestId, type }: { requestId: string; type: PrivacyRequestType }) {
  const [state, action] = useActionState<FormState, FormData>(answerPrivacyRequestAction.bind(null, requestId), {});
  const choices = CHOICES[type];
  const [how, setHow] = useState<How>(choices[0].how);
  const chosen = choices.find((c) => c.how === how) ?? choices[0];
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <input type="hidden" name="how" value={how} />
      {choices.length > 1 && (
        <fieldset className="flex flex-wrap gap-4 text-sm">
          <legend className="sr-only">Answer</legend>
          {choices.map((c) => (
            <label key={c.how} className="flex items-center gap-2">
              <input type="radio" name={`choice-${requestId}`} checked={how === c.how} onChange={() => setHow(c.how)} className="size-4" />
              {c.label}
            </label>
          ))}
        </fieldset>
      )}
      <TextArea id={`response-${requestId}`} label="Answer (the person sees this)" name="response" rows={3} maxLength={2000} required
        defaultValue={state.values?.response} error={state.fieldErrors?.response} />
      <SubmitButton variant={how === "decline" ? "danger" : "primary"} confirm={how === "complete" ? CONFIRM[type] ?? CLOSE : CLOSE}>
        {chosen.label}
      </SubmitButton>
    </form>
  );
}
