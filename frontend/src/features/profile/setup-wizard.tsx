"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { ArrowLeft, Check, Landmark, Lock, Mail, ShieldCheck, UserRound, type LucideIcon } from "lucide-react";
import type { OnboardingStep } from "@/lib/server/onboarding";
import { KeptPrivate } from "./kept-private";

/** What each step asks for, and why: shown above its form. */
const STEP_COPY: Record<OnboardingStep["key"], { title: string; why: string; icon: LucideIcon }> = {
  email: {
    title: "Confirm your email address",
    why: "We send your statements, payout updates and security alerts here.",
    icon: Mail,
  },
  personal: {
    title: "Tell us about yourself",
    why: "Your details go on your lease agreement and must match your identity documents.",
    icon: UserRound,
  },
  identity: {
    title: "Verify your identity",
    why: "Required before you invest: upload your Aadhaar, PAN and a photo of your signature.",
    icon: ShieldCheck,
  },
  bank: {
    title: "Add your bank account",
    why: "Your returns and withdrawals are paid into this account. It must be in your own name.",
    icon: Landmark,
  },
};

/**
 * Account setup as a focused wizard, in place of the profile banner and tabs until every step is done: the steps down
 * the left on wide screens (a progress bar above the step on smaller ones), and the open step beside them with what it
 * asks for and a way back. Its form's own button leads on to the next step. Done steps and the next one can be opened;
 * later ones wait until those before them are done.
 */
export function SetupWizard({ steps, children }: { steps: OnboardingStep[]; children: React.ReactNode }) {
  const pathname = usePathname();
  const nextIndex = steps.findIndex((step) => !step.done);
  // The step whose page is open; on any other profile page, the one to do next.
  const openIndex = steps.findIndex((step) => step.href === pathname);
  const shownIndex = openIndex >= 0 ? openIndex : Math.max(0, nextIndex);
  const shown = steps[shownIndex];
  if (!shown) return <>{children}</>;
  const previous = shownIndex > 0 ? steps[shownIndex - 1] : null;
  const doneCount = steps.filter((step) => step.done).length;
  const copy = STEP_COPY[shown.key];

  return (
    <div className="xl:grid xl:grid-cols-[15rem_minmax(0,1fr)] xl:gap-10">
      {/* ------------------------------------------------------------ steps (wide screens) */}
      <nav aria-label="Account setup" className="hidden xl:block">
        <div className="sticky top-6 space-y-6">
          <div className="space-y-2">
            <p className="text-xs font-medium tracking-[0.14em] text-muted uppercase">Account setup</p>
            <p className="text-sm text-muted">{doneCount} of {steps.length} steps done</p>
            <Progress done={doneCount} total={steps.length} />
          </div>
          <ol>
            {steps.map((step, index) => (
              <StepItem key={step.key} step={step} index={index} last={index === steps.length - 1}
                current={index === shownIndex} reachable={step.done || index === nextIndex} />
            ))}
          </ol>
          <KeptPrivate />
          <p className="border-t border-border pt-4 text-xs text-muted">
            Stuck on a step? <Link href="/support" className="font-medium text-gold-text hover:underline">Contact support</Link>
          </p>
        </div>
      </nav>

      {/* ------------------------------------------------------------ the open step */}
      <div className="min-w-0 space-y-6">
        <div className="space-y-2 xl:hidden">
          <div className="flex items-center justify-between gap-3 text-xs text-muted">
            <span className="font-medium tracking-[0.14em] uppercase">Account setup</span>
            <span>{doneCount} of {steps.length} done</span>
          </div>
          <Progress done={doneCount} total={steps.length} />
        </div>

        <header className="flex items-start gap-4">
          <span aria-hidden="true" className="hidden size-12 shrink-0 items-center justify-center rounded-2xl bg-gold/10 text-gold-text sm:flex">
            <copy.icon className="size-6" />
          </span>
          <div className="min-w-0 flex-1 space-y-1">
            <p className="text-sm font-medium text-gold-text">Step {shownIndex + 1} of {steps.length}</p>
            <h1 className="text-2xl font-semibold tracking-tight sm:text-3xl">{copy.title}</h1>
            <p className="text-sm text-muted">{copy.why}</p>
          </div>
        </header>

        {children}

        {previous && (
          <Link href={previous.href}
            className="inline-flex items-center gap-1.5 text-sm font-medium text-muted hover:text-foreground">
            <ArrowLeft aria-hidden="true" className="size-4" /> Back to {previous.label.toLowerCase()}
          </Link>
        )}

        {/* Under the step on smaller screens, where the steps column is hidden. */}
        <div className="xl:hidden"><KeptPrivate /></div>
      </div>
    </div>
  );
}

/** One bar segment per step, filled for those done. */
function Progress({ done, total }: { done: number; total: number }) {
  return (
    <div role="progressbar" aria-label="Account setup progress" aria-valuemin={0} aria-valuemax={total} aria-valuenow={done}
      className="flex gap-1.5">
      {Array.from({ length: total }, (_, i) => (
        <span key={i} className={`h-1.5 flex-1 rounded-full ${i < done ? "bg-gold" : "bg-border"}`} />
      ))}
    </div>
  );
}

function StepItem({ step, index, last, current, reachable }: {
  step: OnboardingStep;
  index: number;
  last: boolean;
  current: boolean;
  reachable: boolean;
}) {
  const marker = step.done
    ? "bg-gold text-on-gold"
    : current ? "border-2 border-gold bg-surface text-gold-text" : "border border-border bg-surface text-muted";
  const body = (
    <>
      <span aria-hidden="true"
        className={`relative z-10 flex size-8 shrink-0 items-center justify-center rounded-full text-sm font-semibold ${marker}`}>
        {step.done ? <Check className="size-4" /> : reachable ? index + 1 : <Lock className="size-3.5" />}
      </span>
      <span className="min-w-0 pt-1">
        <span className={`block text-sm ${current ? "font-semibold text-foreground" : "font-medium"}`}>{step.label}</span>
        <span className="block text-xs text-muted">{step.done ? "Done" : reachable ? "To do" : "Locked"}</span>
      </span>
    </>
  );
  return (
    <li className="relative pb-6 last:pb-0">
      {/* The line joining this step to the next, gold once this one is done. */}
      {!last && (
        <span aria-hidden="true" className={`absolute top-8 bottom-0 left-4 w-px -translate-x-1/2 ${step.done ? "bg-gold" : "bg-border"}`} />
      )}
      {reachable ? (
        <Link href={step.href} aria-current={current ? "step" : undefined}
          className={`group flex gap-3 ${current ? "" : "text-muted hover:text-foreground"}`}>
          {body}
          <span className="sr-only">{step.done ? "(done)" : "(to do)"}</span>
        </Link>
      ) : (
        <div className="flex gap-3 text-muted opacity-70" aria-disabled="true">{body}</div>
      )}
    </li>
  );
}
