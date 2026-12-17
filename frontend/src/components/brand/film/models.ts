/** The film's solid things: boxes as instances (a 4 x 4 matrix, then colour and kind: 20 numbers each) and the hull. */

export type Vec3 = [x: number, y: number, z: number];

/** Must match the kinds in SOLID_FS (shaders.ts). */
export const KIND = { plain: 0, container: 1, windows: 2, logo: 3, concrete: 4, hull: 5, bridge: 6, rail: 7 } as const;

/** #rrggbb to linear light. */
export function paint(hex: string): Vec3 {
  const part = (i: number) => (parseInt(hex.slice(i, i + 2), 16) / 255) ** 2.2;
  return [part(1), part(3), part(5)];
}

export const DECK = 9;

/** The logo's blocks (components/brand/logo.tsx) in metres: front faces 24 x 8, each 3 further along and 8.5 higher. */
export const BLOCK = { length: 24, height: 8, depth: 10 };
const blockAt = (i: number): Vec3 => [1.9 + i * 3 + 12, DECK + 0.5 + i * 8.5 + 4, 13.2 - BLOCK.depth / 2];
export const BLOCK_AT = [blockAt(0), blockAt(1), blockAt(2)] as const;

/** A list of boxes that fills a buffer. */
export class Boxes {
  private readonly numbers: number[] = [];

  get data() { return new Float32Array(this.numbers); }
  get count() { return this.numbers.length / 20; }

  /** By its centre and size. */
  add([x, y, z]: Vec3, [w, h, d]: Vec3, colour: Vec3, kind: number = KIND.plain) {
    this.numbers.push(w, 0, 0, 0, 0, h, 0, 0, 0, 0, d, 0, x, y, z, 1, ...colour, kind);
    return this;
  }

