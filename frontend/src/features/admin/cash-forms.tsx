"use client";

import { useActionState, useState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SelectField } from "@/components/ui/select-field";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextField } from "@/components/ui/text-field";
import type { CashAction, CashBankAccount, CashKind, CashMovement, CashPosition, DeskItem, DeskKind } from "@/types/branch-cash";
import { humanize } from "@/utils/format";
import { currencyLabel, formatMoney } from "@/utils/money";
import type { FormState } from "@/validators/form-state";
import { cashDeskAction, cashMovementAction, moveCashAction, requestCashAction, saveCashSettingsAction } from "./cash-actions";
import { EXPENSE_CATEGORIES, IDENTITY_LABEL } from "./cash-labels";

interface RequestFormProps {
  branchId: string;
  headOffice: boolean;
  idempotencyKey: string;
  otherBranches: { id: string; name: string }[];
  bankAccounts: CashBankAccount[];
}

type RequestKind = Exclude<CashKind, DeskKind>;

const HINT: Record<RequestKind, string> = {
  FUNDING: "Head Office approves it and sends the cash. You count it when it arrives.",
  TRANSFER: "Head Office approves it, then you send the cash and the other branch counts it.",
  BANK_DEPOSIT: "Record it after paying the cash in. It leaves your book now; accounts confirm it reached the bank.",
  EXPENSE: "Head Office approves it, then you pay and enter the bill number.",
  ADJUSTMENT: "For cash already here when the book started, or a mistake in the book. Head Office approves it.",
};

/** Asks for a movement of the branch's own cash, or records a deposit. */
export function CashRequestForm({ branchId, headOffice, idempotencyKey, otherBranches, bankAccounts }: RequestFormProps) {
  const [state, action] = useActionState<FormState, FormData>(requestCashAction.bind(null, branchId, idempotencyKey), {});
  const [kind, setKind] = useState<RequestKind>("FUNDING");
  const v = state.values ?? {};
  const e = state.fieldErrors ?? {};
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <div className="space-y-1.5">
        <SelectField label="What" name="kind" value={kind} onChange={(event) => setKind(event.target.value as RequestKind)} options={[
          { value: "FUNDING", label: headOffice ? "Take cash from the bank" : "Ask for cash" },
          { value: "TRANSFER", label: headOffice ? "Send cash to a branch" : "Send cash to another branch or Head Office" },
          { value: "BANK_DEPOSIT", label: "Record a bank deposit" },
          { value: "EXPENSE", label: "Ask to pay an expense" },
          { value: "ADJUSTMENT", label: "Correct the book" },
        ]} />
        <p className="text-xs text-muted">{HINT[kind]}</p>
      </div>
      <TextField label={currencyLabel("Amount")} name="amount" inputMode="decimal" autoComplete="off" defaultValue={v.amount} error={e.amount} />
      {kind === "TRANSFER" && <SelectField label="To" name="otherBranchId" placeholder="Choose a branch" defaultValue={v.otherBranchId ?? ""}
        error={e.otherBranchId} options={otherBranches.map((b) => ({ value: b.id, label: b.name }))} />}
      {kind === "BANK_DEPOSIT" && <>
        <SelectField label="Into" name="bankAccountId" placeholder="Choose an account" defaultValue={v.bankAccountId ?? ""} error={e.bankAccountId}
          options={bankAccounts.map((b) => ({ value: b.id, label: b.label }))} />
        <TextField label="Deposit slip number" name="reference" maxLength={100} autoComplete="off" defaultValue={v.reference} error={e.reference} />
      </>}
      {kind === "EXPENSE" && <SelectField label="Category" name="category" placeholder="Choose a category" defaultValue={v.category ?? ""}
        error={e.category} options={EXPENSE_CATEGORIES.map((c) => ({ value: c, label: humanize(c) }))} />}
      {kind === "ADJUSTMENT" && <SelectField label="Change" name="cashIn" placeholder="Choose one" defaultValue={v.cashIn ?? ""} error={e.cashIn}
        options={[{ value: "true", label: "Add cash to the book" }, { value: "false", label: "Remove cash from the book" }]} />}
      <TextField label={kind === "BANK_DEPOSIT" ? "Note" : "Reason"} name="reason" maxLength={500} defaultValue={v.reason} error={e.reason} />
      <SubmitButton confirm={kind === "BANK_DEPOSIT" ? "Record this deposit? The cash leaves the book now." : undefined}>
        {kind === "BANK_DEPOSIT" ? "Record deposit" : "Send for approval"}
      </SubmitButton>
    </form>
  );
}

