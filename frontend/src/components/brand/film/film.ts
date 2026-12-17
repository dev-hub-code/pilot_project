import { BLOCK, BLOCK_AT, Boxes, cubeMesh, hullMesh, KIND, logoBoxes, LOGO_ROOM, paint, shipBoxes, shoreBoxes, stackAt, type Hook, type Vec3 } from "./models";
import { DEPTH_FS, SCREEN_VS, SEA_FS, SKY_FS, SOLID_FS, SOLID_VS } from "./shaders";

/**
 * The logo film: plain WebGL 2, no library. The camera skims the sea beside a container ship at sunset and rises over
 * its cargo while a crane puts the last three containers on the stacks. Pressed together, these become the logo's three blocks
 * and take on its colours; the camera stops where they line up as the logo, then goes through the middle one, which by then has the page's colour.
 */

/** Give up and show the page once slow frames have cost this much time, in milliseconds. */
const PATIENCE = 700;
/** Seconds. The page may fade in from `open`. */
const TIME = { loads: 0.95, every: 0.5, fall: 0.34, press: [2.35, 3.2] as const, sweep: [3.1, 3.8] as const, arrive: 3.0, dive: 3.75, open: 4.7 };
const SKY = { width: 1536, height: 384, strips: 8 };

type Mat4 = Float32Array;

const mix = (a: number, b: number, t: number) => a + (b - a) * t;
const step = (a: number, b: number, t: number) => { const x = Math.min(Math.max((t - a) / (b - a), 0), 1); return x * x * (3 - 2 * x); };
const add = (a: Vec3, b: Vec3, s = 1): Vec3 => [a[0] + b[0] * s, a[1] + b[1] * s, a[2] + b[2] * s];
const dot = (a: Vec3, b: Vec3) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const unit = (a: Vec3): Vec3 => { const l = Math.hypot(...a); return [a[0] / l, a[1] / l, a[2] / l]; };
const cross = (a: Vec3, b: Vec3): Vec3 => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];

function multiply(a: Mat4, b: Mat4): Mat4 {
  const out = new Float32Array(16);
  for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) for (let k = 0; k < 4; k++) out[c * 4 + r]! += a[k * 4 + r]! * b[c * 4 + k]!;
  return out;
}

/** World to camera, for a camera at eye with these axes. */
function viewMatrix(eye: Vec3, right: Vec3, up: Vec3, back: Vec3): Mat4 {
  return new Float32Array([right[0], up[0], back[0], 0, right[1], up[1], back[1], 0, right[2], up[2], back[2], 0, -dot(right, eye), -dot(up, eye), -dot(back, eye), 1]);
}

const SUN = unit([0.86, 0.2, 0.36]);

/** Stops along the flight: when, where the camera is and what it looks at. */
const LOGO_FRONT: Vec3 = add(BLOCK_AT[1], [0, 0, BLOCK.depth / 2]);
const FAR = 96;
/** The logo shows its blocks' tops and right ends: 5.5 across and 3.5 up for their depth. This is the place that does. */
const LOGO_EYE: Vec3 = add(LOGO_FRONT, [(5.5 / BLOCK.depth) * FAR * 1.08, (3.5 / BLOCK.depth) * FAR * 1.08, FAR]);
type Stop = { at: number; eye: Vec3; look: Vec3 };
const ARRIVED: Stop = { at: TIME.arrive, eye: LOGO_EYE, look: LOGO_FRONT };
const FLIGHT: Stop[] = [
  { at: 0, eye: [-160, 4, 40], look: [0, 21, 34] },
  { at: 1.0, eye: [-104, 13, 60], look: [20, 22, 10] },
  { at: 1.95, eye: [-8, 47, 104], look: [18, 24, 4] },
  ARRIVED,
];

/** The crane's three trips: out from the quay over the cargo, down, and back up and in for the next container. */
function craneAt(t: number): { placed: number; hook: Hook; loaded: boolean } {
  const trip = Math.min(Math.max(Math.floor((t - TIME.loads) / TIME.every), 0), 2);
  const since = Math.max(t - TIME.loads - trip * TIME.every, 0);
  const [high, quay] = [20, -45];
  if (since < TIME.fall) {
    const out = 1 - Math.min(since / TIME.fall / 0.7, 1);
    return { placed: trip, loaded: true, hook: { x: stackAt(trip), z: quay * out * out, height: high * (1 - step(0.35, 1, since / TIME.fall)) } };
  }
  const back = step(TIME.fall, TIME.every, since);
  return { placed: trip + 1, loaded: false, hook: { x: mix(stackAt(trip), stackAt(Math.min(trip + 1, 2)), back), z: quay * back * back, height: high * back } };
}

