import type { Metadata } from "next";
import Link from "next/link";
import { Download } from "lucide-react";
import { buttonBase, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { StatusBadge } from "@/components/ui/status-badge";
import { CancelRequestForm, ComplaintForm, ConsentForm, CorrectionForm, DeletionForm, NomineeForm } from "@/features/privacy/rights-forms";
import { CHANNEL_LABEL, REQUEST_LABEL, REQUEST_STATUS, correctionRows } from "@/features/privacy/labels";
import { authFetch } from "@/lib/server/auth/session";
import type { PrivacyOverview, PrivacyRequestType } from "@/types/privacy";
import { formatDate } from "@/utils/format";

export const metadata: Metadata = { title: "Privacy" };

const LINK = "font-medium text-foreground underline decoration-gold decoration-2 underline-offset-4";

export default async function PrivacySettingsPage() {
  const { consent, requests, nominee } = await authFetch<PrivacyOverview>("/api/v1/users/me/privacy");
  const open = new Set<PrivacyRequestType>(requests.filter((r) => r.status === "OPEN").map((r) => r.type));
  const waiting = <p className="text-sm text-muted">We are working on your request. Its answer will show under “Your requests”.</p>;

  return (
    <div className="space-y-6">
      {requests.length > 0 && (
        <Card title="Your requests">
          <ul className="divide-y divide-border">
            {requests.map((r) => (
              <li key={r.id} className="space-y-2 py-4 text-sm first:pt-0 last:pb-0">
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                  <span className="font-medium">{REQUEST_LABEL[r.type]}</span>
                  <StatusBadge tone={REQUEST_STATUS[r.status].tone}>{REQUEST_STATUS[r.status].label}</StatusBadge>
                  <span className="text-muted">
                    {formatDate(r.createdAt)}{r.status === "OPEN" && ` · answer due by ${formatDate(r.dueAt)}`}
                  </span>
                </div>
                {r.correction && (
                  <p className="text-muted">
                    {correctionRows(r.correction).filter((c) => c.value).map((c) => `${c.label}: ${c.value}`).join(" · ")}
                  </p>
                )}
                {r.channel && <p className="text-muted">Recorded by our staff after you asked {r.channel === "IN_PERSON" ? "" : "by "}{CHANNEL_LABEL[r.channel]}.</p>}
                {r.details && <p className="whitespace-pre-line text-muted wrap-anywhere">{r.details}</p>}
                {r.response && <p className="rounded-lg bg-background p-3 whitespace-pre-line wrap-anywhere">{r.response}</p>}
                {r.status === "OPEN" && r.type !== "CONSENT_WITHDRAWAL" && <CancelRequestForm requestId={r.id} />}
              </li>
            ))}
          </ul>
        </Card>
      )}

      <Card title="Download my data">
        <div className="space-y-4">
          <p className="text-sm text-muted">
            A file with the personal data we hold about you: your profile, verification, investments, payments, support
            messages and sign-ins. Identity and bank numbers show only their last four digits.
          </p>
          {/* A plain link: it downloads a file, so the router must not fetch it ahead of time. */}
          <a href="/settings/privacy/download" className={`${buttonBase} ${buttonVariants.secondary}`}>
            <Download aria-hidden="true" className="size-4" /> Download
          </a>
        </div>
      </Card>

      <Card title="Correct my details">
        <div className="space-y-4">
          <p className="text-sm text-muted">
            Change your phone and address on <Link href="/profile" className={LINK}>your profile</Link>. Your name, date of
            birth and nationality are fixed once saved, so tell us here if one is wrong. Fill in only what needs correcting.
          </p>
          {open.has("CORRECTION") ? waiting : <CorrectionForm />}
        </div>
      </Card>

      <Card title="Nominee">
        <div className="space-y-4">
          <p className="text-sm text-muted">
            Someone who may use these privacy rights for you if you die or cannot do it yourself. This does not make them
            an heir to your investments.
          </p>
          <NomineeForm key={nominee ? "set" : "none"} nominee={nominee} />
        </div>
      </Card>

      {consent.version !== null && (
        <Card title="My consent">
          <div className="space-y-4">
            <p className="text-sm text-muted">
              {consent.withdrawnAt
                ? `You withdrew your consent on ${formatDate(consent.withdrawnAt)}. You cannot make new investments. Agreements you already made carry on, and you can still withdraw your money.`
                : consent.agreed
                  ? `You agreed to our privacy notice on ${formatDate(consent.agreedAt)}. If you withdraw your consent, you cannot make new investments. Agreements you already made carry on, and we keep what the law makes us keep.`
                  : "You have not agreed to our current privacy notice."}{" "}
              <Link href="/privacy" target="_blank" className={LINK}>Read the privacy notice</Link>
            </p>
            <ConsentForm version={consent.version} agreed={consent.agreed} />
          </div>
        </Card>
      )}

      <Card title="Delete my data">
        <div className="space-y-4">
          <p className="text-sm text-muted">
            Ask us to close your account and delete your personal data. You will no longer be able to sign in. We cannot do it while you have running investments or money in your
            account, and the law makes us keep some records for a time. Our answer will say what is kept and why.
          </p>
          {open.has("DELETION") ? waiting : <DeletionForm />}
        </div>
      </Card>

      <Card title="Make a privacy complaint">
        {open.has("COMPLAINT") ? waiting : <ComplaintForm />}
      </Card>
    </div>
  );
}
