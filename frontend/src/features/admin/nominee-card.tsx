"use client";

import { useActionState } from "react";
import { Alert } from "@/components/ui/alert";
import { Card } from "@/components/ui/card";
import { SubmitButton } from "@/components/ui/submit-button";
import { type NomineeState, viewNomineeAction } from "./privacy-request-actions";

/** The person's nominee, shown once staff ask for it. */
export function NomineeCard({ userId }: { userId: string }) {
  const [state, action] = useActionState<NomineeState, FormData>(viewNomineeAction.bind(null, userId), {});
  return (
    <Card title="Nominee" description="Who may use this person's privacy rights if they die or cannot.">
      {state.error && <Alert>{state.error}</Alert>}
      {state.nominee === undefined ? (
        <form action={action} className="flex flex-wrap items-center gap-3">
          <SubmitButton variant="secondary" pendingLabel="Looking…">Show nominee</SubmitButton>
          <span className="text-xs text-muted">Recorded in the audit log.</span>
        </form>
      ) : state.nominee === null ? (
        <p className="text-sm text-muted">No one named.</p>
      ) : (
        <p className="text-sm wrap-anywhere">
          <span className="font-medium">{state.nominee.name}</span> ({state.nominee.relationship})
          <span className="block text-muted">{[state.nominee.phone, state.nominee.email].filter(Boolean).join(" · ")}</span>
        </p>
      )}
    </Card>
  );
}