function flight(t: number): { eye: Vec3; look: Vec3 } {
  const n = FLIGHT.findIndex((stop) => stop.at > t);
  const [a, b] = [FLIGHT[n - 1], FLIGHT[n]];
  if (!a || !b) return ARRIVED;
  const span = b.at - a.at;
  const x = (t - a.at) / span;
  const [x2, x3] = [x * x, x * x * x];
  // Speed at a stop, from the stops around it: full speed at the start, at rest at the end.
  const speed = (stop: Stop, before: Stop | undefined, after: Stop | undefined, key: "eye" | "look"): Vec3 => {
    if (!after) return [0, 0, 0];
    const from = before ?? stop;
    const d = add(after[key], from[key], -1);
    return [d[0] / (after.at - from.at), d[1] / (after.at - from.at), d[2] / (after.at - from.at)];
  };
  const smooth = (key: "eye" | "look"): Vec3 => {
    const [va, vb] = [speed(a, FLIGHT[n - 2], b, key), speed(b, a, FLIGHT[n + 1], key)];
    const along = (k: 0 | 1 | 2) => (2 * x3 - 3 * x2 + 1) * a[key][k] + (x3 - 2 * x2 + x) * span * va[k]
      + (3 * x2 - 2 * x3) * b[key][k] + (x3 - x2) * span * vb[k];
    return [along(0), along(1), along(2)];
  };
  return { eye: smooth("eye"), look: smooth("look") };
}

export type Film = { stop: () => void };

/**
 * Starts the film on the canvas, or returns null where it would not run well (no WebGL 2, or only in software).
 * @param logo    the colours of its lower blocks and of the top one, as shown on screen (0 to 1), like page
 * @param onReady the first picture is there
 * @param onOpen  show the page: the picture is all page colour, or this device cannot keep up
 */
