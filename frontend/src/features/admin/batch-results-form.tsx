"use client";

import { useActionState, useState, useTransition } from "react";
import { Button } from "@/components/ui/button";
import { Cell, DataTable } from "@/components/ui/data-table";
import { FileField } from "@/components/ui/file-field";
import { FormFeedback } from "@/components/ui/form-feedback";
import { StatusBadge } from "@/components/ui/status-badge";
import { SubmitButton } from "@/components/ui/submit-button";
import type { BatchResults } from "@/types/withdrawal";
import { formatMoney } from "@/utils/money";
import type { FormState } from "@/validators/form-state";
import { previewBatchResultsAction, recordBatchResultsAction } from "./withdrawal-actions";

const withFile = (file: File) => {
  const data = new FormData();
  data.append("file", file, file.name);
  return data;
};

const count = (n: number) => `${n} withdrawal${n === 1 ? "" : "s"}`;

/**
 * Records a whole batch from its bank sheet: checks the filled-in sheet first and shows what it would do, then records
 * exactly that. Choosing another file drops the preview.
 */
export function BatchResultsForm({ batchId }: { batchId: string }) {
  const [file, setFile] = useState<File | null>(null);
  const [results, setResults] = useState<BatchResults | null>(null);
  const [problem, setProblem] = useState<string>();
  const [checking, startChecking] = useTransition();
  const [state, record] = useActionState<FormState>(async () => {
    if (!file) return { error: "Choose the filled-in bank sheet." };
    const result = await recordBatchResultsAction(batchId, withFile(file));
    setResults(null);
    return result;
  }, {});

  const check = () => startChecking(async () => {
    const answer = file ? await previewBatchResultsAction(batchId, withFile(file)) : { error: "Choose the filled-in bank sheet." };
    setProblem(answer.error);
    setResults(answer.results ?? null);
  });
  const changes = results?.rows.length ?? 0;
  const blocked = (results?.problems.length ?? 0) > 0;

  return (
    <div className="space-y-4">
      <FormFeedback state={problem ? { error: problem } : results ? {} : state} />
      <ol className="list-inside list-decimal space-y-1 text-sm text-muted">
        <li>Pay from the downloaded bank sheet.</li>
        <li>In the same sheet, set <strong>Status</strong> to PAID or FAILED. Give the bank&apos;s reference in <strong>UTR</strong> for each paid row, and why in <strong>Remarks</strong> for each failed one.</li>
        <li>Leave Status empty for payments you don&apos;t know about yet, and upload the sheet again later.</li>
      </ol>
      <FileField label="Filled-in bank sheet" name="results-sheet" required hint="Excel (.xlsx), up to 2 MB. Nothing is recorded until you confirm."
        accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        onChange={(event) => {
          setFile(event.target.files?.[0] ?? null);
          setResults(null);
          setProblem(undefined);
        }} />
      {!results && (
        <Button type="button" onClick={check} disabled={checking || !file}>{checking ? "Checking…" : "Check the sheet"}</Button>
      )}

      {results && (
        <div className="space-y-4 border-t border-border pt-4" aria-live="polite">
          <dl className="grid grid-cols-2 gap-4 text-sm sm:grid-cols-4">
            <Figure label="Paid" value={String(results.paid)} note={formatMoney(results.paidTotal)} />
            <Figure label="Failed" value={String(results.failed)} note={formatMoney(results.failedTotal)} />
            <Figure label="No change" value={String(results.unchanged)} />
            <Figure label="To correct" value={String(results.problems.length)} />
          </dl>
          {blocked && (
            <section aria-label="Rows to correct" className="space-y-2">
              <p className="text-sm font-medium text-rose-700 dark:text-rose-400">
                Correct these rows and choose the sheet again. Nothing is recorded until every row is right.
              </p>
              <DataTable columns={["Row", "Withdrawal", "Problem"]}>
                {results.problems.map((p) => (
                  <tr key={p.row}>
                    <Cell className="tabular-nums">{p.row}</Cell>
                    <Cell className="font-mono">{p.reference ?? "—"}</Cell>
                    <Cell>{p.message}</Cell>
                  </tr>
                ))}
              </DataTable>
            </section>
          )}
          {changes > 0 && (
            <DataTable columns={["Withdrawal", "Investor", "Amount", "Result", "UTR or reason"]}>
              {results.rows.map((r) => (
                <tr key={r.withdrawalId}>
                  <Cell className="font-mono">{r.reference}</Cell>
                  <Cell>{r.name ?? "—"}</Cell>
                  <Cell className="tabular-nums">{formatMoney(r.amount)}</Cell>
                  <Cell><StatusBadge tone={r.paid ? "success" : "danger"}>{r.paid ? "Paid" : "Failed"}</StatusBadge></Cell>
                  <Cell className="break-words">{r.detail}</Cell>
                </tr>
              ))}
            </DataTable>
          )}
          {changes === 0 && !blocked && (
            <p className="text-sm text-muted">There is nothing new to record: no row has a new status.</p>
          )}
          <form action={record} className="flex flex-wrap gap-2">
            {changes > 0 && !blocked && (
              <SubmitButton pendingLabel="Recording…"
                confirm={`Record ${count(results.paid)} as paid (${formatMoney(results.paidTotal)}) and ${count(results.failed)} as failed? The investors are told, and a paid withdrawal cannot be changed back.`}>
                Record results
              </SubmitButton>
            )}
            <Button type="button" variant="quiet" onClick={() => setResults(null)}>Close the preview</Button>
          </form>
        </div>
      )}
    </div>
  );
}

function Figure({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div>
      <dt className="text-xs text-muted">{label}</dt>
      <dd className="mt-1 font-semibold tabular-nums">{value}{note && <span className="block text-xs font-normal text-muted">{note}</span>}</dd>
    </div>
  );
}
