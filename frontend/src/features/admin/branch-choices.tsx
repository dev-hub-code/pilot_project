"use client";

import { useState } from "react";
import { Check, MapPin } from "lucide-react";

/** A branch, as far as the picker needs it. */
export interface BranchChoice {
  id: string;
  name: string;
  active: boolean;
  headOffice?: boolean;
}

/** The branches an employee works at: one or several. */
export function BranchChoices({ branches, selected, error }: { branches: BranchChoice[]; selected: string[]; error?: string }) {
  const [chosen, setChosen] = useState<Set<string>>(() => new Set(selected));
  // Head Office people are not limited to branches. A closed branch is offered only to someone who already has it.
  const offered = branches.filter((b) => (b.active && !b.headOffice) || selected.includes(b.id));
  const toggle = (id: string, on: boolean) => setChosen((prev) => {
    const next = new Set(prev);
    if (on) next.add(id); else next.delete(id);
    return next;
  });
  return (
    <fieldset className="space-y-3">
      <legend className="flex items-center gap-2 text-sm font-semibold text-foreground">
        <MapPin aria-hidden="true" className="size-4 text-gold-text" /> Branches
      </legend>
      {offered.length === 0 ? (
        <p className="text-xs text-muted">There are no branches yet. Add them on the Branches page first.</p>
      ) : (
        <>
          <p className="-mt-1 text-xs text-muted">Tick every branch this person works at: one or several.</p>
          <div className="grid gap-2 sm:grid-cols-2">
            {offered.map((b) => {
              const on = chosen.has(b.id);
              return (
                <label key={b.id}
                  className={`flex cursor-pointer items-center gap-3 rounded-xl border px-3 py-3 text-sm transition-colors has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-gold/40 ${on
                    ? "border-gold bg-gold/5" : "border-border bg-surface hover:border-gold/50"}`}>
                  <input type="checkbox" name="branches" value={b.id} checked={on} onChange={(e) => toggle(b.id, e.target.checked)} className="sr-only" />
                  <span aria-hidden="true" className={`flex size-5 shrink-0 items-center justify-center rounded-md transition-colors ${on
                    ? "bg-gold text-on-gold" : "ring-1 ring-border"}`}>
                    {on && <Check className="size-3.5" />}
                  </span>
                  <span className="min-w-0 font-medium break-words">{b.name}{!b.active && <span className="font-normal text-muted"> (inactive)</span>}</span>
                </label>
              );
            })}
          </div>
        </>
      )}
      {error && <p className="text-xs text-rose-600 dark:text-rose-400">{error}</p>}
    </fieldset>
  );
}
