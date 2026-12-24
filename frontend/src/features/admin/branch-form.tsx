"use client";

import { useActionState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SelectField } from "@/components/ui/select-field";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import { TextField } from "@/components/ui/text-field";
import type { Branch } from "@/types/branch";
import type { FormState } from "@/validators/form-state";
import { changeInvestorBranchAction, saveBranchAction } from "./branch-actions";
import type { BranchChoice } from "./branch-choices";

/** Adds a branch, or edits {@code branch} when given. */
export function BranchDetailsForm({ branch }: { branch?: Branch }) {
  const [state, action] = useActionState<FormState, FormData>(saveBranchAction.bind(null, branch?.id ?? null), {});
  const e = state.fieldErrors ?? {};
  const key = branch?.id ?? "new";
  return (
    <form action={action} className="space-y-4" noValidate>
      <FormFeedback state={state} />
      <div className="grid gap-4 sm:grid-cols-2">
        <TextField id={`${key}-name`} label="Branch name" name="name" placeholder="Satara" maxLength={100}
          defaultValue={state.values?.name ?? branch?.name} error={e.name} />
        <TextField id={`${key}-code`} label="Code" name="code" placeholder="BR001" maxLength={20}
          defaultValue={state.values?.code ?? branch?.code} error={e.code} />
      </div>
      <TextArea id={`${key}-address`} label="Address" name="address" rows={3} maxLength={500}
        defaultValue={state.values?.address ?? branch?.address} error={e.address} />
      <div className="grid gap-4 sm:grid-cols-2">
        {([["city", "City"], ["district", "District"], ["state", "State"], ["contactPhone", "Phone"]] as const).map(([name, label]) => (
          <TextField key={name} id={`${key}-${name}`} label={`${label} (optional)`} name={name} maxLength={name === "contactPhone" ? 20 : 100}
            type={name === "contactPhone" ? "tel" : "text"} defaultValue={state.values?.[name] ?? branch?.[name] ?? ""} error={e[name]} />
        ))}
        <TextField id={`${key}-openedOn`} label="Opened on (optional)" name="openedOn" type="date"
          defaultValue={state.values?.openedOn ?? branch?.openedOn ?? ""} error={e.openedOn} />
      </div>
      <SubmitButton variant={branch ? "quiet" : "primary"}>{branch ? "Save changes" : "Add branch"}</SubmitButton>
    </form>
  );
}

/** The one branch an investor belongs to: Head Office unless another is chosen. */
export function BranchSelect({ branches, selected, error }: { branches: BranchChoice[]; selected?: string; error?: string }) {
  // An inactive branch is offered only to someone who already has it.
  const offered = branches.filter((b) => b.active || b.id === selected);
  if (offered.length === 0) return null;
  // A branch employee is not offered Head Office; with one branch there is nothing to decide.
  const preset = offered.find((b) => b.headOffice) ?? (offered.length === 1 ? offered[0] : undefined);
  return (
    <SelectField label="Branch" name="branchId" placeholder="Choose a branch" error={error}
      defaultValue={selected || preset?.id || ""}
      options={offered.map((b) => ({ value: b.id, label: b.active ? b.name : `${b.name} (inactive)` }))} />
  );
}

/** Moves an investor to another branch, or puts an online investor at one. */
export function InvestorBranchForm({ userId, branches, current }: { userId: string; branches: BranchChoice[]; current?: string }) {
  const [state, action] = useActionState<FormState, FormData>(changeInvestorBranchAction.bind(null, userId), {});
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <BranchSelect branches={branches} selected={state.values?.branchId ?? current} error={state.fieldErrors?.branchId} />
      <TextField label="Reason" name="reason" maxLength={500} defaultValue={state.values?.reason} error={state.fieldErrors?.reason} />
      <SubmitButton variant="secondary">Save branch</SubmitButton>
    </form>
  );
}
