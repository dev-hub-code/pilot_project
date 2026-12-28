"use client";

import { Landmark } from "lucide-react";
import { useActionState, useEffect, useState, useTransition } from "react";
import { Button } from "@/components/ui/button";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SubmitButton } from "@/components/ui/submit-button";
import type { InitiatePaymentPreview } from "@/types/withdrawal";
import { formatMoney } from "@/utils/money";
import type { FormState } from "@/validators/form-state";
import { initiatePaymentAction, previewPaymentAction } from "./withdrawal-actions";

export const BULK_PAY_FORM = "bulk-pay";

const boxes = () => [...document.querySelectorAll<HTMLInputElement>(`input[form="${BULK_PAY_FORM}"]`)];

/**
 * The bar above the ready-to-pay queue: totals the ticked rows first, says which cannot be paid, then pays exactly the
 * ones it showed. Changing the ticks drops the preview.
 */
export function BulkPayBar({ count }: { count: number }) {
  const [preview, setPreview] = useState<InitiatePaymentPreview | null>(null);
  const [problem, setProblem] = useState<string>();
  const [checking, startChecking] = useTransition();
  const [state, pay] = useActionState<FormState>(async (previous) => {
    const result = await initiatePaymentAction(preview?.eligible ?? [], previous);
    setPreview(null);
    return result;
  }, {});

  useEffect(() => {
    const changed = (event: Event) => {
      if (event.target instanceof HTMLInputElement && event.target.getAttribute("form") === BULK_PAY_FORM) setPreview(null);
    };
    document.addEventListener("change", changed);
    return () => document.removeEventListener("change", changed);
  }, []);

  const check = () => startChecking(async () => {
    const result = await previewPaymentAction(boxes().filter((box) => box.checked).map((box) => box.value));
    setProblem(result.error);
    setPreview(result.preview ?? null);
  });

  return (
    <section aria-label="Pay withdrawals" className="space-y-4 rounded-xl border border-gold/30 bg-gold/5 p-4">
      <FormFeedback state={problem ? { error: problem } : state} />
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="flex items-center gap-2 text-sm">
          {count > 0 && (
            <input type="checkbox" aria-label="Select all on this page" className="size-4"
              onChange={(e) => {
                for (const box of boxes()) box.checked = e.currentTarget.checked;
                setPreview(null);
              }} />
          )}
          <Landmark className="size-4 shrink-0 text-gold-text" aria-hidden="true" />
          {count === 0 ? "Nothing here is waiting for you to pay."
            : `${count} approved withdrawal${count === 1 ? "" : "s"} on this page. Tick the ones to pay now.`}
        </p>
        {count > 0 && !preview && <Button type="button" onClick={check} disabled={checking}>{checking ? "Checking…" : "Check and total"}</Button>}
      </div>

      {preview && (
        <div className="space-y-4 border-t border-gold/30 pt-4" aria-live="polite">
          <dl className="grid grid-cols-2 gap-4 text-sm sm:grid-cols-4">
            <Figure label="Can be paid" value={String(preview.eligible.length)} />
            <Figure label="Withdrawn" value={formatMoney(preview.gross)} />
            <Figure label="Charges and tax" value={formatMoney(preview.deductions)} />
            <Figure label="To pay out" value={formatMoney(preview.net)} />
          </dl>
          <Notes title="Cannot be paid, and left out" items={preview.blocked} />
          <Notes title="Check before paying" items={preview.warnings} />
          <form action={pay} className="flex flex-wrap gap-2">
            {preview.eligible.length > 0 && (
              <SubmitButton pendingLabel="Initiating…"
                confirm={`Initiate payment of ${formatMoney(preview.net)} for ${preview.eligible.length} withdrawal${preview.eligible.length === 1 ? "" : "s"}? They go on a bank sheet and move to Processing.`}>
                Initiate payment
              </SubmitButton>
            )}
            <Button type="button" variant="quiet" onClick={() => setPreview(null)}>Change selection</Button>
          </form>
        </div>
      )}
    </section>
  );
}

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-xs text-muted">{label}</dt>
      <dd className="mt-1 font-semibold tabular-nums">{value}</dd>
    </div>
  );
}

function Notes({ title, items }: { title: string; items: InitiatePaymentPreview["blocked"] }) {
  if (items.length === 0) return null;
  return (
    <div className="text-sm">
      <p className="font-medium text-amber-700 dark:text-amber-400">{title}</p>
      <ul className="mt-1 space-y-1 text-xs text-muted">
        {items.map((item) => <li key={item.id}><span className="font-mono">{item.reference}</span>: {item.reason}</li>)}
      </ul>
    </div>
  );
}
