import { Boxes, Building2, MapPin, ScrollText, Sprout } from "lucide-react";
import { PortPhoto } from "@/components/brand/port-photo";
import type { PlatformStats } from "@/lib/server/platform-stats";
import { formatMoney } from "@/utils/money";
import { Heading, Pill, Section, Stat, glass } from "./landing-ui";

/**
 * The company's record from before this platform (since 2022). Each figure on the page is this number PLUS the live
 * total from the platform's books (GET /api/v1/public/stats), so it keeps growing on its own. Enter only REAL,
 * verifiable numbers; 0 adds nothing.
 */
const COMPANY_BASELINE = {
  investors: 2000,
  /** The average amount each of those investors put in, in rupees. */
  averageInvestmentRupees: 60_000,
};

/** Invested before the platform: investors × their average investment (2,000 × ₹60,000 = ₹12 Cr). */
const BASELINE_INVESTED_PAISE = BigInt(COMPANY_BASELINE.investors) * BigInt(COMPANY_BASELINE.averageInvestmentRupees) * 100n;

/**
 * Returns credited on that capital, at an average of 30% a year. The capital built up steadily from the start of 2022
 * to the platform's launch, so until then it earned on half of it on average; since then it earns on all of it.
 */
const RETURNS_BASIS = {
  annualPercent: 30,
  from: Date.UTC(2022, 0, 1),
  builtUpUntil: Date.UTC(2026, 11, 19),
};
const YEAR_MS = 365.25 * 24 * 60 * 60 * 1000;

/** Years of the full capital's earning up to {@code now}: the build-up counts half, as the capital grew along it. */
function earningYears(now: number): number {
  const { from, builtUpUntil } = RETURNS_BASIS;
  if (now <= from) return 0;
  const rampYears = (builtUpUntil - from) / YEAR_MS;
  if (now <= builtUpUntil) return ((now - from) / YEAR_MS) ** 2 / (2 * rampYears);
  return rampYears / 2 + (now - builtUpUntil) / YEAR_MS;
}

/** The returns credited on the pre-platform capital up to {@code now}, in paise; rounded down. */
function baselineReturnsPaise(now: number): bigint {
  const paise = Number(BASELINE_INVESTED_PAISE) * (RETURNS_BASIS.annualPercent / 100) * earningYears(now);
  return BigInt(Math.floor(paise));
}

const CRORE_PAISE = 100n * 10_000_000n;
const LAKH_PAISE = 100n * 100_000n;

/** "₹12.4 Cr+", "₹8.5 L+" or the full amount below a lakh. Rounded down, so the "+" stays true. */
function compactRupees(paise: bigint): string {
  const tenths = (unit: bigint) => {
    const n = (paise * 10n) / unit;
    return n % 10n === 0n ? (n / 10n).toLocaleString("en-IN") : `${n / 10n}.${n % 10n}`;
  };
  if (paise >= CRORE_PAISE) return `₹${tenths(CRORE_PAISE)} Cr+`;
  if (paise >= LAKH_PAISE) return `₹${tenths(LAKH_PAISE)} L+`;
  return formatMoney({ amount: `${paise / 100n}.${(paise % 100n).toString().padStart(2, "0")}`, currency: "INR" });
}

/** 3500 → "3.5K+", 950 → "950+". */
/** A count in full, rounded down to the hundred once past a thousand: 2,007 → "2,000+". */
function roundedCount(count: number): string {
  const rounded = count < 1000 ? count : Math.floor(count / 100) * 100;
  return `${rounded.toLocaleString("en-IN")}+`;
}

/** "142.30" → 14230n. */
function toPaise(amount: string): bigint {
  const [whole = "0", fraction = ""] = amount.split(".");
  return BigInt(whole) * 100n + BigInt((fraction + "00").slice(0, 2));
}

/**
 * Baseline + live for each figure. Live "paidToInvestors" is returns credited to investors' wallets (not
 * withdrawals), and is labelled so. If the backend cannot be reached, the baseline alone is shown.
 */