export function CashSettingsForm({ position: p }: { position: CashPosition }) {
  const [state, action] = useActionState<FormState, FormData>(saveCashSettingsAction.bind(null, p.branchId), {});
  const v = state.values;
  const e = state.fieldErrors ?? {};
  const checked = (name: "collections" | "payouts") => (v ? v[name] === "on" : p[name]);
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <TextField label={currencyLabel("Most cash it may hold")} name="limit" inputMode="decimal" autoComplete="off"
        defaultValue={v?.limit ?? p.limit?.amount} error={e.limit} hint="While this is empty, no cash can be sent here." />
      <TextField label={currencyLabel("Most cash per investor in a day")} name="investorDailyLimit" inputMode="decimal" autoComplete="off"
        defaultValue={v?.investorDailyLimit ?? p.investorDailyLimit?.amount} error={e.investorDailyLimit}
        hint="Counted separately for cash taken and cash paid." />
      <fieldset className="space-y-2">
        <legend className="text-sm font-medium">This branch</legend>
        {([["collections", "Takes its investors' cash"], ["payouts", "Pays its investors in cash"]] as const).map(([name, label]) => (
          <label key={name} className="flex min-h-9 items-center gap-3 text-sm">
            <input key={String(checked(name))} type="checkbox" name={name} defaultChecked={checked(name)} className="size-4 accent-gold" /> {label}
          </label>
        ))}
        <p className="text-xs text-muted">Switching one off stops it at once. Cash already waiting here stays here until you move it on the cash desk.</p>
      </fieldset>
      <SubmitButton variant="secondary">Save settings</SubmitButton>
    </form>
  );
}

const DESK_LABEL: Record<DeskKind, string> = { INVESTOR_IN: "Receive cash", INVESTOR_OUT: "Pay cash", INVESTOR_REFUND: "Hand back cash" };

/** Receives, pays or hands back one investor's cash, closed until chosen. */
export function CashDeskForm({ branchId, item }: { branchId: string; item: DeskItem }) {
  const [state, action] = useActionState<FormState, FormData>(cashDeskAction.bind(null, branchId, item.kind, item.id), {});
  const v = state.values ?? {};
  const e = state.fieldErrors ?? {};
  const id = (name: string) => `${item.id}-${name}`;
  const amount = formatMoney(item.amount);
  const receiving = item.kind === "INVESTOR_IN";
  return (
    <details open={Boolean(state.error || state.fieldErrors) || undefined} className="w-full">
      <summary className="inline-flex min-h-9 cursor-pointer items-center text-sm font-medium text-gold-text">{DESK_LABEL[item.kind]}…</summary>
      <form action={action} className="mt-2 max-w-md space-y-3" noValidate>
        <FormFeedback state={state} />
        {receiving
          ? <TextField id={id("amount")} label={currencyLabel("Cash counted")} name="amount" inputMode="decimal" autoComplete="off"
              defaultValue={v.amount} error={e.amount} hint={`Take exactly ${amount}.`} />
          : <SelectField id={id("identity")} label="Identity checked" name="identity" placeholder="Choose what they showed"
              defaultValue={v.identity ?? ""} error={e.identity}
              options={Object.entries(IDENTITY_LABEL).map(([value, label]) => ({ value, label }))} />}
        <TextField id={id("note")} label="Note (optional)" name="note" maxLength={500} defaultValue={v.note} />
        <SubmitButton confirm={receiving
          ? `Have you received ${amount} from ${item.investor}? It goes into the cash book now and cannot be changed.`
          : `Have you handed ${amount} to ${item.investor}? It leaves the cash book now and cannot be changed.`}>
          {DESK_LABEL[item.kind]}
        </SubmitButton>
      </form>
    </details>
  );
}

/** Head Office sends one investor's waiting cash to another branch, closed until chosen. */
export function MoveCashForm({ branchId, item, targets }: { branchId: string; item: DeskItem; targets: { value: string; label: string }[] }) {
  const [state, action] = useActionState<FormState, FormData>(moveCashAction.bind(null, branchId, item.kind, item.id), {});
  const v = state.values ?? {};
  const e = state.fieldErrors ?? {};
  return (
    <details open={Boolean(state.error || state.fieldErrors) || undefined} className="w-full">
      <summary className="inline-flex min-h-9 cursor-pointer items-center text-sm font-medium text-gold-text">Move to another branch…</summary>
      <form action={action} className="mt-2 max-w-md space-y-3" noValidate>
        <FormFeedback state={state} />
        <SelectField id={`${item.id}-branch`} label="Branch" name="branchId" placeholder="Choose where the investor goes"
          defaultValue={v.branchId ?? ""} error={e.branchId} options={targets} />
        <TextField id={`${item.id}-reason`} label="Reason" name="reason" maxLength={500} defaultValue={v.reason} error={e.reason} />
        <SubmitButton variant="secondary" confirm={`Move ${formatMoney(item.amount)} for ${item.investor}? Tell the investor where to go now.`}>Move</SubmitButton>
      </form>
    </details>
  );
}

