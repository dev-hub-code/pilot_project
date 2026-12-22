import { ShieldCheck } from "lucide-react";

/** How identity documents are protected: beside the steps of account setup, and on the identity page after it. */
export function KeptPrivate() {
  return (
    <section className="relative isolate overflow-hidden rounded-2xl bg-ink p-5 text-on-ink shadow-lg shadow-ink/15 sm:p-6">
      <div aria-hidden="true" className="absolute -top-16 -right-16 -z-10 size-44 rounded-full bg-gold/30 blur-3xl" />
      <ShieldCheck aria-hidden="true" className="size-6 text-gold-on-ink" />
      <h2 className="mt-3 font-semibold">Kept private</h2>
      <p className="mt-1 text-sm text-on-ink/70">
        Your Aadhaar and PAN numbers, documents and signature are stored encrypted and only visible to our verification
        team. Every access is logged.
      </p>
    </section>
  );
}
