"use client";

import { Check, Minus, SlidersHorizontal } from "lucide-react";
import { useState } from "react";
import type { Role } from "@/types/auth";
import { type JobProfile, abilities, availableProfiles, profileOf } from "./job-profiles";
import { type RoleDepartment, RoleChoices } from "./role-choices";

/**
 * "What will this person do?": one job profile, or the full role picker under Advanced. Either way the form sends the
 * chosen roles as {@code roles}.
 */
export function JobChoice({ roles, departments, selected, error }: {
  roles: Role[];
  departments?: RoleDepartment[];
  selected: string[];
  error?: string;
}) {
  const profiles = availableProfiles(roles);
  const [profile, setProfile] = useState<JobProfile | undefined>(() => profileOf(profiles, selected));
  // Roles that are no profile (or no profiles at all) can only be shown as they are.
  const [advanced, setAdvanced] = useState(() => profiles.length === 0 || (selected.length > 0 && !profileOf(profiles, selected)));

  if (advanced) {
    return (
      <div className="space-y-3">
        <RoleChoices roles={roles} departments={departments} selected={profile ? [...profile.roles] : selected} error={error} />
        {profiles.length > 0 && (
          <button type="button" onClick={() => setAdvanced(false)} className="min-h-8 text-sm text-gold-text hover:underline">
            Choose a job profile instead
          </button>
        )}
      </div>
    );
  }
  const access = profile && abilities(profile, roles);
  return (
    <fieldset className="space-y-4">
      <legend className="text-sm font-semibold text-foreground">What will this person do?</legend>
      {profile?.roles.map((role) => <input key={role} type="hidden" name="roles" value={role} />)}
      <div className="grid gap-2 sm:grid-cols-2">
        {profiles.map((p) => {
          const on = p.key === profile?.key;
          return (
            <button key={p.key} type="button" aria-pressed={on} onClick={() => setProfile(p)}
              className={`flex items-start gap-3 rounded-xl border px-3 py-3 text-left text-sm transition-colors ${on
                ? "border-gold bg-gold/5" : "border-border bg-surface hover:border-gold/50"}`}>
              <span aria-hidden="true" className={`mt-0.5 flex size-5 shrink-0 items-center justify-center rounded-full ${on
                ? "bg-gold text-on-gold" : "ring-1 ring-border"}`}>{on && <Check className="size-3.5" />}</span>
              <span className="min-w-0">
                <span className="block font-medium">{p.title}</span>
                <span className="block text-xs text-muted">{p.summary}</span>
              </span>
            </button>
          );
        })}
      </div>
      {access && (
        <div aria-live="polite" className="grid gap-4 rounded-xl bg-background/60 p-4 text-sm ring-1 ring-border sm:grid-cols-2">
          <Abilities title="They can" items={access.can} allowed />
          <Abilities title="They cannot" items={access.cannot} />
        </div>
      )}
      {error && <p className="text-xs text-rose-600 dark:text-rose-400">{error}</p>}
      <button type="button" onClick={() => setAdvanced(true)} className="inline-flex min-h-8 items-center gap-1.5 text-sm text-muted hover:text-foreground">
        <SlidersHorizontal aria-hidden="true" className="size-4" /> Advanced: choose roles one by one
      </button>
    </fieldset>
  );
}

function Abilities({ title, items, allowed = false }: { title: string; items: string[]; allowed?: boolean }) {
  const Icon = allowed ? Check : Minus;
  return (
    <div>
      <p className="font-medium">{title}</p>
      <ul className="mt-2 space-y-1.5 text-xs">
        {items.map((item) => (
          <li key={item} className={`flex items-center gap-2 ${allowed ? "" : "text-muted"}`}>
            <Icon aria-hidden="true" className={`size-3.5 shrink-0 ${allowed ? "text-emerald-600 dark:text-emerald-400" : ""}`} /> {item}
          </li>
        ))}
      </ul>
    </div>
  );
}