  /** A beam from one point to another. */
  beam(a: Vec3, b: Vec3, thick: number, colour: Vec3) {
    const d: Vec3 = [b[0] - a[0], b[1] - a[1], b[2] - a[2]];
    const length = Math.hypot(...d);
    const [x, y, z]: Vec3 = [d[0] / length, d[1] / length, d[2] / length];
    // Two directions across the beam.
    const s: Vec3 = Math.abs(y) > 0.95 ? [1, 0, 0] : [z / Math.hypot(x, z), 0, -x / Math.hypot(x, z)];
    const u: Vec3 = [y * s[2] - z * s[1], z * s[0] - x * s[2], x * s[1] - y * s[0]];
    this.numbers.push(...s.map((n) => n * thick), 0, ...u.map((n) => n * thick), 0, ...d, 0,
      (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2, 1, ...colour, KIND.plain);
    return this;
  }
}

/** The same "random" numbers every time. */
function dice(seed: number) {
  return () => (seed = (seed * 16807) % 2147483647) / 2147483647;
}

const CARGO = ["#1f4f9a", "#1b4a94", "#173a70", "#8a3b2a", "#a8562a", "#2f6f5e", "#7a2b28", "#c9ced6", "#a08c62", "#5c87b5", "#5c6b80", "#3c4450", "#b9bfc7"].map((hex): Vec3 => {
  // Weathered: a little darker and greyer than fresh paint.
  const [red, green, blue] = paint(hex);
  const grey = red * 0.3 + green * 0.6 + blue * 0.1;
  const worn = (n: number) => (n * 0.8 + grey * 0.2) * 0.7;
  return [worn(red), worn(green), worn(blue)];
});
const pick = (roll: () => number) => CARGO[Math.floor(roll() * CARGO.length)] ?? WHITE;
const WHITE = paint("#e9edf3");
const STEEL = paint("#8d97a6");
const CRANE = paint("#2a5fae");
const HATCH = paint("#5a4a46");
const BAY = 12.7;
const TIER = 2.95;
const ROW = 3.2;

export function shipBoxes() {
  const boxes = new Boxes();
  const roll = dice(77);
  const stack = (x: number, rows: number, tiers: (row: number) => number) => {
    for (let row = 0; row < rows; row++) {
      const z = (row - (rows - 1) / 2) * ROW;
      for (let tier = 0; tier < tiers(row); tier++)
        boxes.add([x, DECK + 0.5 + (tier + 0.5) * TIER, z], [12.2, TIER - 0.08, ROW - 0.14], pick(roll), KIND.container);
    }
  };
  // Aft of the bridge, then nine bays towards the bow. The three in the middle keep their near rows free for the logo.
  stack(-84, 8, () => 5 + Math.round(roll()));
  stack(-84 + BAY, 8, () => 6 + Math.round(roll() * 0.8));
  for (let bay = 0; bay < 9; bay++) {
    const loading = bay >= 3 && bay <= 5;
    const top = [8, 8, 8, 8, 8, 8, 7, 6, 4][bay] ?? 4;
    stack(-33.7 + bay * BAY, bay === 8 ? 5 : bay === 7 ? 7 : 8, (row) => (loading && row >= 5 ? 0 : top + (roll() > 0.75 && bay < 7 ? 1 : 0)));
    // Lashing bridge between the bays: posts, and a gangway on every other tier.
    if (!loading) {
      const x = -33.7 + bay * BAY - BAY / 2;
      for (let row = -4; row <= 4; row++) boxes.add([x, DECK + 5, row * ROW], [0.35, 10, 0.3], STEEL);
      for (const y of [3.2, 6.6, 10]) boxes.add([x, DECK + y, 0], [0.45, 0.2, 26.4], STEEL).add([x, DECK + y + 0.65, 13.2], [0.45, 1.1, 0.04], STEEL, KIND.rail);
    }
  }
  // What the containers stand on, and the railings along the deck.
  boxes.add([14, DECK + 0.22, 0], [112, 0.5, 25.2], HATCH).add([-77.5, DECK + 0.22, 0], [27, 0.5, 25.2], HATCH);
  for (const side of [-1, 1]) boxes.add([-8, DECK + 0.55, side * 14], [122, 1.1, 0.04], WHITE, KIND.rail);
  deckhouse(boxes);
  // Foremast, windlasses, and the anchors in their pockets.
  boxes.add([88, DECK + 13, 0], [0.6, 17, 0.6], WHITE).add([88, DECK + 18, 0], [0.3, 0.3, 4], WHITE).add([88, DECK + 14, 0], [1.6, 0.2, 1.6], WHITE);
  for (const side of [-1, 1]) boxes.beam([88, DECK + 15, 0], [84, DECK + 5, side * 2.5], 0.25, WHITE).add([82, DECK + 6.4, side * 3.2], [2.4, 1.8, 2], STEEL);
  return boxes;
}

/** The deckhouse: decks with galleries and stairs, the bridge with open wings, mast, funnel and lifeboats. */
function deckhouse(boxes: Boxes) {
  const x = -50;
  const deck = 2.8;
  const decks = 12;
  const top = DECK + decks * deck;
  const dirty = paint("#d5d8da");
  boxes.add([x, DECK + (decks * deck) / 2, 0], [9, decks * deck, 21], dirty, KIND.windows);
  for (let i = 1; i <= decks; i++) {
    const y = DECK + i * deck;
    boxes.add([x, y, 0], [10.4, 0.18, 25], dirty);
    if (i === decks) continue;
    for (const side of [-1, 1]) {
      boxes.add([x, y + 0.64, side * 12.45], [10.4, 1.1, 0.04], WHITE, KIND.rail);
      // Stairs from gallery to gallery, forth and back.
      const way = i % 2 ? 1 : -1;
      boxes.beam([x - 2.6 * way, y, side * 11.6], [x + 1.6 * way, y + deck, side * 11.6], 0.28, STEEL);
      boxes.beam([x - 2.6 * way, y + 1, side * 12], [x + 1.6 * way, y + deck + 1, side * 12], 0.07, WHITE);
    }
    boxes.add([x + 5.1, y + 0.64, 0], [0.04, 1.1, 25], WHITE, KIND.rail);
  }
  for (const side of [-1, 1]) for (const dx of [-4.9, 4.9]) boxes.add([x + dx, DECK + (decks * deck) / 2, side * 12.3], [0.22, decks * deck, 0.22], dirty);
  // Bridge and wings.
  boxes.add([x + 0.4, top + 1.6, 0], [8.4, 3.1, 19], dirty, KIND.bridge).add([x + 0.4, top + 3.3, 0], [9.6, 0.3, 20.4], WHITE);
  for (const side of [-1, 1]) {
    boxes.add([x + 2.2, top + 0.1, side * 14], [4.6, 0.25, 9], dirty);
    for (const dx of [0, 4.4]) boxes.add([x + dx, top + 0.75, side * 14], [0.1, 1.2, 9], dirty);
    boxes.add([x + 2.2, top + 1.2, side * 17.6], [4.4, 2.2, 1.8], dirty, KIND.bridge).beam([x + 2.2, top, side * 17.5], [x + 2.2, top - 5.6, side * 12.4], 0.35, dirty);
  }
  // On its roof: railing, radar mast with its scanners, aerials and domes.
  const roof = top + 3.45;
  for (const side of [-1, 1]) boxes.add([x + 0.4, roof + 0.55, side * 10], [9.4, 1.1, 0.04], WHITE, KIND.rail).add([x + 0.4 + side * 4.7, roof + 0.55, 0], [0.04, 1.1, 20], WHITE, KIND.rail);
  for (const side of [-1, 1]) boxes.beam([x - 1.4, roof, side * 1.5], [x - 0.6, roof + 9, side * 0.4], 0.3, WHITE).beam([x + 1, roof, side * 1.2], [x - 0.2, roof + 9, side * 0.3], 0.22, WHITE);
  for (const [y, wide] of [[3, 3], [5.6, 5], [8, 2.4]] as const) boxes.add([x - 0.3, roof + y, 0], [2, 0.16, wide], WHITE);
  boxes.add([x + 0.6, roof + 3.8, 0], [0.35, 0.3, 4.2], WHITE).add([x + 0.4, roof + 6.2, 0.6], [0.3, 0.25, 2.8], WHITE).add([x - 0.4, roof + 11, 0], [0.12, 5, 0.12], STEEL);
  for (const [z, size] of [[-6.5, 1.9], [6.2, 1.5], [-3.6, 1]] as const) {
    boxes.add([x - 2, roof + 0.6, z], [0.4, 1.2, 0.4], WHITE);
    // A ball, from boxes inside each other.
    for (const [a, b] of [[0.6, 1], [0.8, 0.8], [1, 0.6]] as const) boxes.add([x - 2, roof + 1 + size / 2, z], [size * a, size * b, size * a], WHITE).add([x - 2, roof + 1 + size / 2, z], [size * a * 0.75, size * b * 0.96, size * a * 1.02], WHITE);
  }
  // Funnel casing, its pipes, and a lifeboat on each side in its davits.
  boxes.add([x - 10.5, DECK + 12, 0], [7, 24, 15], dirty).add([x - 10.5, DECK + 28, 0], [6, 8, 8], paint("#1d4f9e")).add([x - 10.5, DECK + 28.6, 0], [6.08, 2, 8.08], WHITE)
    .add([x - 10.5, DECK + 32.2, 0], [6.3, 0.5, 8.3], paint("#20242c"));
  for (const z of [-2.4, -0.8, 0.8, 2.4]) boxes.beam([x - 10, DECK + 32, z], [x - 10.8, DECK + 35, z], z > 0 ? 0.9 : 0.6, paint("#2a2c30"));
  for (let y = 25; y < 27.5; y += 0.5) for (const side of [-1, 1]) boxes.add([x - 10.5, DECK + y, side * 4.03], [3.6, 0.2, 0.1], paint("#20242c"));
  for (const side of [-1, 1]) {
    const orange = paint("#d4571c");
    const [bx, by, bz] = [x - 10.5, DECK + 13, side * 10.6];
    boxes.add([bx, by, bz], [6.6, 1.5, 2.6], orange).add([bx, by - 0.9, bz], [5.4, 0.7, 1.7], orange).add([bx - 0.3, by + 1.1, bz], [5, 0.9, 2], orange).add([bx - 1.6, by + 1.8, bz], [1.4, 0.8, 1.3], orange);
    boxes.add([bx, by - 2, bz - side], [8, 0.2, 5], dirty).add([bx, by - 1.4, side * 12.8], [8, 1.1, 0.04], WHITE, KIND.rail);
    for (const dx of [-2.9, 2.9]) boxes.beam([bx + dx, by - 1.9, side * 8], [bx + dx, by + 3, side * 9], 0.35, STEEL).beam([bx + dx, by + 3, side * 9], [bx + dx, by + 2.6, side * 11.2], 0.3, STEEL);
  }
}

/** The quay behind the ship with its cranes and stacks, and a city across the bay. */
export function shoreBoxes() {
  const boxes = new Boxes();
  const roll = dice(5);
  boxes.add([0, 2, -66], [1500, 5, 96], paint("#8b8780"), KIND.concrete).add([0, 4.6, -18.6], [1500, 0.6, 0.8], paint("#c9a03a"));
  for (let x = -420; x < 420; x += 13.4) {
    if (Math.round(x / 13.4) % 6 === 0) continue;
    for (let row = 0; row < 4; row++)
      for (let tier = 0; tier < 2 + roll() * 3; tier++)
        boxes.add([x, 4.6 + (tier + 0.5) * TIER, -72 - row * 8], [12.2, TIER - 0.08, 2.9], pick(roll), KIND.container);
  }
  crane(boxes, STACKS[1] ?? 0, true);
  for (const x of [-250, -165, 120, 205]) crane(boxes, x, false);
  for (let i = 0; i < 90; i++) {
    const h = 18 + roll() ** 4 * 150;
    boxes.add([-1500 + i * 34 + roll() * 20, h / 2, -1500 - roll() * 500], [22 + roll() * 22, h, 25], paint("#5d6a80"), KIND.concrete);
  }
  return boxes;
}

const BOOM = 54;
/** Half the width of the crane at work. */
const CRANE_HALF = 19.5;

/** A ship-to-shore gantry crane; its boom lies out over the ship, or is raised out of the way. */
function crane(boxes: Boxes, x: number, working: boolean) {
  // The one at work spans the three stacks, with its boom's two arms to either side of them.
  const wide = working ? CRANE_HALF : 9;
  const arm = working ? 1 : 0.4;
  for (const side of [-wide, wide]) {
    for (const z of [-24, -46]) boxes.beam([x + side, 4.5, z], [x + side * 0.8, BOOM + 2, z], 1.7, CRANE);
    boxes.beam([x + side, 18, -24], [x + side, 18, -46], 1.5, CRANE).beam([x + side, 18, -46], [x + side * 0.8, BOOM, -24], 0.9, CRANE);
    boxes.beam([x + side * arm, BOOM, -70], [x + side * arm, BOOM, -22], 1.5, CRANE);
    boxes.beam([x + side * 0.8, BOOM, -24], [x + side * 0.25, 84, -30], 1.3, CRANE).beam([x + side * 0.25, 84, -30], [x + side * arm, BOOM, -66], 0.6, CRANE);
    const tip: Vec3 = working ? [x + side * arm, BOOM, 30] : [x + side * arm, 106, 0];
    boxes.beam([x + side * arm, BOOM, -22], tip, 1.4, CRANE);
    const half: Vec3 = [tip[0], (BOOM + tip[1]) / 2, (tip[2] - 22) / 2];
    boxes.beam([x + side * 0.25, 84, -30], half, 0.4, CRANE);
    if (working) boxes.beam([x + side * 0.25, 84, -30], tip, 0.4, CRANE);
    if (working) boxes.add([x + side * arm * 1.06, BOOM + 1.25, -20], [0.04, 1.1, 100], STEEL, KIND.rail).add([x + side * arm * 1.04, BOOM + 0.6, -20], [1, 0.15, 100], STEEL);
  }
  for (const z of [-24, -46]) boxes.beam([x - wide, 18, z], [x + wide, 18, z], 1.5, CRANE).beam([x - wide * 0.8, BOOM, z], [x + wide * 0.8, BOOM, z], 1.6, CRANE);
  boxes.add([x, BOOM + 3, -52], [10, 5, 14], WHITE, KIND.windows);
}

/** The three stacks that become the logo, in line with the bays of the ship. */
const STACKS = [3, 4, 5].map((bay) => -33.7 + bay * BAY);

/**
 * The containers of those stacks (six high, three deep) with their places in the logo (two long, nine high, three deep).
 * The outer stacks become its left and right half and leave every third level free; the middle stack, squeezed out from
 * between them, fills those levels.
 */
const LOGO_PARTS = (() => {
  const roll = dice(41);
  return STACKS.flatMap((stackX, stack) => [0, 1, 2, 3, 4, 5].flatMap((tier) => [0, 1, 2].map((row) => {
    const half = stack === 1 ? tier % 2 : stack / 2;
    const level = stack === 1 ? Math.floor(tier / 2) * 3 + 2 : tier + Math.floor(tier / 2);
    const block = Math.floor(level / 3);
    const [x, y, z] = BLOCK_AT[block] ?? BLOCK_AT[0];
    const stood: Vec3 = [stackX, DECK + 0.5 + (tier + 0.5) * TIER, (row + 1.5) * ROW];
    const at: Vec3 = [x + (half - 0.5) * (BLOCK.length / 2), y + ((level % 3) - 1) * (BLOCK.height / 3), z + (row - 1) * (BLOCK.depth / 3)];
    return { last: tier === 5 && row === 2 ? stack : -1, stood, at, cargo: pick(roll), top: block === 2 };
  }))).sort((a, b) => a.last - b.last); // the crane's three at the end, so the others keep their number, and with it their look
})();

/** Room for this many boxes is enough for logoBoxes: the containers, and what moves on the crane. */
export const LOGO_ROOM = 54 + 11;

/** A place over a stack; height and z are measured from where the stack's last container goes. */
export type Hook = { x: number; height: number; z: number };
export const stackAt = (i: number) => STACKS[i] ?? 0;

/**
 * The logo as it comes about. The stacks stand ready on the ship but for three containers, the near one on top of each,
 * which the crane brings.
 * @param placed how many of the three stand in their place
 * @param hook   where the crane's hook is
 * @param shore  how far the shore, and the crane with it, still is from its place beside the ship
 * @param loaded the next container hangs on it
 * @param press  0 three straight stacks, 1 pressed together into the logo
 * @param sweep  where the glint is, along x + 0.6 y: behind it the cargo has the logo's colours
 * @param logo   those colours, of the lower blocks and of the top one, as shown on screen
 */
export function logoBoxes(placed: number, hook: Hook, shore: number, loaded: boolean, press: number, sweep: number, logo: [lower: Vec3, top: Vec3]) {
  const boxes = new Boxes();
  const yellow = paint("#d79a2b");
  // Up first, to make room, then in; at the end it is pressed a little too far, and springs back.
  const ease = (t: number) => { const x = Math.min(Math.max(t, 0), 1); return x * x * (3 - 2 * x); };
  const [up, inward] = [ease(press / 0.7), ease((press - 0.22) / 0.62)];
  const squeeze = Math.sin(Math.PI * Math.min(Math.max((press - 0.68) / 0.32, 0), 1));
  const middle = BLOCK_AT[1][0];
  const size: Vec3 = [
    12.2 + (BLOCK.length / 2 - 12.2) * inward - 0.7 * squeeze,
    TIER - 0.08 + (BLOCK.height / 3 - TIER + 0.08) * up + 0.1 * squeeze,
    ROW - 0.14 + (BLOCK.depth / 3 - ROW + 0.14) * inward,
  ];
  for (const { last, stood, at, cargo, top } of LOGO_PARTS) {
    const hangs = last === placed && loaded;
    if (last >= placed && !hangs) continue;
    const x = stood[0] + (at[0] - stood[0]) * inward;
    const y = stood[1] + (at[1] - stood[1]) * up;
    const done = Math.min(Math.max((sweep - (at[0] + at[1] * 0.6)) / 5 + 0.5, 0), 1);
    // Cargo is lit by the sun; the logo's colour is for the screen as it is. The kind's fraction says which it is.
    const colour = done > 0 ? logo[top ? 1 : 0] : cargo;
    boxes.add([x - (x - middle) * 0.06 * squeeze + (hangs ? shore : 0), y + (hangs ? hook.height : 0) + (y - DECK) * 0.04 * squeeze, stood[2] + (at[2] - stood[2]) * inward + (hangs ? hook.z : 0)], size, colour, KIND.logo + done * 0.4);
  }
  // On the crane: a bridge from arm to arm that runs out over the ship, the trolley on it, and the hook's frame.
  const z = 3.5 * ROW + hook.z;
  const top = DECK + 0.5 + 6 * TIER + hook.height;
  const x = hook.x + shore;
  const centre = (STACKS[1] ?? 0) + shore;
  for (const side of [-1.6, 1.6]) boxes.add([centre, BOOM, z + side], [CRANE_HALF * 2, 1.3, 0.9], CRANE);
  boxes.add([x, BOOM + 0.6, z], [6, 1.8, 4.6], STEEL).add([x + 4.4, BOOM - 2.4, z], [2.4, 3, 3], WHITE, KIND.windows);
  boxes.add([x, top + 0.35, z], [11.8, 0.7, 2.6], yellow).add([x, top + 1.3, z], [5, 1.3, 2], yellow);
  for (const dx of [-2, 2]) for (const dz of [-0.8, 0.8]) boxes.beam([x + dx, top + 1.8, z + dz], [x + dx, BOOM, z + dz], 0.16, paint("#20242c"));
  return boxes;
}

/** The corners of a square's two triangles. */
const QUAD = [[0, 0], [1, 0], [1, 1], [0, 0], [1, 1], [0, 1]] as const;

/** Half the ship's width at a point along it and a height: full amidships, flared at the bow, tucked in at the stern. */
function beam(x: number, y: number, stem: number) {
  const entry = 34 + y * 2.2;
  const bow = x > entry ? Math.max(1 - ((x - entry) / (stem - entry)) ** 2.1, 0) ** 0.85 : 1;
  const aft = x < -68 ? 1 - (0.12 + 0.42 * (1 - Math.min(Math.max(y, 0) / DECK, 1))) * ((-68 - x) / 28) ** 2 : 1;
  return 14.2 * bow * aft;
}

/** The hull's triangles: position and normal per corner. */
export function hullMesh() {
  const [along, up] = [90, 10];
  const point = (i: number, j: number, side: number): Vec3 => {
    const u = i / along;
    const t = j / up;
    const deck = DECK + 5.5 * Math.min(Math.max((u - 0.88) / 0.06, 0), 1) + 3 * Math.max(u - 0.9, 0) * 10;
    const y = -3 + t * (deck + 3);
    const stem = 88 + Math.max(y, 0) * 0.95;
    const stern = -96 + (1 - t) * 5;
    const x = stern + (stem - stern) * (1 - (1 - u) ** 1.25);
    return [x, y, side * beam(x, y, stem)];
  };
  const out: number[] = [];
  const minus = (a: Vec3, b: Vec3): Vec3 => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
  const cross = (a: Vec3, b: Vec3): Vec3 => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
  for (const side of [1, -1]) {
    const normal = (i: number, j: number): Vec3 => {
      const n = cross(minus(point(Math.min(i + 1, along - 1), j, side), point(Math.max(i - 1, 0), j, side)), minus(point(i, Math.min(j + 1, up), side), point(i, Math.max(j - 1, 0), side)));
      const length = Math.hypot(...n) * side || 1;
      return [n[0] / length, n[1] / length, n[2] / length];
    };
    for (let i = 0; i < along; i++)
      for (let j = 0; j < up; j++)
        for (const [di, dj] of QUAD) out.push(...point(i + di, j + dj, side), ...normal(i + di, j + dj));
  }
  // The deck, and the flat stern.
  for (let i = 0; i < along; i++)
    for (const [di, far] of QUAD) {
      const p = point(i + di, up, far ? -1 : 1);
      out.push(p[0], p[1] - 0.02, p[2], 0, 1, 0);
    }
  for (let j = 0; j < up; j++)
    for (const [dj, far] of QUAD) out.push(...point(0, j + dj, far ? -1 : 1), -1, 0, 0);
  return new Float32Array(out);
}

/** A cube of side 1 around the origin: position and normal per corner. */
export function cubeMesh() {
  const out: number[] = [];
  for (let axis = 0; axis < 3; axis++)
    for (const sign of [-0.5, 0.5])
      for (const [a, b] of QUAD) {
        const p = [0, 0, 0];
        const n = [0, 0, 0];
        p[axis] = sign;
        p[(axis + 1) % 3] = a - 0.5;
        p[(axis + 2) % 3] = b - 0.5;
        n[axis] = sign * 2;
        out.push(...p, ...n);
      }
  return new Float32Array(out);
}
