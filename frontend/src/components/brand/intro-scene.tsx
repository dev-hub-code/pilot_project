/** The scene of the logo intro (logo-intro.tsx). Its sky, cloud and sea colours are set on .intro in globals.css. */

type Puff = readonly [x: number, y: number, r: number];

const round = (n: number) => Math.round(n * 10) / 10;

/** One path of filled circles. */
function circles(puffs: readonly Puff[]) {
  return puffs.map(([x, y, r]) => `M${round(x - r)} ${round(y)}a${round(r)} ${round(r)} 0 1 1 ${round(2 * r)} 0a${round(r)} ${round(r)} 0 1 1 ${round(-2 * r)} 0z`).join("");
}

/** Smaller puffs around the top of each big one, for a billowing outline. Fixed sizes, so every render is the same. */
function billow(puffs: readonly Puff[]): Puff[] {
  return puffs.flatMap(([x, y, r], i) => [
    [x, y, r] as Puff,
    ...[0, 1, 2, 3, 4, 5].map((n): Puff => {
      const angle = Math.PI * (1.02 + n * 0.19 + (i % 3) * 0.03);
      return [x + Math.cos(angle) * r * 0.86, y + Math.sin(angle) * r * 0.86, r * (0.26 + ((i * 5 + n * 7) % 5) * 0.045)];
    }),
  ]);
}

/** The clouds from the farthest to the nearest, each a heap of puffs in the 100 x 100 view box. */
const CLOUDS = [
  // The tall one behind the ship, its crown and then its shoulders.
  [[69, 29, 4.5], [65, 33, 5], [73, 34, 5.5]],
  [[62, 40, 5.5], [69, 40, 6.5], [77, 42, 6], [57, 47, 5]],
  // A second one to the left, and the bank along the horizon.
  [[14, 46, 4], [19, 49, 5], [9, 51, 5], [84, 50, 6.5], [92, 47, 5.5], [98, 51, 6]],
  [[2, 59, 6], [12, 59, 6.5], [23, 58, 5.5], [33, 60, 5], [43, 60, 5.5], [53, 57, 6.5], [63, 55, 7.5], [74, 55, 8], [86, 58, 7], [97, 58, 7]],
].map((heap) => billow(heap as unknown as Puff[]));

/** Light falls from the sun, low on the right: each lighter tone covers a smaller part of every puff, nearer the light. */
const TONES = [
  { fill: "var(--cloud-shade)", shift: 0, size: 1 },
  { fill: "var(--cloud-mid)", shift: 0.1, size: 0.88 },
  { fill: "var(--cloud)", shift: 0.2, size: 0.7 },
  { fill: "var(--cloud-lit)", shift: 0.36, size: 0.46 },
];

/** Where the sun stands, in the 100 x 100 view box: between the tall cloud and the ship's bow, also on upright screens. */
const SUN = { x: 66, y: 52 };

/** A ship-to-shore crane on the horizon: legs, a raised or lowered boom, and stays. */
function crane(x: number, size: number, raised: boolean) {
  const boom = raised ? "l3.2 -5.2" : "h6.2";
  return `M${x} 64.5v${-7 * size}m${2.2 * size} ${7 * size}v${-7 * size}M${x - 2.4 * size} ${64.5 - 5 * size}h${4.6 * size}${boom}M${x + 1.1 * size} ${64.5 - 5 * size}v${-3.4 * size}l${-3.3 * size} ${3.4 * size}m${3.3 * size} ${-3.4 * size}l${raised ? 2.6 : 4.4 * size} ${raised ? -0.6 : 3.4 * size}`;
}

