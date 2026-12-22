import type { Metadata } from "next";
import Link from "next/link";
import { Card } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { LinkButton } from "@/components/ui/link-button";
import { Notice } from "@/components/ui/notice";
import { StatusBadge } from "@/components/ui/status-badge";
import { toneFor } from "@/components/ui/status-tones";
import { KycDocumentForm } from "@/features/profile/kyc-form";
import { authFetch } from "@/lib/server/auth/session";
import { getOnboarding, requireEmailVerified } from "@/lib/server/onboarding";
import { KeptPrivate } from "@/features/profile/kept-private";
import { getPrivacyNotice } from "@/lib/server/privacy-notice";
import type { KycSubmission, Profile } from "@/types/user";
import { formatAadhaar, hasAadhaarCard, kycNumbers, missingPersonalDetails, submittedDocuments } from "@/features/profile/kyc-labels";
import { COUNTRY_OPTIONS } from "@/lib/countries";
import { formatDateTime, formatDayMonthYear, humanize } from "@/utils/format";
import {
  ArrowRight, BadgeCheck, CalendarDays, CheckCircle2, Clock, CreditCard, FileCheck2, Fingerprint, Flag, Hourglass, IdCard, ImageUp, type LucideIcon,
  PenLine, UserRound, XCircle,
} from "lucide-react";

export const metadata: Metadata = { title: "Identity verification" };

