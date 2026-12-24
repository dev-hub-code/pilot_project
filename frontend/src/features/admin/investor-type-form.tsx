"use client";

import { useActionState, useState } from "react";
import { FormFeedback } from "@/components/ui/form-feedback";
import { SelectField } from "@/components/ui/select-field";
import { SubmitButton } from "@/components/ui/submit-button";
import { TextArea } from "@/components/ui/text-area";
import type { FormState } from "@/validators/form-state";
import type { BranchChoice } from "./branch-choices";
import { BranchSelect } from "./branch-form";
import { changeInvestorTypeAction } from "./investor-actions";

type InvestorType = "ONLINE" | "NETWORK";

/** An administrator switches an investor between online and network, with a reason for the audit log. */
export function InvestorTypeForm({ userId, current, signupsJoinNetwork, branches, currentBranch }: {
  userId: string;
  current: InvestorType;
  signupsJoinNetwork: boolean;
  branches: BranchChoice[];
  currentBranch?: string;
}) {
  const [state, action] = useActionState<FormState, FormData>(changeInvestorTypeAction.bind(null, userId), {});
  const [type, setType] = useState<InvestorType>((state.values?.investorType as InvestorType) ?? current);
  const e = state.fieldErrors ?? {};
  return (
    <form action={action} className="space-y-3" noValidate>
      <FormFeedback state={state} />
      <SelectField label="Investor type" name="investorType" value={type}
        onChange={(event) => setType(event.target.value as InvestorType)} error={e.investorType}
        options={[
          { value: "ONLINE", label: "Online: one-time commission on level 1, pays online" },
          { value: "NETWORK", label: "Network: monthly commission on four levels, paid by sheet or cash" },
        ]} />
      {type === "NETWORK" && (
        <label className="flex items-start gap-3 rounded-lg border border-border px-3 py-2 text-sm">
          {/* Keyed so it takes the saved setting again after a change. */}
          <input key={String(signupsJoinNetwork)} type="checkbox" name="signupsJoinNetwork"
            defaultChecked={current === "NETWORK" ? signupsJoinNetwork : false} className="mt-0.5 size-4" />
          <span>
            <span className="font-medium">People who sign up with their link join the network too</span>
            <span className="block text-xs text-muted">Applies to new signups only; their existing downline keeps its type.</span>
          </span>
        </label>
      )}
      {type === "NETWORK" && current === "ONLINE" && (
        <BranchSelect branches={branches} selected={state.values?.branchId ?? currentBranch} error={e.branchId} />
      )}
      <TextArea label="Reason" name="reason" rows={2} defaultValue={state.values?.reason} error={e.reason} />
      <p className="text-xs text-muted">
        Holdings, balances and commission already earned stay as they are; from now on the investor earns, pays and is
        paid as the new type. Not possible while they have an order awaiting payment or a withdrawal in progress.
      </p>
      <SubmitButton variant="secondary"
        confirm={(form) => {
          const to = new FormData(form).get("investorType");
          return to === current
            ? "Change whether this investor's signups join the network?"
            : `Make this investor ${to === "NETWORK" ? "a network" : "an online"} investor? Which plans they can buy, how they pay and how they are paid change from now on.`;
        }}>
        Save investor type
      </SubmitButton>
    </form>
  );
}