export function Clouds() {
  return (
    <>
      {/* The sun and its glow, behind the clouds. */}
      <radialGradient id="intro-glow">
        <stop stopColor="var(--sun)" stopOpacity="0.95" />
        <stop offset="0.14" stopColor="var(--sun)" stopOpacity="0.6" />
        <stop offset="0.45" stopColor="var(--sun)" stopOpacity="0.2" />
        <stop offset="0.75" stopColor="var(--sun)" stopOpacity="0.05" />
        <stop offset="1" stopColor="var(--sun)" stopOpacity="0" />
      </radialGradient>
      <circle cx={SUN.x} cy={SUN.y} r="36" fill="url(#intro-glow)" />
      {CLOUDS.map((heap, i) => TONES.map((tone) => (
        <path key={`${i}${tone.fill}`} fill={tone.fill}
          d={circles(heap.map(([x, y, r]) => [x + r * tone.shift * 0.8, y - r * tone.shift, r * tone.size]))} />
      )))}
      {/* Haze over the foot of the clouds, so they rise out of the horizon. */}
      <linearGradient id="intro-haze" x1="0" y1="48" x2="0" y2="64" gradientUnits="userSpaceOnUse">
        <stop stopColor="var(--sky-low)" stopOpacity="0" />
        <stop offset="1" stopColor="var(--sky-low)" stopOpacity="0.85" />
      </linearGradient>
      <rect x="-5" y="48" width="110" height="57" fill="url(#intro-haze)" />
      {/* A port far off in the haze. */}
      <g className="fill-ink stroke-ink" opacity="0.3">
        <path stroke="none" d="M-5 66V63.4H4V62.4H9V63.2H17V62H22V63.4H31V66zM69 66V63H74V61.8H79V63.2H88V62.2H93V63.2H105V66z" />
        <path fill="none" strokeWidth="0.35" d={crane(6, 1, true) + crane(14, 0.9, false) + crane(76, 1, false) + crane(84, 1.15, true) + crane(93, 0.95, false)} />
      </g>
      {/* The sun's warmth over everything near it. */}
      <circle cx={SUN.x} cy={SUN.y + 6} r="24" fill="url(#intro-glow)" opacity="0.35" />
      <path stroke="var(--cloud)" strokeWidth="0.25" strokeLinecap="round" fill="none"
        d="M36 33q1-.9 1.7 0q.7-.9 1.7 0M42 30q.8-.7 1.3 0q.5-.7 1.3 0M33 37.5q.7-.6 1.1 0q.4-.6 1.1 0" />
    </>
  );
}

/** Short flecks of sunlight on the water under the sun, wider and sparser towards the viewer. */
export const GLITTER = Array.from({ length: 22 }, (_, i) => {
  const y = 56.2 + i * 1.4 + (i * i) / 18;
  const width = 1.6 + ((i * 7) % 5) * 0.8 + i * 0.16;
  return [0, 1, 2].slice(i % 2).map((n) => {
    const x = 54 + (((i * 13 + n * 29) % 21) / 10 - 1) * (4 + i * 0.6);
    return `M${round(x - width / 2)} ${round(y + n * 0.45)}h${round(width)}`;
  }).join("");
}).join("");

/** The ship's shadow on the water, and foam at the bow, along the side and in the wake. */
export function Wake() {
  return (
    <>
      <linearGradient id="intro-shadow" x1="0" y1="55" x2="0" y2="72" gradientUnits="userSpaceOnUse">
        <stop stopColor="var(--ink)" stopOpacity="0.5" />
        <stop offset="1" stopColor="var(--ink)" stopOpacity="0" />
      </linearGradient>
      <path fill="url(#intro-shadow)" d="M-41 54.6H85Q82 58 84 60.5Q79 63 80 66Q74 69 74 72H-33Q-34 69 -38 66Q-36 63 -40 60.5Q-39 57 -41 54.6z" />
      <path fill="var(--cloud)" fillOpacity="0.7"
        d="M92 55.5C88 55 86 53 83 51.8C82 53.8 78 54.7 70 55C74 55.9 86 56.2 92 55.5zM-40 54.8C-50 53.6 -58 54.4 -70 55.3C-58 56 -48 56 -40 54.8zM0 55.3h30v0.5h-30zM42 56.3h16v0.5h-16zM-30 56.3h18v0.5h-18z" />
    </>
  );
}

/** A line of waves in the mark's coordinates, wider than any screen. One wave is 12 wide: .intro-sea moves by whole waves. */
const waves = (y: number, height: number) => `M-150 ${y}${`q3 ${-height} 6 0t6 0`.repeat(30)}`;