export default async function VerificationPage({ searchParams }: PageProps<"/profile/verification">) {
  await requireEmailVerified();
  const fromPersonal = (await searchParams).step === "personal";
  // The backend answers 204 (no body) when nothing has been uploaded yet.
  const [submitted, profile, privacy] = await Promise.all([
    authFetch<KycSubmission | undefined>("/api/v1/users/me/kyc"),
    authFetch<Profile>("/api/v1/users/me"),
    getPrivacyNotice(),
  ]);
  const latest = submitted ?? null;
  // A draft holds whichever of Aadhaar, PAN and signature is uploaded so far; nothing is reviewed until all three are in.
  const draft = latest?.status === "DRAFT" ? latest : null;
  const reviewed = latest && latest.status !== "DRAFT" ? latest : null;
  // Until we decide, a wrong document can still be replaced; not in older submissions with a single identity document.
  const correctable = latest?.status === "PENDING" && !latest.documentType ? latest : null;
  const canUpload = !latest || latest.status === "REJECTED" || draft !== null;
  const hasSignature = Boolean(draft?.documents.some((d) => d.purpose === "KYC_SIGNATURE"));
  const hasAadhaar = hasAadhaarCard(draft);
  const stillNeeded = [
    !hasAadhaar && "Aadhaar",
    !draft?.panNumber && "PAN",
    !hasSignature && "signature",
  ].filter((item): item is string => Boolean(item));
  const missing = missingPersonalDetails(profile);
  const uploadedCount = 3 - stillNeeded.length;
  const reviewBadge = reviewed ? (
    <StatusBadge tone={toneFor(reviewed.status)}>{reviewed.status === "APPROVED" ? "Verified" : humanize(reviewed.status)}</StatusBadge>
  ) : null;
  const reviewStyle = reviewed ? STATUS_STYLE[reviewed.status === "APPROVED" || reviewed.status === "REJECTED" ? reviewed.status : "PENDING"] : null;

  // During account setup the page is a step of the setup wizard, which has the privacy note under its steps.
  const onboarding = await getOnboarding().catch(() => null);
  const inSetup = onboarding?.next != null;
  // The step after this one: open once all three documents are in (they are then sent for review).
  const steps = onboarding?.steps ?? [];
  const afterThis = steps[steps.findIndex((s) => s.key === "identity") + 1] ?? null;
  const identityDone = steps.some((s) => s.key === "identity" && s.done);

  // In account setup, the way on: at the bottom right of the last card on the page, as in a wizard. The cards come in
  // this order: the review, the correction of a document under review, then the upload.
  const nextIn: "review" | "correct" | "upload" = canUpload ? "upload" : correctable ? "correct" : "review";
  const nextStep = inSetup && afterThis ? (
    <div className="flex flex-wrap items-center justify-end gap-3 border-t border-border pt-5">
      {!identityDone && <p className="text-sm text-muted">Upload your Aadhaar, PAN and signature to continue.</p>}
      {identityDone ? (
        <LinkButton href={`${afterThis.href}?step=identity`}>Next step <ArrowRight aria-hidden="true" className="size-4" /></LinkButton>
      ) : (
        <Button disabled>Next step <ArrowRight aria-hidden="true" className="size-4" /></Button>
      )}
    </div>
  ) : null;

  return (
    <div className={inSetup ? "" : "grid gap-6 lg:grid-cols-3"}>
      <div className={inSetup ? "space-y-6" : "space-y-6 lg:col-span-2"}>
        {fromPersonal && canUpload && (
          <Notice tone="success">Personal details saved. Next, verify your identity with your Aadhaar, PAN and signature.</Notice>
        )}
        {reviewed && (
          <section aria-labelledby="kyc-status" className="overflow-hidden rounded-2xl border border-border bg-surface shadow-sm">
            <div className={`flex flex-wrap items-center gap-4 border-b p-5 sm:p-6 ${reviewStyle?.band}`}>
              {reviewStyle && (
                <span aria-hidden="true" className={`flex size-12 shrink-0 items-center justify-center rounded-2xl ${reviewStyle.tile}`}>
                  <reviewStyle.icon className="size-6" />
                </span>
              )}
              <div className="min-w-0 flex-1">
                <h2 id="kyc-status" className="text-lg font-semibold tracking-tight">
                  {reviewed.status === "APPROVED" ? "Your identity is verified" : reviewed.status === "REJECTED" ? "Not approved" : "Under review"}
                </h2>
                <p className="text-sm text-muted">
                  {reviewed.status === "PENDING" && "We are reviewing your Aadhaar, PAN and signature. This usually takes one to two business days."}
                  {reviewed.status === "APPROVED" && (reviewed.reviewedAt ? `Verified on ${formatDateTime(reviewed.reviewedAt)}.` : "You can invest and withdraw.")}
                  {reviewed.status === "REJECTED" && <>{reviewed.rejectionReason}. Please upload your documents again with the issue corrected.</>}
                </p>
                {/* On phones the badge sits under the text, which beside it would be squeezed into a narrow column. */}
                <div className="mt-2 sm:hidden">{reviewBadge}</div>
              </div>
              <div className="hidden sm:block">{reviewBadge}</div>
            </div>
            <dl className="grid gap-3 p-5 text-sm sm:grid-cols-2 sm:p-6">
              <Item icon={UserRound} label="Full name">{reviewed.legalFirstName} {reviewed.legalLastName}</Item>
              <Item icon={CalendarDays} label="Date of birth">{formatDayMonthYear(reviewed.dateOfBirth)}</Item>
              <Item icon={Flag} label="Nationality">
                {COUNTRY_OPTIONS.find((c) => c.value === reviewed.nationality)?.label ?? reviewed.nationality}
              </Item>
              {reviewed.aadhaarNumber || reviewed.panNumber ? (
                <>
                  <Item icon={Fingerprint} label="Aadhaar number">
                    <span className="font-mono text-base font-bold tracking-wide">
                      {reviewed.aadhaarNumber ? formatAadhaar(reviewed.aadhaarNumber) : "—"}
                    </span>
                  </Item>
                  <Item icon={CreditCard} label="PAN">
                    <span className="font-mono text-base font-bold tracking-wide">{reviewed.panNumber ?? "—"}</span>
                  </Item>
                </>
              ) : (
                <Item icon={IdCard} label="Identity document">{kycNumbers(reviewed)}</Item>
              )}
              <Item icon={FileCheck2} label="Documents submitted">
                {reviewed.documents.length > 0
                  ? submittedDocuments(reviewed.documents.map((d) => d.purpose))
                  : "—"}
              </Item>
              <Item icon={Clock} label="Submitted on">{formatDateTime(reviewed.submittedAt)}</Item>
              {reviewed.reviewedAt && (
                <Item icon={BadgeCheck} label={reviewed.status === "APPROVED" ? "Verified on" : "Reviewed on"}>{formatDateTime(reviewed.reviewedAt)}</Item>
              )}
            </dl>
            {nextStep && nextIn === "review" && <div className="px-5 pb-5 sm:px-6 sm:pb-6">{nextStep}</div>}
          </section>
        )}
        {correctable && (
          <Card title="Need to correct something?"
            description="You can replace a document until we finish checking it. If we had already started, we check it again with the new one.">
            <ol className="space-y-3">
              <DocumentSlot step={1} icon={Fingerprint} title="Aadhaar card" hint="Two images: the front and the back"
                uploaded={`Aadhaar ${formatAadhaar(correctable.aadhaarNumber)}`}>
                <KycDocumentForm document="AADHAAR" replacing underReview />
              </DocumentSlot>
              <DocumentSlot step={2} icon={CreditCard} title="PAN card" hint="Your PAN, e.g. ABCDE1234F, and the card"
                uploaded={`PAN ${correctable.panNumber}`}>
                <KycDocumentForm document="PAN" replacing underReview />
              </DocumentSlot>
              <DocumentSlot step={3} icon={PenLine} title="Signature" hint="Signed on plain white paper" uploaded="Signature image">
                <KycDocumentForm document="SIGNATURE" replacing underReview />
              </DocumentSlot>
            </ol>
            <p className="mt-4 text-xs text-muted">
              Name, date of birth or nationality wrong? Ask us to correct it from your{" "}
              <Link href="/profile" className="font-medium text-gold-text hover:underline">personal details</Link>.
            </p>
            {nextStep && nextIn === "correct" && <div className="mt-6">{nextStep}</div>}
          </Card>
        )}
        {canUpload && (
          <Card title={reviewed ? "Upload again" : inSetup ? "Your documents" : "Verify your identity"}
            description="Required by regulation before you can invest or withdraw. Upload your Aadhaar, PAN and signature together or one at a time: we review them once all three are in.">
            {missing.length > 0 ? (
              <div className="space-y-4">
                <Notice tone="warning">
                  First complete your personal details. Still needed: {missing.join(", ")}.
                </Notice>
                <LinkButton href="/profile">Complete personal details</LinkButton>
              </div>
            ) : (
              <div className="space-y-6">
                <div className="flex flex-wrap items-center gap-3 rounded-xl bg-background/60 p-3 ring-1 ring-border">
                  <span aria-hidden="true" className="flex size-9 shrink-0 items-center justify-center rounded-full bg-gold/10 text-xs font-semibold text-gold-text">
                    {(profile.firstName.charAt(0) + profile.lastName.charAt(0)).toUpperCase() || "?"}
                  </span>
                  <p className="min-w-0 flex-1 text-sm">
                    <span className="block font-medium">{profile.firstName} {profile.lastName}</span>
                    <span className="block text-xs text-muted">
                      Born {formatDayMonthYear(profile.dateOfBirth)} · Nationality {profile.nationality} · taken from your profile
                    </span>
                  </p>
                </div>

                <div className="space-y-2">
                  <div className="flex items-center justify-between gap-3 text-sm">
                    <span className="font-medium">{uploadedCount} of 3 uploaded</span>
                    <span className="text-xs text-muted">
                      {stillNeeded.length === 0 ? "Ready for review" : `Still needed: ${stillNeeded.join(", ")}`}
                    </span>
                  </div>
                  <div className="grid grid-cols-3 gap-1.5" aria-hidden="true">
                    {[0, 1, 2].map((i) => (
                      <span key={i} className={`h-1.5 rounded-full transition-colors ${i < uploadedCount ? "bg-gold" : "bg-border"}`} />
                    ))}
                  </div>
                </div>

                {privacy && (
                  <p className="text-xs text-muted">
                    We use these documents only to verify your identity, as our{" "}
                    <Link href="/privacy" target="_blank" className="font-medium text-foreground underline decoration-gold decoration-2 underline-offset-4">Privacy notice</Link>{" "}
                    explains. They are encrypted when stored.
                  </p>
                )}

                <ol className="space-y-3">
                  <DocumentSlot step={1} icon={Fingerprint} title="Aadhaar card" hint="Two images: the front and the back"
                    uploaded={hasAadhaar && draft ? `Aadhaar ${formatAadhaar(draft.aadhaarNumber)}` : null}>
                    <KycDocumentForm document="AADHAAR" replacing={hasAadhaar} />
                  </DocumentSlot>
                  <DocumentSlot step={2} icon={CreditCard} title="PAN card" hint="Your PAN, e.g. ABCDE1234F, and the card"
                    uploaded={draft?.panNumber ? `PAN ${draft.panNumber}` : null}>
                    <KycDocumentForm document="PAN" replacing={Boolean(draft?.panNumber)} />
                  </DocumentSlot>
                  <DocumentSlot step={3} icon={PenLine} title="Signature" hint="Signed on plain white paper"
                    uploaded={hasSignature ? "Signature image" : null}>
                    <KycDocumentForm document="SIGNATURE" replacing={hasSignature} />
                  </DocumentSlot>
                </ol>
              </div>
            )}
            {nextStep && nextIn === "upload" && <div className="mt-6">{nextStep}</div>}
          </Card>
        )}
      </div>
      {/* In account setup it sits under the steps instead. */}
      {!inSetup && (
        <aside className="space-y-4 lg:sticky lg:top-6 lg:self-start">
          <KeptPrivate />
        </aside>
      )}
    </div>
  );
}

