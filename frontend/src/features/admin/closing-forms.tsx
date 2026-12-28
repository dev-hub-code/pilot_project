"use client";

import { type FormEvent, useActionState, useState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextField } from "@/components/ui/text-field";
import type { ClosingAction, DayClosing } from "@/types/branch-cash";
import type { Money } from "@/types/plan";
import { formatDate } from "@/utils/format";
import { currencyLabel, formatMoney } from "@/utils/money";
import type { FormState } from "@/validators/form-state";
import { closeDayAction, decideClosingAction } from "./cash-actions";
import { NOTES } from "./cash-labels";

/** An amount in paise, so sums are exact. */
const paise = (text: string) => Math.round(Number(text || 0) * 100);
const money = (amount: number, like: Money): Money => ({ ...like, amount: (amount / 100).toFixed(2) });

/** Counts the notes and shows the total against the book as they are typed. */
export function CloseDayForm({ branchId, day, expected, carried }: { branchId: string; day: string; expected: Money; carried: Money }) {
  const [state, action] = useActionState<FormState, FormData>(closeDayAction.bind(null, branchId, day, expected.amount), {});
  const [counted, setCounted] = useState<number | null>(null);
  const v = state.values ?? {};
  const e = state.fieldErrors ?? {};
  const difference = counted === null ? 0 : counted - paise(expected.amount) - paise(carried.amount);
  const recount = (event: FormEvent<HTMLFormElement>) => {
    const data = new FormData(event.currentTarget);
    const text = (name: string) => String(data.get(name) ?? "").trim();
    const total = NOTES.reduce((sum, note) => sum + note * 100 * Number(text(`n${note}`) || 0), paise(text("coins")));
    setCounted([...NOTES.map((note) => `n${note}`), "coins"].every((name) => text(name) === "") || Number.isNaN(total) ? null : total);
  };
  return (
    <form action={action} onInput={recount} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
        {NOTES.map((note) => (
          <TextField key={note} label={`₹${note} notes`} name={`n${note}`} inputMode="numeric" autoComplete="off" placeholder="0"
            defaultValue={v[`n${note}`]} error={e[`n${note}`]} />
        ))}
      </div>
      <TextField label={currencyLabel("Coins, total")} name="coins" inputMode="decimal" autoComplete="off" placeholder="0" defaultValue={v.coins} error={e.coins} />
      <dl aria-live="polite" className="grid grid-cols-2 gap-3 rounded-xl bg-background p-4 text-sm">
        <div><dt className="text-muted">Counted</dt><dd className="text-lg font-semibold tabular-nums">{counted === null ? "—" : formatMoney(money(counted, expected))}</dd></div>
        <div>
          <dt className="text-muted">Difference</dt>
          <dd className={`text-lg font-semibold tabular-nums ${difference === 0 ? "" : "text-rose-700 dark:text-rose-400"}`}>
            {counted === null ? "—" : difference === 0 ? "None" : `${formatMoney(money(Math.abs(difference), expected))} ${difference < 0 ? "short" : "over"}`}
          </dd>
        </div>
      </dl>
      <TextField label={difference === 0 ? "Note (optional)" : "Why is there a difference?"} name="explanation" maxLength={500}
        defaultValue={v.explanation} error={e.explanation}
        hint={difference === 0 ? undefined : "Count again first. The book stays as it is until Head Office settles the difference."} />
      <SubmitButton confirm={`Close ${formatDate(day)}? No more cash can be recorded on that day. Only Head Office can reopen it.`}>Close the day</SubmitButton>
    </form>
  );
}

const LABEL: Record<ClosingAction, string> = { ACCEPT: "Accept", SETTLE: "Settle difference", REOPEN: "Reopen day" };

/** Head Office's decision, closed until chosen. */
export function ClosingDecisionForm({ closing: c, step }: { closing: DayClosing; step: ClosingAction }) {
  const [state, action] = useActionState<FormState, FormData>(decideClosingAction.bind(null, c.id, step), {});
  const missing = c.difference.amount.startsWith("-");
  const amount = formatMoney({ ...c.difference, amount: c.difference.amount.replace("-", "") });
  const confirm: Record<ClosingAction, string> = {
    ACCEPT: `Accept ${c.branch}'s closing of ${formatDate(c.day)}?`,
    SETTLE: `${missing ? "Take" : "Add"} ${amount} ${missing ? "out of" : "to"} the cash book of ${c.branch}? It is recorded as a correction.`,
    REOPEN: `Reopen ${formatDate(c.day)} for ${c.branch}? The branch must count and close it again.`,
  };
  return (
    <details open={Boolean(state.error || state.fieldErrors) || undefined} className="w-full">
      <summary className="inline-flex min-h-9 cursor-pointer items-center text-sm font-medium text-gold-text">{LABEL[step]}…</summary>
      <form action={action} className="mt-2 max-w-md space-y-3" noValidate>
        <FormFeedback state={state} />
        <TextField id={`${c.id}-${step}`} name="note" maxLength={500} defaultValue={state.values?.note} error={state.fieldErrors?.note}
          label={step === "ACCEPT" ? "Note (optional)" : step === "SETTLE" ? "What was found" : "Reason"} />
        <SubmitButton variant={step === "REOPEN" ? "danger" : "secondary"} confirm={confirm[step]}>{LABEL[step]}</SubmitButton>
      </form>
    </details>
  );
}