export function playFilm(canvas: HTMLCanvasElement, { night, page, logo, font, onReady, onOpen }: {
  night: boolean; page: Vec3; logo: [lower: Vec3, top: Vec3]; font: string; onReady: () => void; onOpen: () => void;
}): Film | null {
  const context = canvas.getContext("webgl2", { alpha: false, antialias: true, powerPreference: "high-performance", failIfMajorPerformanceCaveat: true });
  if (!context) return null;
  const gl = context;
  // Some browsers do not count drawing on the processor as a caveat.
  const about = gl.getExtension("WEBGL_debug_renderer_info");
  if (/swiftshader|llvmpipe|softpipe|software|basic render/i.test(String(gl.getParameter(about ? about.UNMASKED_RENDERER_WEBGL : gl.RENDERER)))) return null;

  function program(vs: string, fs: string) {
    const p = gl.createProgram();
    for (const [type, source] of [[gl.VERTEX_SHADER, vs], [gl.FRAGMENT_SHADER, fs]] as const) {
      const shader = gl.createShader(type)!;
      gl.shaderSource(shader, source);
      gl.compileShader(shader);
      gl.attachShader(p, shader);
    }
    gl.linkProgram(p);
    return p;
  }
  const [skyProgram, seaProgram] = [program(SCREEN_VS, SKY_FS), program(SCREEN_VS, SEA_FS)];
  const [solidProgram, depthProgram] = [program(SOLID_VS, SOLID_FS), program(SOLID_VS, DEPTH_FS)];
  const failed = [skyProgram, seaProgram, solidProgram, depthProgram].find((p) => !gl.getProgramParameter(p, gl.LINK_STATUS));
  if (failed) {
    console.error("Logo film:", gl.getProgramInfoLog(failed), gl.getAttachedShaders(failed)?.map((s) => gl.getShaderInfoLog(s)).join("\n"));
    return null;
  }
  const places = new Map<WebGLProgram, Record<string, WebGLUniformLocation | null>>();
  /** Sets uniforms by name: numbers as int (textures) or float, arrays by their length. */
  function set(p: WebGLProgram, values: Record<string, number | [number, number] | Vec3 | [number, number, number, number] | Mat4>, textures: Record<string, number> = {}) {
    const known = places.get(p) ?? {};
    places.set(p, known);
    const place = (name: string) => (known[name] ??= gl.getUniformLocation(p, name));
    for (const [name, unitIndex] of Object.entries(textures)) gl.uniform1i(place(name), unitIndex);
    for (const [name, v] of Object.entries(values)) {
      if (typeof v === "number") gl.uniform1f(place(name), v);
      else if (v instanceof Float32Array) gl.uniformMatrix4fv(place(name), false, v);
      else if (v.length === 2) gl.uniform2f(place(name), v[0], v[1]);
      else if (v.length === 3) gl.uniform3f(place(name), v[0], v[1], v[2]);
      else gl.uniform4f(place(name), v[0], v[1], v[2], v[3]);
    }
  }

  // ------------------------------------------------------------------ textures: 0 sky, 1 shadow, 2 mirror, 3 name
  function texture(index: number, filter: number, wrap: number = gl.CLAMP_TO_EDGE) {
    const t = gl.createTexture();
    gl.activeTexture(gl.TEXTURE0 + index);
    gl.bindTexture(gl.TEXTURE_2D, t);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filter);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, wrap);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return t;
  }
  const small = Math.min(screen.width, screen.height) < 700;
  const skyTexture = texture(0, gl.LINEAR, gl.REPEAT);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, SKY.width, SKY.height, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
  const shadowSize = small ? 1024 : 2048;
  const shadowTexture = texture(1, gl.LINEAR);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.DEPTH_COMPONENT24, shadowSize, shadowSize, 0, gl.DEPTH_COMPONENT, gl.UNSIGNED_INT, null);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_COMPARE_MODE, gl.COMPARE_REF_TO_TEXTURE);
  const mirrorTexture = texture(2, gl.LINEAR);
  const mirrorDepth = gl.createRenderbuffer();
  texture(3, gl.LINEAR_MIPMAP_LINEAR);
  const lettering = document.createElement("canvas");
  [lettering.width, lettering.height] = [1216, 320];
  const pen = lettering.getContext("2d")!;
  pen.fillStyle = "#fff";
  pen.font = `700 92px ${font}`;
  pen.textBaseline = "middle";
  [..."SEALEASE"].forEach((letter, i) => { pen.textAlign = "center"; pen.fillText(letter, 76 + i * 152, 52); });
  pen.font = `800 112px ${font}`;
  pen.fillText("SEALEASE", 608, 164);
  pen.font = `600 84px ${font}`;
  pen.fillText("SLSU 482913 5   22G1", 608, 272, 1190);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, lettering);
  gl.generateMipmap(gl.TEXTURE_2D);

  function target(colour: WebGLTexture | null, depth: WebGLTexture | null) {
    const f = gl.createFramebuffer();
    gl.bindFramebuffer(gl.FRAMEBUFFER, f);
    if (colour) gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, colour, 0);
    if (depth) gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.TEXTURE_2D, depth, 0);
    return f;
  }
  const skyTarget = target(skyTexture, null);
  const shadowTarget = target(null, shadowTexture);
  const mirrorTarget = target(mirrorTexture, null);
  gl.bindRenderbuffer(gl.RENDERBUFFER, mirrorDepth);
  gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.RENDERBUFFER, mirrorDepth);

  // ----------------------------------------------------------------------------------------------- solid things
  function buffer(data: Float32Array, usage: number = gl.STATIC_DRAW) {
    const b = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, b);
    gl.bufferData(gl.ARRAY_BUFFER, data, usage);
    return b;
  }
  function solid(mesh: Float32Array, meshBuffer: WebGLBuffer, instances: Float32Array, usage?: number) {
    const vao = gl.createVertexArray();
    gl.bindVertexArray(vao);
    gl.bindBuffer(gl.ARRAY_BUFFER, meshBuffer);
    for (const i of [0, 1]) { gl.enableVertexAttribArray(i); gl.vertexAttribPointer(i, 3, gl.FLOAT, false, 24, i * 12); }
    const data = buffer(instances, usage);
    for (let i = 0; i < 5; i++) { gl.enableVertexAttribArray(2 + i); gl.vertexAttribPointer(2 + i, 4, gl.FLOAT, false, 80, i * 16); gl.vertexAttribDivisor(2 + i, 1); }
    return { vao, data, corners: mesh.length / 6, count: instances.length / 20, shore: false };
  }
  const cube = cubeMesh();
  const cubeBuffer = buffer(cube);
  const hull = hullMesh();
  const loads = solid(cube, cubeBuffer, new Float32Array(20 * LOGO_ROOM), gl.DYNAMIC_DRAW);
  const things = [
    solid(cube, cubeBuffer, shipBoxes().data),
    solid(hull, buffer(hull), new Boxes().add([0, 0, 0], [1, 1, 1], paint("#12386f"), KIND.hull).data),
    { ...solid(cube, cubeBuffer, shoreBoxes().data), shore: true },
    loads,
  ];
  /** The ship is drawn at rest; the shore slides past it until it has arrived. */
  let shoreAt = 0;
  function drawSolid(p: WebGLProgram) {
    for (const thing of things) {
      set(p, { uOffset: [thing.shore ? shoreAt : 0, 0, 0] });
      gl.bindVertexArray(thing.vao);
      gl.drawArraysInstanced(gl.TRIANGLES, 0, thing.corners, thing.count);
    }
  }
  const nothing = gl.createVertexArray();
  function drawScreen() {
    gl.bindVertexArray(nothing);
    gl.drawArrays(gl.TRIANGLES, 0, 3);
  }

  const moonlight: Vec3 = [0.34, 0.45, 0.72];
  const sunlight: Vec3 = [3.9, 2.05, 0.95];
  const light = { uSun: SUN, uSunColor: night ? moonlight : sunlight, uNight: night ? 1 : 0 };
  const sunRight = unit(cross([0, 1, 0], SUN));
  const sunView = viewMatrix(add([4, 22, 0], SUN, 200), sunRight, cross(SUN, sunRight), SUN);
  const shadowMatrix = multiply(new Float32Array([1 / 112, 0, 0, 0, 0, 1 / 62, 0, 0, 0, 0, -2 / 400, 0, 0, 0, -1, 1]), sunView);

  // --------------------------------------------------------------------------------------------------- pictures
  /** Sharpness: pixels drawn per CSS pixel, lowered when frames come too slowly. */
  let sharp = Math.min(devicePixelRatio, 1.75, Math.sqrt(2.6e6 / (innerWidth * innerHeight)));
  let [width, height] = [0, 0];
  function fit() {
    const [w, h] = [Math.round(canvas.clientWidth * sharp), Math.round(canvas.clientHeight * sharp)];
    if (w === width && h === height) return;
    [width, height] = [w, h];
    [canvas.width, canvas.height] = [w, h];
    gl.activeTexture(gl.TEXTURE2);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, w >> 1, h >> 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
    gl.bindRenderbuffer(gl.RENDERBUFFER, mirrorDepth);
    gl.renderbufferStorage(gl.RENDERBUFFER, gl.DEPTH_COMPONENT24, w >> 1, h >> 1);
  }

  function draw(t: number) {
    fit();
    const aspect = width / height;
    // Upright screens: further away, so the same things fit across.
    const away = Math.max(1, Math.min(1.45 / aspect, 2.5));
    const { eye: from, look } = flight(t);
    const dive = Math.min(Math.max((t - TIME.dive) / (TIME.open - TIME.dive), 0), 1);
    let eye = add(look, add(from, look, -1), mix(1, away, step(0, 0.5, t) * 0.5 + 0.5));
    eye[1] = Math.max(eye[1], 3);
    if (dive > 0) {
      // Straight at the middle block, ever faster, and ending square in front of it.
      const left = Math.pow(0.022, dive * dive * (1.6 - 0.6 * dive));
      const offset = add(eye, LOGO_FRONT, -1);
      const square = 1 - step(0.25, 1, dive);
      eye = add(LOGO_FRONT, [offset[0] * left * square, offset[1] * left * square, offset[2] * left]);
    }
    // From looking at things to facing them squarely with a shifted lens, which draws the blocks as the logo has them.
    const square = step(1.7, TIME.arrive, t);
    const ahead = unit(add(look, eye, -1));
    const forward = unit([ahead[0] * (1 - square), ahead[1] * (1 - square), mix(ahead[2], -1, square)]);
    const right = unit(cross(forward, [0, 1, 0]));
    const up = cross(right, forward);
    const back: Vec3 = [-forward[0], -forward[1], -forward[2]];
    const tall = 0.34;
    const toLook = add(look, eye, -1);
    const depth = dot(toLook, forward);
    const shift: [number, number] = [dot(toLook, right) / depth / (tall * aspect), dot(toLook, up) / depth / tall];
    const [near, far] = [0.4, 4000];
    const lens = new Float32Array([1 / (tall * aspect), 0, 0, 0, 0, 1 / tall, 0, 0, shift[0], shift[1], (near + far) / (near - far), -1, 0, 0, (2 * near * far) / (near - far), 0]);
    const view = multiply(lens, viewMatrix(eye, right, up, back));

    const coming = 1 - step(-0.6, 1.25, t);
    shoreAt = 95 * coming * coming;
    const sweep = mix(-12, 78, step(...TIME.sweep, t));
    const { placed, hook, loaded } = craneAt(t);
    const boxes = logoBoxes(placed, hook, shoreAt, loaded, Math.min(Math.max((t - TIME.press[0]) / (TIME.press[1] - TIME.press[0]), 0), 1), sweep, logo);
    loads.count = boxes.count;
    gl.bindBuffer(gl.ARRAY_BUFFER, loads.data);
    gl.bufferSubData(gl.ARRAY_BUFFER, 0, boxes.data);

    gl.enable(gl.DEPTH_TEST);
    gl.useProgram(depthProgram);
    gl.bindFramebuffer(gl.FRAMEBUFFER, shadowTarget);
    gl.viewport(0, 0, shadowSize, shadowSize);
    gl.clear(gl.DEPTH_BUFFER_BIT);
    set(depthProgram, { uView: shadowMatrix, uFlip: 1 });
    drawSolid(depthProgram);

    const sampled = { uSky: 0, uShadow: 1 };
    const opened = step(0.1, 0.62, dive);
    gl.useProgram(solidProgram);
    set(solidProgram, { ...light, uEye: eye, uShadowMatrix: shadowMatrix, uPage: page, uOpen: opened, uGlint: sweep, uView: view }, { ...sampled, uName: 3 });
    // The mirror picture is not needed once the water is out of sight.
    if (dive < 0.6) {
      gl.bindFramebuffer(gl.FRAMEBUFFER, mirrorTarget);
      gl.viewport(0, 0, width >> 1, height >> 1);
      gl.clearColor(0, 0, 0, 0);
      gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
      set(solidProgram, { uFlip: -1 });
      drawSolid(solidProgram);
    }
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    gl.viewport(0, 0, width, height);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    set(solidProgram, { uFlip: 1 });
    drawSolid(solidProgram);
    // The sea and sky last, only where nothing solid is in front.
    gl.depthFunc(gl.LEQUAL);
    gl.useProgram(seaProgram);
    set(seaProgram, {
      ...light, uShadowMatrix: shadowMatrix, uSize: [width, height], uEye: eye, uRight: right, uUp: up, uBack: back,
      uLens: [tall * aspect, tall, shift[0], shift[1]], uTime: t + 20, uTravel: -shoreAt, uSpeed: coming,
    }, { ...sampled, uMirror: 2 });
    drawScreen();
    gl.depthFunc(gl.LESS);
  }

  // ------------------------------------------------------------------------------------------------------- run
  let frame = 0;
  let strip = 0;
  let started = false;
  let before = 0;
  let clock = 0;
  let slow = 0;
  let opened = false;
  let lost = 0;
  function next(now: number) {
    frame = requestAnimationFrame(next);
    const took = before ? now - before : 0;
    before = now;
    lost += Math.max(took - 70, 0);
    if (gl.isContextLost() || lost > PATIENCE) {
      cancelAnimationFrame(frame);
      if (!opened) { opened = true; onOpen(); }
      return;
    }
    if (strip < SKY.strips) {
      // The sky is the heavy part: a strip per frame, before the film starts.
      gl.useProgram(skyProgram);
      gl.bindFramebuffer(gl.FRAMEBUFFER, skyTarget);
      gl.viewport(0, 0, SKY.width, SKY.height);
      gl.enable(gl.SCISSOR_TEST);
      gl.scissor((SKY.width / SKY.strips) * strip, 0, SKY.width / SKY.strips, SKY.height);
      set(skyProgram, { ...light, uSize: [SKY.width, SKY.height] });
      drawScreen();
      gl.disable(gl.SCISSOR_TEST);
      strip++;
      return;
    }
    if (!started) { started = true; draw(0); onReady(); return; }
    // A hiccup pauses the film for a moment instead of skipping ahead.
    clock += Math.min(took, 70) / 1000;
    slow = took > 24 ? slow + 1 : Math.max(slow - 1, 0);
    if (slow > 7 && sharp > 0.55) { sharp *= 0.78; slow = 0; }
    draw(Math.min(clock, TIME.open));
    if (clock >= TIME.open && !opened) { opened = true; cancelAnimationFrame(frame); onOpen(); }
  }
  frame = requestAnimationFrame(next);
  return {
    stop() {
      cancelAnimationFrame(frame);
      gl.getExtension("WEBGL_lose_context")?.loseContext();
    },
  };
}
