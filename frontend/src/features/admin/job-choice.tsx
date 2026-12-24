"use client";

import { Building2, Check, MapPin, Minus, Plus, SlidersHorizontal, TriangleAlert } from "lucide-react";
import { useState } from "react";
import type { Role } from "@/types/auth";
import { type BranchChoice, BranchChoices } from "./branch-choices";
import { type Job, type Office, abilities, accessChange, availableJobs, jobOf } from "./job-profiles";
import { type RoleDepartment, RoleChoices } from "./role-choices";
import { roleName } from "./role-labels";

/**
 * Where someone works, which branches, and their job. The form sends the job's role as {@code roles} and the branches
 * as {@code branches}. Head Office people with special roles can be given them one by one under Advanced.
 *
 * @param selected the roles they have now; none for someone new
 */
export function JobChoice({ roles, departments, branches, selected, selectedBranches = [], error, branchError }: {
  roles: Role[];
  departments?: RoleDepartment[];
  branches: BranchChoice[];
  selected: string[];
  selectedBranches?: string[];
  error?: string;
  branchError?: string;
}) {
  const jobs = availableJobs(roles);
  const current = jobOf(jobs, selected);
  const old = selected.filter((name) => roles.find((r) => r.name === name)?.retired);
  const [job, setJob] = useState<Job | undefined>(current);
  const [office, setOffice] = useState<Office>(current?.office ?? "HEAD_OFFICE");
  // Someone with special roles starts on them; someone on old roles is asked for a new job.
  const [advanced, setAdvanced] = useState(jobs.length === 0 || (selected.length > 0 && !current && old.length < selected.length));
  const access = job && abilities(job, roles);
  const change = job && selected.length > 0 && job !== current ? accessChange(selected, [job.role], roles) : null;

  return (
    <div className="space-y-6">
      {old.length > 0 && (
        <p className="flex items-start gap-2 rounded-xl bg-amber-500/10 px-3 py-2.5 text-sm text-amber-800 dark:text-amber-200">
          <TriangleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          <span>Still on {old.length === 1 ? "an old role" : "old roles"}: {old.map(roleName).join(", ")}. It keeps working until you choose a job below.</span>
        </p>
      )}
      <input type="hidden" name="office" value={office} />
      <fieldset className="space-y-3">
        <legend className="text-sm font-semibold text-foreground">Where do they work?</legend>
        <div className="grid gap-2 sm:grid-cols-2">
          {([["HEAD_OFFICE", "Head Office", "Works across every branch", Building2], ["BRANCH", "Branch", "Sees only their own branches", MapPin]] as const)
            .map(([key, title, summary, Icon]) => (
              <Choice key={key} on={office === key} title={title} summary={summary} icon={<Icon aria-hidden="true" className="size-4" />}
                onClick={() => {
                  setOffice(key);
                  if (job?.office !== key) setJob(undefined);
                  if (key === "BRANCH") setAdvanced(false);
                }} />
            ))}
        </div>
      </fieldset>
      {office === "BRANCH" && <BranchChoices branches={branches} selected={selectedBranches} error={branchError} />}

      {advanced && office === "HEAD_OFFICE" ? (
        <div className="space-y-3">
          <RoleChoices departments={departments} selected={job ? [job.role] : selected} error={error}
            roles={roles.filter((r) => !r.branchRole && (!r.retired || selected.includes(r.name)))} />
          {jobs.length > 0 && (
            <button type="button" onClick={() => setAdvanced(false)} className="min-h-8 text-sm text-gold-text hover:underline">
              Choose a job instead
            </button>
          )}
        </div>
      ) : (
        <fieldset className="space-y-4">
          <legend className="text-sm font-semibold text-foreground">What is their job?</legend>
          {job && <input type="hidden" name="roles" value={job.role} />}
          <div className="grid gap-2 sm:grid-cols-2">
            {jobs.filter((j) => j.office === office).map((j) => (
              <Choice key={j.role} on={j === job} title={j.title} summary={j.summary} onClick={() => setJob(j)} />
            ))}
          </div>
          <div aria-live="polite" className="space-y-4 empty:hidden">
            {change && (
              <div className="grid gap-4 rounded-xl p-4 text-sm ring-1 ring-gold/40 sm:grid-cols-2">
                <Abilities title={`Gains (${change.gains.length})`} items={change.gains} kind="gain" />
                <Abilities title={`Loses (${change.loses.length})`} items={change.loses} kind="lose" />
              </div>
            )}
            {access && (
              <div className="grid gap-4 rounded-xl bg-background/60 p-4 text-sm ring-1 ring-border sm:grid-cols-2">
                <Abilities title={office === "BRANCH" ? "They can, at their own branches only" : "They can"} items={access.can} kind="can" />
                <Abilities title="They cannot" items={access.cannot} kind="cannot" />
              </div>
            )}
          </div>
          {error && <p className="text-xs text-rose-600 dark:text-rose-400">{error}</p>}
          {office === "HEAD_OFFICE" && (
            <button type="button" onClick={() => setAdvanced(true)} className="inline-flex min-h-8 items-center gap-1.5 text-sm text-muted hover:text-foreground">
              <SlidersHorizontal aria-hidden="true" className="size-4" /> Advanced: choose roles one by one
            </button>
          )}
        </fieldset>
      )}
    </div>
  );
}

function Choice({ on, title, summary, icon, onClick }: {
  on: boolean; title: string; summary: string; icon?: React.ReactNode; onClick: () => void;
}) {
  return (
    <button type="button" aria-pressed={on} onClick={onClick}
      className={`flex items-start gap-3 rounded-xl border px-3 py-3 text-left text-sm transition-colors ${on
        ? "border-gold bg-gold/5" : "border-border bg-surface hover:border-gold/50"}`}>
      <span aria-hidden="true" className={`mt-0.5 flex size-5 shrink-0 items-center justify-center rounded-full ${on
        ? "bg-gold text-on-gold" : icon ? "text-gold-text" : "ring-1 ring-border"}`}>{on ? <Check className="size-3.5" /> : icon}</span>
      <span className="min-w-0">
        <span className="block font-medium">{title}</span>
        <span className="block text-xs text-muted">{summary}</span>
      </span>
    </button>
  );
}

const ICON = { can: Check, cannot: Minus, gain: Plus, lose: Minus } as const;

function Abilities({ title, items, kind }: { title: string; items: string[]; kind: keyof typeof ICON }) {
  const Icon = ICON[kind];
  return (
    <div>
      <p className="font-medium">{title}</p>
      <ul className="mt-2 space-y-1.5 text-xs">
        {items.length === 0 && <li className="text-muted">Nothing</li>}
        {items.map((item) => (
          <li key={item} className={`flex items-center gap-2 ${kind === "cannot" ? "text-muted" : ""}`}>
            <Icon aria-hidden="true" className={`size-3.5 shrink-0 ${kind === "can" || kind === "gain" ? "text-emerald-600 dark:text-emerald-400"
              : kind === "lose" ? "text-rose-600 dark:text-rose-400" : ""}`} /> {item}
          </li>
        ))}
      </ul>
    </div>
  );
}
