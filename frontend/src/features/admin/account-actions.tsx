import { LinkButton } from "@/components/ui/link-button";
import { Card } from "@/components/ui/card";
import type { AccountDeletion } from "@/types/privacy";
import type { AdminUserSummary } from "@/types/user";
import { formatDate } from "@/utils/format";
import { enableUserAction, reactivateUserAction, suspendUserAction } from "./actions";
import { ReasonForm } from "./decision-forms";
import { RecordDeletionForm } from "./record-deletion-form";

interface AccountActionsProps {
  user: AdminUserSummary;
  deletion: AccountDeletion;
  canSuspend: boolean;
  canReopen: boolean;
  canAnswerRequests: boolean;
}

/**
 * The two things that can happen to an account, kept apart: suspending blocks it for a while and deletes nothing;
 * deleting is for good, and only when the person asks.
 */
export function AccountActions({ user, deletion, canSuspend, canReopen, canAnswerRequests }: AccountActionsProps) {
  return (
    <>
      {canSuspend && user.status !== "DISABLED" && <SuspendCard user={user} senior={canReopen} />}
      {(user.kind === "INVESTOR" || user.status === "DISABLED") && (
        <DeleteCard user={user} deletion={deletion} canReopen={canReopen} canAnswerRequests={canAnswerRequests} />
      )}
    </>
  );
}

function SuspendCard({ user, senior }: { user: AdminUserSummary; senior: boolean }) {
  if (user.status === "SUSPENDED") {
    return (
      <Card title="Suspended" description="They cannot sign in. Nothing has been deleted.">
        <p className="mb-4 text-sm text-muted">Reactivating lets them sign in again and pays the returns held back meanwhile.</p>
        <ReasonForm action={reactivateUserAction.bind(null, user.id)} label="Reason" submitLabel="Reactivate" variant="primary" />
      </Card>
    );
  }
  return (
    <Card className="border-amber-300/60 dark:border-amber-500/30" title="Suspend account" description="Temporary. Nothing is deleted, and you can undo it.">
      <ul className="mb-4 list-disc space-y-1 pl-5 text-sm text-muted">
        <li>They are signed out now and cannot sign in.</li>
        {user.kind === "INVESTOR" && <li>Their returns are held back, and paid when you reactivate the account.</li>}
        {user.kind === "INVESTOR" && <li>They earn no referral commission meanwhile.</li>}
        {senior && <li>Because you are a senior administrator, only a senior administrator can undo it.</li>}
      </ul>
      <ReasonForm action={suspendUserAction.bind(null, user.id)} label="Reason" submitLabel="Suspend"
        confirm={`Suspend ${user.email}? They are signed out now. Nothing is deleted, and you can reactivate the account later.`} />
    </Card>
  );
}

function DeleteCard({ user, deletion: d, canReopen, canAnswerRequests }: Omit<AccountActionsProps, "canSuspend">) {
  if (d.profileErasedAt) {
    return (
      <Card title="Account deleted" description="This cannot be undone.">
        <p className="text-sm text-muted">
          Their profile was deleted on {formatDate(d.profileErasedAt)}.{" "}
          {d.recordsErasedAt ? `The records the law had us keep were deleted on ${formatDate(d.recordsErasedAt)}.`
            : d.recordsErasedAfter ? `Records the law has us keep stay until at least ${formatDate(d.recordsErasedAfter)}.`
              : "Records the law has us keep are still stored."}
        </p>
      </Card>
    );
  }
  if (user.status === "DISABLED") {
    return (
      <Card title={d.closedAt ? "Deletion scheduled" : "Account closed"}
        description={d.closedAt ? `They asked for deletion. The account was closed on ${formatDate(d.closedAt)}.` : "They cannot sign in. No deletion is scheduled."}>
        {d.closedAt && (
          <ul className="mb-4 list-disc space-y-1 pl-5 text-sm text-muted">
            <li>Profile: {d.profileErasedAfter ? `deleted after ${formatDate(d.profileErasedAfter)}` : "no deletion date set"}.</li>
            <li>Identity, bank and payment records: {d.recordsErasedAfter ? `kept until at least ${formatDate(d.recordsErasedAfter)}` : "no deletion date set"}.</li>
          </ul>
        )}
        {canReopen ? (
          <ReasonForm action={enableUserAction.bind(null, user.id)} label="Reason" variant={d.closedAt ? "danger" : "primary"}
            submitLabel={d.closedAt ? "Cancel deletion and reopen" : "Reopen"}
            confirm={d.closedAt ? `Reopen ${user.email}? This cancels the deletion they asked for, so do it only if they want their account back.` : undefined} />
        ) : <p className="text-sm text-muted">Only staff who may reopen closed accounts can undo this.</p>}
        {!d.closedAt && user.kind === "INVESTOR" && (
          <div className="mt-5 space-y-3 border-t border-border pt-4">
            <h3 className="text-sm font-medium">Delete account</h3>
            <RequestState user={user} deletion={d} canAnswerRequests={canAnswerRequests} />
          </div>
        )}
      </Card>
    );
  }
  return (
    <Card title="Delete account" description="Permanent, and only when the person asks.">
      <RequestState user={user} deletion={d} canAnswerRequests={canAnswerRequests} />
    </Card>
  );
}

/** Whether they asked for deletion, and a way to record it when they asked outside the app. */
function RequestState({ user, deletion: d, canAnswerRequests }: Pick<AccountActionsProps, "user" | "deletion" | "canAnswerRequests">) {
  if (d.requestedAt) {
    return (
      <div className="space-y-4 text-sm">
        <p>They asked on {formatDate(d.requestedAt)}. It must be answered by <strong>{formatDate(d.requestDueAt)}</strong>.</p>
        {canAnswerRequests ? <LinkButton href="/platform/privacy-requests" variant="secondary">Answer the request</LinkButton>
          : <p className="text-muted">Compliance answers it under Privacy Requests.</p>}
      </div>
    );
  }
  return (
    <div className="space-y-4">
      <p className="text-sm text-muted">
        They have not asked. {user.status !== "ACTIVE" ? "They cannot sign in, so they cannot ask in the app." : "They can ask under Settings, then Privacy."}
        {user.status === "ACTIVE" && " To only block the account, suspend it."}
      </p>
      {canAnswerRequests ? (
        <details className="text-sm">
          <summary className="cursor-pointer font-medium text-brand">They asked another way? Record it</summary>
          <div className="pt-4"><RecordDeletionForm userId={user.id} email={user.email} /></div>
        </details>
      ) : <p className="text-sm text-muted">If they ask by email, phone or letter, tell Compliance, who can record it.</p>}
    </div>
  );
}