export function Sea() {
  return (
    <>
      <linearGradient id="intro-deep" x1="0" y1="54" x2="0" y2="125" gradientUnits="userSpaceOnUse">
        <stop stopColor="var(--sea-top)" />
        <stop offset="1" stopColor="var(--sea-deep)" />
      </linearGradient>
      <path fill="url(#intro-deep)" d={`${waves(54, 1.3)}V200H-150z`} />
      <g fill="none" stroke="var(--cloud-lit)" strokeLinecap="round">
        <path strokeWidth="0.35" strokeOpacity="0.5" strokeDasharray="9 15" d={waves(60, 1.2)} />
        <path strokeWidth="0.45" strokeOpacity="0.35" strokeDasharray="14 22" d={waves(67, 1.5)} />
        <path strokeWidth="0.55" strokeOpacity="0.25" strokeDasharray="20 28" d={waves(77, 1.8)} />
      </g>
    </>
  );
}

const HULL = "M-46 37H75L77 32.5H90C86.5 40 83.5 47 82.5 54L84 60H-38C-42 56 -44.5 50 -45 45z";

const PAINTS = ["var(--gold)", "var(--brass)", "var(--gold-on-ink)", "var(--chart-3)", "var(--on-ink)", "var(--chart-2)"];
const BOX = { length: 11, height: 3 };
const DECK = 37;

/** One bay of containers stacked on the deck, from its left end x; the bay number varies the paints. */
function Bay({ bay, x, tiers }: { bay: number; x: number; tiers: number }) {
  const paint = (tier: number) => PAINTS[(bay * 7 + tier * tier + tier * 2) % PAINTS.length];
  const top = DECK - tiers * BOX.height;
  return (
    <>
      {/* Dark behind everything: the side faces are see-through tones of their paint. */}
      <path className="fill-ink" d={`M${x} ${top}l1.6 -1h${BOX.length}V${DECK - 1}l-1.6 1h${-BOX.length}z`} />
      {Array.from({ length: tiers }, (_, tier) => {
        const y = DECK - (tier + 1) * BOX.height;
        return (
          <g key={tier} fill={paint(tier)}>
            <path fillOpacity="0.6" d={`M${x + BOX.length} ${y}l1.6 -1v${BOX.height}l-1.6 1z`} />
            <rect x={x} y={y + 0.12} width={BOX.length} height={BOX.height - 0.24} />
          </g>
        );
      })}
      <path fill={paint(tiers - 1)} fillOpacity="0.7" d={`M${x} ${top}l1.6 -1h${BOX.length}l-1.6 1z`} />
      <rect x={x} y={top} width={BOX.length} height={DECK - top} fill="url(#intro-ribs)" />
    </>
  );
}

/** The mark's blocks, bottom to top: the upper left corner of each front face (as in logo.tsx). */
const BLOCKS = [[2, 29], [5, 20.5], [8, 12]] as const;

/** Each block's outline, solid: laid under the mark, whose lighter faces are see-through. */
export function BlockOutlines() {
  return BLOCKS.map(([x, y]) => <path key={y} className="fill-ink" d={`M${x} ${y}l5.5 -3.5h24v8l-5.5 3.5h-24z`} />);
}

/** The crane's frame and cables over each block, reaching up out of sight. */
export function Cables() {
  return BLOCKS.map(([x, y]) => (
    <g key={y}>
      <path fill="none" strokeWidth="0.35" className="stroke-ink" d={`M${x + 5} ${y - 4}L${x + 15} ${y - 10}L${x + 25} ${y - 4}M${x + 15} ${y - 10}V-190`} />
      <path fill="var(--brass)" d={`M${x + 1.5} ${y - 3.2}h27v1.4h-27zM${x + 10.5} ${y - 11.5}h9v2h-9z`} />
    </g>
  ));
}