const STATUS_STYLE: Record<"APPROVED" | "PENDING" | "REJECTED", { icon: LucideIcon; tile: string; band: string }> = {
  APPROVED: {
    icon: CheckCircle2,
    tile: "bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300",
    band: "border-emerald-200 bg-emerald-50/70 dark:border-emerald-500/20 dark:bg-emerald-500/[0.07]",
  },
  PENDING: {
    icon: Hourglass,
    tile: "bg-amber-100 text-amber-700 dark:bg-amber-500/15 dark:text-amber-300",
    band: "border-amber-200 bg-amber-50/70 dark:border-amber-500/20 dark:bg-amber-500/[0.07]",
  },
  REJECTED: {
    icon: XCircle,
    tile: "bg-rose-100 text-rose-700 dark:bg-rose-500/15 dark:text-rose-300",
    band: "border-rose-200 bg-rose-50/70 dark:border-rose-500/20 dark:bg-rose-500/[0.07]",
  },
};

/** One document: uploaded (and replaceable until we decide) or still to upload. */
function DocumentSlot({ step, icon: Icon, title, hint, uploaded, children }: {
  step: number;
  icon: LucideIcon;
  title: string;
  hint: string;
  uploaded: string | null;
  children: React.ReactNode;
}) {
  return (
    <li aria-label={title}
      className={`space-y-4 rounded-2xl border p-4 transition-colors sm:p-5 ${uploaded
        ? "border-emerald-200 bg-emerald-50/50 dark:border-emerald-500/25 dark:bg-emerald-500/[0.05]"
        : "border-border bg-surface hover:border-gold/40"}`}>
      <div className="flex items-center gap-3">
        <span aria-hidden="true" className={`relative flex size-11 shrink-0 items-center justify-center rounded-xl ${uploaded
          ? "bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300" : "bg-gold/10 text-gold-text"}`}>
          <Icon className="size-5" />
          <span className={`absolute -top-1.5 -right-1.5 flex size-5 items-center justify-center rounded-full text-[10px] font-bold ring-2 ring-surface ${uploaded
            ? "bg-emerald-600 text-white" : "bg-ink text-on-ink dark:bg-gold dark:text-on-gold"}`}>
            {uploaded ? <CheckCircle2 className="size-3" /> : step}
          </span>
        </span>
        <div className="min-w-0 flex-1">
          <h3 className="font-semibold">{title}</h3>
          {/* Wraps on phones, where one line would cut it off. */}
          <p className="text-xs text-muted sm:truncate">{uploaded ?? hint}</p>
        </div>
        <StatusBadge tone={uploaded ? "success" : "neutral"}>{uploaded ? "Uploaded" : "Needed"}</StatusBadge>
      </div>
      {uploaded ? (
        <details className="text-sm">
          <summary className="inline-flex cursor-pointer list-none items-center gap-1.5 rounded-lg border border-border bg-surface px-3 py-1.5 text-xs font-medium text-muted transition-colors hover:border-gold hover:text-gold-text">
            <ImageUp aria-hidden="true" className="size-3.5" /> Upload a different one
          </summary>
          <div className="mt-4">{children}</div>
        </details>
      ) : children}
    </li>
  );
}

function Item({ icon: Icon, label, children }: { icon: LucideIcon; label: string; children: React.ReactNode }) {
  return (
    <div className="flex min-w-0 gap-3 rounded-xl bg-background/60 p-3">
      <span aria-hidden="true" className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-surface text-gold-text shadow-sm">
        <Icon className="size-4" />
      </span>
      <div className="min-w-0">
        <dt className="text-xs text-muted">{label}</dt>
        <dd className="mt-0.5 font-medium break-words">{children}</dd>
      </div>
    </div>
  );
}