const LABEL: Record<CashAction, string> = {
  APPROVE: "Approve", REJECT: "Reject", CANCEL: "Cancel request", SEND: "Mark as sent", PAY: "Mark as paid", COUNT: "Record count",
  CONFIRM: "Confirm deposit", RESOLVE: "Settle difference",
};

/** One of the steps the viewer may take now, closed until chosen. */
export function CashStepForm({ movement, step, bankAccounts, forHeadOffice }: {
  movement: CashMovement; step: CashAction; bankAccounts: CashBankAccount[];
  /** The cash is for Head Office's own office, so it can only come from the bank. */
  forHeadOffice: boolean;
}) {
  const [state, action] = useActionState<FormState, FormData>(cashMovementAction.bind(null, movement.id, step), {});
  const [returned, setReturned] = useState(false);
  const v = state.values ?? {};
  const e = state.fieldErrors ?? {};
  const id = (name: string) => `${movement.id}-${step}-${name}`;
  const amount = formatMoney(movement.amount);
  const confirm: Record<CashAction, string> = {
    APPROVE: `Approve ${amount} for ${movement.reference}?`,
    REJECT: `Reject ${movement.reference}?`,
    CANCEL: `Cancel ${movement.reference}?`,
    SEND: `Has ${amount} left? It is taken out of the book now.`,
    PAY: `Was ${amount} paid? It is taken out of the book now.`,
    COUNT: "Record this count? It cannot be changed.",
    CONFIRM: "Record this amount as received in the bank? It cannot be changed.",
    RESOLVE: "Settle this difference? It cannot be changed.",
  };
  return (
    <details open={Boolean(state.error || state.fieldErrors) || undefined} className="w-full">
      <summary className="inline-flex min-h-9 cursor-pointer items-center text-sm font-medium text-gold-text">{LABEL[step]}…</summary>
      <form action={action} className="mt-2 max-w-md space-y-3" noValidate>
        <FormFeedback state={state} />
        {step === "SEND" && movement.kind === "FUNDING" && (
          <SelectField id={id("source")} label="Cash comes from" name="source" placeholder="Choose" defaultValue={v.source ?? ""} error={e.source}
            options={[...(forHeadOffice ? [] : [{ value: "OFFICE", label: "Head Office cash" }]), ...bankAccounts.map((b) => ({ value: b.id, label: b.label }))]} />
        )}
        {step === "SEND" && <TextField id={id("reference")} label={movement.kind === "FUNDING" ? "Cheque or withdrawal number" : "Reference (optional)"}
          name="reference" maxLength={100} autoComplete="off" defaultValue={v.reference} error={e.reference}
          hint={movement.kind === "FUNDING" ? "Needed when the cash comes from the bank." : undefined} />}
        {step === "PAY" && <TextField id={id("reference")} label="Bill or voucher number" name="reference" maxLength={100} autoComplete="off"
          defaultValue={v.reference} error={e.reference} />}
        {step === "RESOLVE" && (
          <SelectField id={id("outcome")} label="What happened" name="outcome" value={returned ? "RETURNED" : "ARRIVED"}
            onChange={(event) => setReturned(event.target.value === "RETURNED")}
            options={[{ value: "ARRIVED", label: "Some or all of it arrived" },
              { value: "RETURNED", label: movement.fromBranchId ? "The sender has it all back" : "It all went back to the bank" }]} />
        )}
        {(step === "COUNT" || step === "CONFIRM" || (step === "RESOLVE" && !returned)) && (
          <TextField id={id("amount")} name="amount" inputMode="decimal" autoComplete="off" defaultValue={v.amount} error={e.amount}
            label={currencyLabel(step === "COUNT" ? "Cash counted" : step === "CONFIRM" ? "Received in the bank" : "Arrived")} />
        )}
        {step !== "CANCEL" && step !== "SEND" && step !== "PAY" && (
          <TextField id={id("note")} label={step === "REJECT" ? "Reason" : step === "RESOLVE" ? "What was found" : "Note (optional)"} name="note"
            maxLength={500} defaultValue={v.note} error={e.note}
            hint={step === "COUNT" || step === "CONFIRM" ? "Needed when the amount is not what was sent." : undefined} />
        )}
        <SubmitButton variant={step === "REJECT" || step === "CANCEL" ? "danger" : "secondary"} confirm={confirm[step]}>{LABEL[step]}</SubmitButton>
      </form>
    </details>
  );
}