/** A container vessel under way, bow to the right, stacked with containers; the mark's blocks are loaded in front of the middle bays. */
export function Vessel() {
  return (
    <>
      <defs>
        <pattern id="intro-ribs" y="1" width="1" height="3" patternUnits="userSpaceOnUse">
          <path d="M0.2 0.6h0.35v1.8h-0.35z" className="fill-ink" fillOpacity="0.28" />
        </pattern>
        <clipPath id="intro-hull"><path d={HULL} /></clipPath>
      </defs>

      <Bay bay={0} x={-43.5} tiers={8} />

      {/* Funnel, in company colours, with a little smoke trailing astern. */}
      <path fill="var(--cloud)" fillOpacity="0.55" d={circles([[-28.5, 4.5, 1.5], [-31.5, 2.6, 2.1], [-35.8, 1, 2.8], [-41.5, -0.2, 3.4]])} />
      <path className="fill-ink" d="M-30.5 37V22H-24V37zM-13 5l1.8 -1.2V35.8l-1.8 1.2zM-28.3 9.5V7.5H-27.2V9.5zM-26.6 9.5V7H-25.5V9.5z" />
      <path fill="var(--on-ink)" fillOpacity="0.75" d="M-30.5 37V22H-24V37z" />
      <path className="fill-gold" d="M-30 22L-29 9.5H-24.5V22z" />
      <path fill="var(--on-ink)" d="M-29.7 18.5L-29.35 14H-24.5V18.5z" />
      <path fill="var(--on-ink)" fillOpacity="0.6" d="M-28.3 9.5V7.5H-27.2V9.5zM-26.6 9.5V7H-25.5V9.5z" />

      {/* Accommodation block: cabins by deck, the bridge with its wings on top, then the radar mast. */}
      <path fill="var(--on-ink)" fillOpacity="0.7" d="M-13 5l1.8 -1.2V35.8l-1.8 1.2z" />
      <path fill="var(--on-ink)" d="M-22.5 5H-13V37H-22.5z" />
      <path className="fill-ink" fillOpacity="0.75"
        d={[9, 13, 17, 21, 25, 29, 33].map((y) => [-21.5, -19.3, -17.1, -14.9].map((x) => `M${x} ${y}h1.1v1.3h-1.1z`).join("")).join("")} />
      <path fill="var(--on-ink)" d="M-25 1H-9.5V5.5H-12L-13 7H-22.5L-23.5 5.5H-25z" />
      <path className="fill-ink" fillOpacity="0.85" d="M-24.2 2H-10.3V3.9H-24.2z" />
      <path fill="var(--on-ink)" d="M-18.2 1V-7.5H-17.3V1zM-20.5 -5H-15V-4.3H-20.5zM-19.5 -2.5H-16V-1.9H-19.5z" />

      <Bay bay={1} x={-10.5} tiers={10} />
      {/* The far rows, dimmer, so the mark stands out in the middle of the cargo. */}
      <path className="fill-ink" d="M1.6 7H38.4V37H1.6z" />
      <g opacity="0.45">
        <Bay bay={2} x={1.6} tiers={10} />
        <Bay bay={3} x={13.7} tiers={10} />
        <Bay bay={4} x={25.8} tiers={10} />
      </g>
      <Bay bay={5} x={39} tiers={10} />
      <Bay bay={6} x={51.1} tiers={9} />
      <Bay bay={7} x={63.2} tiers={7} />

      {/* Foremast on the raised bow. */}
      <path className="fill-ink" d="M80.5 32.5L80.8 20H81.4L81.7 32.5zM79.3 23.5H82.9V24.1H79.3z" />

      {/* Hull, with its waterline paint, a pale line under the deck, the name and the anchor. */}
      <path className="fill-ink" d={HULL} />
      <linearGradient id="intro-sheen" x1="-46" y1="0" x2="90" y2="0" gradientUnits="userSpaceOnUse">
        <stop offset="0.35" stopColor="var(--gold)" stopOpacity="0" />
        <stop offset="1" stopColor="var(--gold)" stopOpacity="0.6" />
      </linearGradient>
      <path fill="url(#intro-sheen)" d={HULL} />
      <g clipPath="url(#intro-hull)">
        <path fill="var(--chart-2)" d="M-50 51H95V62H-50z" />
        <path fill="var(--on-ink)" d="M-50 50.3H95V51H-50z" />
        <path fill="var(--on-ink)" fillOpacity="0.22" d="M-50 37H75L77 32.5H95V33.7H77.8L75.8 38.2H-50z" />
      </g>
      <text x="20" y="47.2" textAnchor="middle" textLength="56" fontSize="7.5" fontWeight="600" fill="var(--on-ink)" className="font-sans">
        SEALEASE
      </text>
      <path fill="var(--on-ink)" fillOpacity="0.6" d="M80 38h0.8v3h1.2l-1.6 1.7l-1.6 -1.7h1.2z" />
    </>
  );
}
