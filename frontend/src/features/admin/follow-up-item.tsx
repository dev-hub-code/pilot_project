import { CalendarClock, CircleCheck } from "lucide-react";
import Link from "next/link";
import type { FollowUp } from "@/types/investor-care";
import { formatDate } from "@/utils/format";
import { CompleteFollowUpForm } from "./care-forms";

/** One follow-up, with its investor when it is listed among other investors'. */
export function FollowUpItem({ followUp: f, showInvestor = false }: { followUp: FollowUp; showInvestor?: boolean }) {
  return (
    <li className="space-y-1.5 py-3 text-sm first:pt-0 last:pb-0">
      {showInvestor && (
        <p className="flex flex-wrap items-baseline gap-x-2">
          <Link href={`/platform/users/${f.investorId}`} className="inline-flex min-h-6 items-center font-medium text-gold-text hover:underline">{f.investor}</Link>
          <span className="font-mono text-xs text-muted">{f.userCode}</span>
          {f.branch && <span className="text-xs text-muted">{f.branch}</span>}
        </p>
      )}
      <p className="font-medium break-words">{f.subject}</p>
      <p className={`flex flex-wrap items-center gap-1.5 text-xs ${f.overdue ? "text-rose-700 dark:text-rose-300" : "text-muted"}`}>
        {f.doneAt ? <CircleCheck aria-hidden="true" className="size-3.5" /> : <CalendarClock aria-hidden="true" className="size-3.5" />}
        {f.doneAt ? `Done ${formatDate(f.doneAt)} by ${f.doneBy}` : `${f.overdue ? "Overdue: by" : "By"} ${formatDate(f.dueOn)} · ${f.createdBy}`}
      </p>
      {f.outcome ? <p className="whitespace-pre-line text-muted">{f.outcome}</p>
        : <CompleteFollowUpForm investorId={f.investorId} followUpId={f.id} />}
    </li>
  );
}
