import type { Metadata } from "next";
import Link from "next/link";
import {
  ArrowUpRight, Briefcase, CircleCheck, Handshake, Headset, Landmark, LayoutGrid, type LucideIcon, Network, ShieldCheck, Sun, Target, Users,
} from "lucide-react";
import { PortPhoto } from "@/components/brand/port-photo";
import { authFetch, requireStaff } from "@/lib/server/auth/session";
import { shortcutsFor } from "@/features/admin/home-shortcuts";
import { roleName } from "@/features/admin/role-labels";
import { myBranches } from "@/lib/server/my-branches";
import type { DashboardSection, DashboardTask } from "@/types/admin-portal";
import type { Profile } from "@/types/user";
import { formatMoney } from "@/utils/money";

export const metadata: Metadata = { title: "Dashboard" };

/** Each dashboard section's icon, by the key the API sends; anything new falls back to a grid. */
const SECTION_ICON: Record<string, LucideIcon> = {
  today: Sun,
  platform: LayoutGrid,
  investors: Users,
  investments: Briefcase,
  finance: Landmark,
  compliance: ShieldCheck,
  support: Headset,
  sales: Target,
  partners: Network,
};

/** Sections follow the viewer's permissions: the API sends only what they may see. */
export default async function AdminDashboardPage() {
  const session = await requireStaff();
  const [tasks, sections, me, place] = await Promise.all([
    authFetch<DashboardTask[]>("/api/v1/admin/dashboard/tasks"),
    authFetch<DashboardSection[]>("/api/v1/admin/dashboard"),
    // Only for the greeting.
    authFetch<Profile>("/api/v1/users/me").catch(() => null),
    myBranches(),
  ]);
  const shortcuts = shortcutsFor(session.permissions);
  const today = new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", timeZone: "Asia/Kolkata" });
  const waiting = tasks.reduce((sum, t) => sum + t.count, 0);
  const mine = tasks.reduce((sum, t) => sum + t.mine, 0);

  return (
    <div className="space-y-10">
      {/* ------------------------------------------------------------------ banner */}
      <section aria-labelledby="admin-title" className="relative isolate overflow-hidden rounded-3xl bg-ink text-on-ink shadow-xl shadow-ink/20">
        <PortPhoto name="terminal-above" alt="" eager sizes="(min-width: 1280px) 1216px, 100vw"
          className="absolute inset-0 -z-20 size-full object-cover saturate-[0.8]" />
        <div aria-hidden="true" className="absolute inset-0 -z-10 bg-[linear-gradient(100deg,var(--ink)_0%,rgb(11_42_85/0.92)_50%,rgb(11_42_85/0.6)_100%)]" />
        <div aria-hidden="true" className="absolute -top-24 -right-24 -z-10 size-72 rounded-full bg-gold/30 blur-3xl" />
        <div className="flex flex-wrap items-end justify-between gap-6 p-6 sm:p-8 lg:p-10">
          <div className="space-y-3">
            <p className="text-xs font-medium tracking-[0.14em] text-on-ink/60 uppercase">{today}</p>
            <h1 id="admin-title" className="text-3xl font-semibold tracking-tight sm:text-4xl">
              {me?.firstName ? <>Welcome back, <span className="text-gold-on-ink">{me.firstName}</span></> : "Dashboard"}
            </h1>
            <p className="flex flex-wrap items-center gap-2 text-sm text-on-ink/75">
              Signed in as
              {session.roles.map((role) => (
                <span key={role} className="rounded-full border border-on-ink/20 bg-on-ink/10 px-2.5 py-0.5 text-xs font-medium text-on-ink backdrop-blur-md">
                  {roleName(role)}
                </span>
              ))}
              {!place.headOffice && (place.branches.length > 0
                ? <span>at {place.branches.map((b) => b.name).join(", ")}. You see only {place.branches.length === 1 ? "this branch" : "these branches"}.</span>
                : <span>You are not at a branch yet, so there is nothing to see. Ask Head Office to assign you one.</span>)}
            </p>
          </div>
          {tasks.length > 0 && (
            <dl className="grid grid-cols-2 gap-3">
              <div className="rounded-2xl border border-on-ink/15 bg-on-ink/[0.08] px-5 py-3 backdrop-blur-md">
                <dt className="text-xs text-on-ink/60">Waiting</dt>
                <dd className="font-display text-2xl font-semibold tabular-nums">{waiting.toLocaleString("en-IN")}</dd>
              </div>
              <div className="rounded-2xl border border-on-ink/15 bg-on-ink/[0.08] px-5 py-3 backdrop-blur-md">
                <dt className="text-xs text-on-ink/60">Yours</dt>
                <dd className="font-display text-2xl font-semibold tabular-nums">{mine.toLocaleString("en-IN")}</dd>
              </div>
            </dl>
          )}
        </div>
      </section>

      {shortcuts.length > 0 && (
        <nav aria-label="Shortcuts" className="flex flex-wrap gap-2">
          {shortcuts.map((s) => (
            <Link key={s.href} href={s.href}
              className="inline-flex min-h-10 items-center rounded-xl border border-border bg-surface px-4 text-sm font-medium shadow-sm transition-colors hover:border-gold hover:text-gold-text">{s.label}</Link>
          ))}
        </nav>
      )}

      <section aria-labelledby="attention-title" className="space-y-4">
        <h2 id="attention-title" className="text-lg font-semibold tracking-tight">Needs your attention</h2>
        {tasks.length === 0 ? (
          <p className="flex items-center gap-3 rounded-2xl border border-border bg-surface p-5 text-sm text-muted">
            <CircleCheck aria-hidden="true" className="size-5 shrink-0 text-emerald-600 dark:text-emerald-400" /> Nothing is waiting for you.
          </p>
        ) : (
          <ul className="divide-y divide-border overflow-hidden rounded-2xl border border-border bg-surface shadow-sm">
            {tasks.map((task) => (
              <li key={task.key}>
                <Link href={task.href} className="group flex items-center gap-4 px-5 py-4 transition-colors hover:bg-background">
                  <span className={`min-w-10 rounded-lg px-2 py-1 text-center font-display text-lg font-semibold tabular-nums ${task.urgent
                    ? "bg-rose-500/10 text-rose-700 dark:text-rose-400" : "bg-gold/10 text-gold-text"}`}>
                    {task.count.toLocaleString("en-IN")}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block font-medium">{task.label}</span>
                    {task.mine > 0 && <span className="block text-xs text-muted">{task.mine === task.count ? "All yours" : `${task.mine} of them yours`}</span>}
                  </span>
                  <ArrowUpRight aria-hidden="true" className="size-4 shrink-0 text-muted group-hover:text-gold-text" />
                </Link>
              </li>
            ))}
          </ul>
        )}
      </section>

      {sections.map((section) => {
        const Icon = SECTION_ICON[section.key] ?? Handshake;
        return (
          <section key={section.key} aria-labelledby={`section-${section.key}`} className="space-y-4">
            <h2 id={`section-${section.key}`} className="flex items-center gap-3 text-lg font-semibold tracking-tight">
              <span aria-hidden="true" className="flex size-9 items-center justify-center rounded-xl bg-ink text-on-ink shadow-sm dark:bg-gold dark:text-on-gold">
                <Icon className="size-[18px]" />
              </span>
              {section.title}
              <span aria-hidden="true" className="h-px flex-1 bg-gradient-to-r from-border to-transparent" />
            </h2>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              {section.metrics.map((metric) => {
                const zero = metric.amount ? Number(metric.amount.amount) === 0 : metric.value === 0;
                return (
                  <Link key={metric.label} href={metric.href}
                    className="group relative overflow-hidden rounded-2xl border border-border bg-surface p-5 shadow-sm transition duration-300 hover:-translate-y-0.5 hover:border-gold/40 hover:shadow-lg hover:shadow-gold/10">
                    <span aria-hidden="true" className="absolute inset-x-0 top-0 h-0.5 origin-left scale-x-0 bg-gold transition-transform duration-500 group-hover:scale-x-100" />
                    <div className="flex items-start justify-between gap-3">
                      <p className="text-sm text-muted">{metric.label}</p>
                      <ArrowUpRight aria-hidden="true" className="size-4 shrink-0 text-muted transition duration-300 group-hover:translate-x-0.5 group-hover:-translate-y-0.5 group-hover:text-gold-text" />
                    </div>
                    <p className={`mt-3 font-display font-semibold tracking-tight tabular-nums ${metric.amount ? "text-2xl" : "text-3xl"} ${zero ? "text-muted" : ""}`}>
                      {metric.amount ? formatMoney(metric.amount) : metric.value.toLocaleString("en-IN")}
                    </p>
                  </Link>
                );
              })}
            </div>
          </section>
        );
      })}
    </div>
  );
}