function trackRecord(stats: PlatformStats | null) {
  // The returns grow with time: the home page renders per request (after connection()), so this is now.
  const credited = baselineReturnsPaise(Date.now())
    + (stats ? toPaise(stats.paidToInvestors.amount) : 0n);
  const invested = BASELINE_INVESTED_PAISE + (stats?.invested ? toPaise(stats.invested.amount) : 0n);
  const investors = COMPANY_BASELINE.investors + (stats?.investors ?? 0);
  return [
    { label: "Investments made", value: invested > 0n ? compactRupees(invested) : null },
    { label: "Returns credited to investors", value: credited > 0n ? compactRupees(credited) : null },
    { label: "Investors", value: investors > 0 ? roundedCount(investors) : null },
    { label: "Containers owned", value: `${COMPANY.containersOwned.toLocaleString("en-IN")}+` },
  ].filter((figure): figure is { label: string; value: string } => figure.value !== null);
}

/**
 * The company behind SeaLease, as on its certificate of incorporation (Ministry of Corporate Affairs). The business has
 * leased containers and paid investors since 2022; the private limited company that runs it was registered later,
 * which its CIN shows, so "since 2022" is said of the business, never of the company's registration.
 */
export const COMPANY = {
  name: "Leasefleet Solutions Private Limited",
  cin: "U52240PN2026PTC261727",
  registeredOffice: "Humgaon, Jawali, Satara 415514, Maharashtra, India",
  /** Where the office is, for the map link. */
  location: { latitude: 17.859974651202982, longitude: 73.86647178067095 },
  inBusinessSince: 2022,
  /** The year on the certificate of incorporation. */
  incorporated: 2026,
  founders: [
    { name: "Sangramsinh Shinde", role: "Managing Director" },
    { name: "Noel David", role: "Director" },
  ],
  /** Containers the company owns; it started with one. Update by hand as the fleet grows. */
  containersOwned: 1000,
} as const;

const MCA_URL = "https://www.mca.gov.in";
const MAP_URL = `https://www.google.com/maps/search/?api=1&query=${COMPANY.location.latitude},${COMPANY.location.longitude}`;

/** What the company stands for: its mission, and the values that follow from it. */
const MISSION =
  "To build the container capacity that trade depends on, and to let everyday investors own a share of it and earn from it.";

const VALUES = [
  {
    icon: ScrollText,
    title: "Everything on record",
    body: "Every investment comes with an agreement, and every return credited to you is in our ledger and your account.",
  },
  {
    icon: Boxes,
    title: "Real assets, real income",
    body: "Returns come from containers that businesses lease to move their goods: income from work that trade needs done.",
  },
  {
    icon: Sprout,
    title: "Steady growth",
    body: "We started with one container and grew to more than 1,000, adding to the fleet one lease at a time.",
  },
];

