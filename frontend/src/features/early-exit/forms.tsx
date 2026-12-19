"use client";

import { useActionState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import { TextField } from "@/components/ui/text-field";
import type { FormState } from "@/validators/form-state";
import {
  acceptSettlementAction, declineEarlyExitAction, offerSettlementAction, rejectEarlyExitAction, requestEarlyExitAction,
} from "./actions";

// ------------------------------------------------------------------------------------------------ investor

/** Asks to exit an investment early, saying why. */
export function RequestExitForm({ holdingId, title }: { holdingId: string; title: string }) {
  const [state, action] = useActionState<FormState, FormData>(requestEarlyExitAction.bind(null, holdingId), {});
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <TextArea label="Why do you want to exit early?" name="reason" rows={3} defaultValue={state.values?.reason}
        error={state.fieldErrors?.reason} />
      <SubmitButton variant="danger"
        confirm={`Ask to exit ${title} early? Its returns are put on hold until the request is decided.`}>
        Request early exit
      </SubmitButton>
    </form>
  );
}

/** Accepts the settlement offered, with the password. */
export function AcceptSettlementForm({ exitId, holdingId, amount }: { exitId: string; holdingId: string; amount: string }) {
  const [state, action] = useActionState<FormState, FormData>(acceptSettlementAction.bind(null, exitId, holdingId), {});
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <TextField label="Confirm with your password" name="password" type="password" autoComplete="current-password"
        required error={state.fieldErrors?.password} />
      <SubmitButton confirm={`Accept ${amount} and end this investment? Returns on hold are not paid. This cannot be undone.`}>
        Accept {amount}
      </SubmitButton>
    </form>
  );
}

/** Declines the offer, or withdraws the request before one is made. */
export function DeclineExitForm({ exitId, holdingId, offered }: { exitId: string; holdingId: string; offered: boolean }) {
  const [state, action] = useActionState<FormState, FormData>(declineEarlyExitAction.bind(null, exitId, holdingId), {});
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <TextArea label="Note (optional)" name="note" rows={2} defaultValue={state.values?.note} error={state.fieldErrors?.note} />
      <SubmitButton variant="secondary"
        confirm={offered ? "Decline the offer and keep this investment?" : "Withdraw your early exit request and keep this investment?"}>
        {offered ? "Decline and keep the investment" : "Withdraw my request"}
      </SubmitButton>
    </form>
  );
}

// ------------------------------------------------------------------------------------------------ staff

/** Finance sets or revises the settlement amount. */
export function OfferSettlementForm({ exitId, ticketId, revising }: { exitId: string; ticketId: string; revising: boolean }) {
  const [state, action] = useActionState<FormState, FormData>(offerSettlementAction.bind(null, exitId, ticketId), {});
  const e = state.fieldErrors ?? {};
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <TextField label="Settlement amount (₹)" name="amount" inputMode="decimal" autoComplete="off"
        defaultValue={state.values?.amount} error={e.amount} />
      <TextArea label="Note to the investor (optional)" name="note" rows={2} defaultValue={state.values?.note} error={e.note} />
      <p className="text-xs text-muted">Paid as is: no withdrawal fee or tax is taken from it. The investor accepts or declines it.</p>
      <SubmitButton confirm={(form) => `${revising ? "Revise the offer to" : "Offer"} ₹${new FormData(form).get("amount")} to the investor?`}>
        {revising ? "Revise offer" : "Send offer"}
      </SubmitButton>
    </form>
  );
}

/** Turns the request down, with the reason the investor is given. */
export function RejectExitForm({ exitId, ticketId }: { exitId: string; ticketId: string }) {
  const [state, action] = useActionState<FormState, FormData>(rejectEarlyExitAction.bind(null, exitId, ticketId), {});
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <TextArea label="Reason (shown to the investor)" name="reason" rows={2} defaultValue={state.values?.reason}
        error={state.fieldErrors?.reason} />
      <SubmitButton variant="danger" confirm="Turn this early exit request down? The investment carries on.">Turn down</SubmitButton>
    </form>
  );
}