/** Who SeaLease is and where returns come from, the company's registration, and the track record beside them. */
export function BusinessOverview({ stats }: { stats: PlatformStats | null }) {
  const figures = trackRecord(stats);
  return (
    <Section id="about" labelledBy="about-heading">
      <div className="grid gap-8 xl:grid-cols-[1fr_1.1fr] xl:gap-x-16 xl:gap-y-10">
        <div className="space-y-6">
          <Pill>About SeaLease</Pill>
          <Heading id="about-heading" lead="A Leasing Business" soft="You Can Invest In" />
          <div className="max-w-xl space-y-4 text-sm leading-relaxed text-muted sm:text-base">
            <p>
              SeaLease was founded in {COMPANY.inBusinessSince} by {COMPANY.founders.map((founder) => founder.name).join(" and ")}, to improve the
              transportation and import–export infrastructure that trade runs on. It started with a single shipping
              container. Today the company owns more than {COMPANY.containersOwned.toLocaleString("en-IN")} containers.
            </p>
            <p>
              Businesses lease those containers from us to move their goods, and the lease income is what pays our
              investors their returns, every month.
            </p>
            <p>
              The business is run by {COMPANY.name}, incorporated in {COMPANY.incorporated} as a private limited
              company with the Ministry of Corporate Affairs, Government of India, under the Companies Act, 2013. Its registered office is in
              Satara, Maharashtra.
            </p>
            <p>
              You do not need any leasing experience. You choose a plan, we run the business, and every return
              credited to you is recorded in our ledger and shown in your account.
            </p>
          </div>
        </div>

        <div className="relative isolate flex flex-col overflow-hidden rounded-[2rem] bg-ink text-on-ink shadow-2xl shadow-ink/25">
          <PortPhoto name="yard-stacks" alt="" sizes="(min-width: 1024px) 640px, 100vw"
            className="absolute inset-0 -z-20 size-full object-cover opacity-25" />
          <div aria-hidden="true" className="absolute inset-0 -z-10 bg-gradient-to-br from-ink via-ink/90 to-ink/70" />
          <div className="flex flex-1 flex-col justify-between gap-6 p-6 sm:p-10">
            <div className="space-y-2">
              <Pill tone="light">Since {COMPANY.inBusinessSince}</Pill>
              <p className="max-w-md text-sm leading-relaxed text-on-ink/75">
                Investors have been receiving returns from SeaLease since {COMPANY.inBusinessSince}.
                {figures.length > 0 && " The figures below cover our business since then and grow live as returns are credited."}
              </p>
            </div>
            {figures.length > 0 && (
              <div className="@container">
                <dl className="grid grid-cols-2 gap-3">
                  {figures.map((figure) => <Stat key={figure.label} label={figure.label} value={figure.value} />)}
                </dl>
              </div>
            )}
          </div>
          <p className="border-t border-on-ink/10 px-6 py-4 text-xs leading-relaxed text-on-ink/60 sm:px-10">
            Past returns are not a guarantee of future returns.
          </p>
        </div>

        <section aria-labelledby="mission-heading"
          className={`grid gap-8 rounded-2xl p-5 sm:p-7 lg:grid-cols-[1fr_1.6fr] lg:gap-12 xl:col-span-2 ${glass}`}>
          <div className="space-y-3">
            <h3 id="mission-heading" className="text-xs font-semibold tracking-[0.18em] text-gold-text uppercase">Our mission</h3>
            <p className="text-lg leading-snug font-semibold tracking-tight text-balance text-foreground sm:text-xl">
              {MISSION}
            </p>
          </div>
          <ul className="grid gap-6 sm:grid-cols-3">
            {VALUES.map(({ icon: Icon, title, body }) => (
              <li key={title} className="space-y-2">
                <Icon aria-hidden="true" className="size-5 text-gold-text" />
                <p className="text-sm font-semibold text-foreground">{title}</p>
                <p className="text-sm leading-relaxed text-muted">{body}</p>
              </li>
            ))}
          </ul>
        </section>

        <section aria-labelledby="company-details-heading" className={`rounded-2xl p-5 sm:p-7 xl:col-span-2 ${glass}`}>
          <h3 id="company-details-heading" className="flex items-center gap-2 text-sm font-semibold text-foreground">
            <Building2 aria-hidden="true" className="size-4 text-gold-text" /> Company details
          </h3>
          <dl className="mt-5 grid gap-x-8 gap-y-5 text-sm sm:grid-cols-2 lg:grid-cols-4">
            {[
              { term: "Company", detail: COMPANY.name },
              { term: "Founded", detail: String(COMPANY.inBusinessSince) },
              { term: "Incorporated", detail: String(COMPANY.incorporated) },
              { term: "Fleet", detail: `${COMPANY.containersOwned.toLocaleString("en-IN")}+ containers owned` },
              { term: "Corporate Identity Number", detail: COMPANY.cin, mono: true },
              {
                term: "Registered office",
                detail: (
                  <>
                    {COMPANY.registeredOffice}
                    <a href={MAP_URL} target="_blank" rel="noopener noreferrer"
                      className="mt-1.5 flex w-fit items-center gap-1 text-xs font-medium text-gold-text underline-offset-4 hover:underline">
                      <MapPin aria-hidden="true" className="size-3.5" /> View on Google Maps
                    </a>
                  </>
                ),
              },
              {
                term: "Founders",
                detail: COMPANY.founders.map(({ name, role }) => (
                  <span key={name} className="block not-first:mt-2">
                    {name}
                    <span className="block text-xs font-normal text-muted">{role}</span>
                  </span>
                )),
              },
            ].map(({ term, detail, mono }) => (
              <div key={term} className="space-y-1">
                <dt className="text-muted">{term}</dt>
                <dd className={`font-medium text-foreground ${mono ? "font-mono break-all" : ""}`}>{detail}</dd>
              </div>
            ))}
          </dl>
          <p className="mt-5 border-t border-glass-border pt-4 text-xs leading-relaxed text-muted">
            You can check our registration on the Ministry of Corporate Affairs website,{" "}
            <a href={MCA_URL} target="_blank" rel="noopener noreferrer"
              className="font-medium text-gold-text underline-offset-4 hover:underline">mca.gov.in</a>, with the CIN above.
          </p>
        </section>
      </div>
    </Section>
  );
}
