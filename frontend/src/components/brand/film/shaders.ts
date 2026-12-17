/** GLSL for the 3D logo film (film.ts). Units are metres; y is up, the ship lies along x with its bow at +x. */

const COMMON = `#version 300 es
precision highp float;
precision highp sampler2DShadow;
uniform sampler2D uSky;
uniform vec3 uSun;      // towards the sun (or the moon)
uniform vec3 uSunColor;
uniform float uNight;
/* The sky is painted once into a panorama: around the horizon in u, height (square root) in v. */
vec3 sky(vec3 d) {
  vec3 s = texture(uSky, vec2(atan(d.z, d.x) / 6.2831853 + 0.5, sqrt(clamp(d.y, 0.0, 0.998)))).rgb;
  return s * s * 4.0;
}
vec3 film(vec3 c) {
  c *= 0.62;
  c = (c * (2.51 * c + 0.03)) / (c * (2.43 * c + 0.59) + 0.14);
  c = pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2));
  return mix(c, c * c * (3.0 - 2.0 * c), 0.35); // a little more contrast
}
vec3 haze(vec3 c, vec3 d, float t) {
  return mix(c, sky(normalize(vec3(d.x, 0.03, d.z))), 1.0 - exp(-t * 0.00055));
}
`;

const SHADOW = `
uniform sampler2DShadow uShadow;
uniform mat4 uShadowMatrix;
float lit(vec3 p) {
  vec3 s = (uShadowMatrix * vec4(p, 1.0)).xyz * 0.5 + 0.5;
  if (any(lessThan(s, vec3(0.0))) || any(greaterThan(s, vec3(1.0)))) return 1.0;
  float sum = 0.0;
  vec2 px = 1.1 / vec2(textureSize(uShadow, 0));
  for (int i = 0; i < 4; i++) sum += texture(uShadow, vec3(s.xy + px * vec2(float(i & 1) * 2.0 - 1.0, float(i >> 1) * 2.0 - 1.0), s.z - 0.0018));
  return sum * 0.25;
}
`;

export const SCREEN_VS = `#version 300 es
void main() { gl_Position = vec4(vec2(gl_VertexID & 1, gl_VertexID >> 1) * 4.0 - 1.0, 1.0, 1.0); }`;

/** Paints the sky panorama: evening colours, and cumulus clouds marched through in 3D with their own shadows. */
export const SKY_FS = `#version 300 es
precision highp float;
uniform vec2 uSize;
uniform vec3 uSun;
uniform vec3 uSunColor;
uniform float uNight;
out vec4 color;
float hash(vec3 p) { p = fract(p * 0.3183099 + 0.1); p *= 17.0; return fract(p.x * p.y * p.z * (p.x + p.y + p.z)); }
float noise(vec3 x) {
  vec3 i = floor(x), f = fract(x);
  f = f * f * (3.0 - 2.0 * f);
  return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
    mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
const float BASE = 0.8, TOP = 3.0; // kilometres
float cloud(vec3 p, bool fine) {
  float h = (p.y - BASE) / (TOP - BASE);
  if (h < 0.0 || h > 1.0) return 0.0;
  p += vec3(31.0, 0.0, 12.0);
  float d = noise(p * vec3(0.42, 0.3, 0.42)) * 0.62 + noise(p * 1.15) * 0.25 + noise(p * 2.7) * 0.11;
  if (fine) d += (noise(p * 6.1) - 0.5) * 0.085 + (noise(p * 13.0) - 0.5) * 0.04;
  return clamp((d - mix(0.5, 0.74, pow(h, 0.8))) * 9.0, 0.0, 1.0) * smoothstep(0.0, 0.06, h);
}
void main() {
  vec2 uv = gl_FragCoord.xy / uSize;
  float y = uv.y * uv.y, az = (uv.x - 0.5) * 6.2831853, r = sqrt(max(1.0 - y * y, 0.0));
  vec3 d = vec3(cos(az) * r, y, sin(az) * r);
  float toSun = max(dot(d, uSun), 0.0), side = 0.5 + 0.5 * dot(normalize(d.xz + 1e-5), normalize(uSun.xz));
  vec3 low = mix(vec3(0.62, 0.34, 0.36), vec3(1.75, 0.68, 0.2), side * side), mid = mix(vec3(0.2, 0.27, 0.55), vec3(0.62, 0.4, 0.46), side * 0.7);
  vec3 c = mix(low, mid, smoothstep(0.0, 0.22, y));
  c = mix(c, vec3(0.03, 0.09, 0.32), smoothstep(0.1, 0.65, y));
  vec3 night = mix(vec3(0.07, 0.1, 0.19), vec3(0.008, 0.016, 0.05), smoothstep(0.0, 0.5, y));
  float star = step(0.9975, hash(floor(d * 190.0))) * smoothstep(0.08, 0.3, y);
  c = mix(c, night + star * 0.6, uNight);
  c += uSunColor * (pow(toSun, 6.0) * 0.1 + pow(toSun, 60.0) * 0.28) * mix(1.0, 0.35, uNight);
  vec3 clear = c;
  if (y > 0.035) {
    float t0 = BASE / y, t1 = min(TOP / y, t0 + 11.0), dt = (t1 - t0) / 56.0;
    float t = t0 + dt * hash(vec3(gl_FragCoord.xy, 1.0)), through = 1.0;
    vec3 sum = vec3(0.0);
    vec3 shade = mix(mix(vec3(0.2, 0.18, 0.36), vec3(0.42, 0.26, 0.32), side), vec3(0.022, 0.03, 0.06), uNight);
    for (int i = 0; i < 56 && through > 0.02; i++, t += dt) {
      vec3 p = d * t;
      float a = cloud(p, true);
      if (a <= 0.01) continue;
      float depth = 0.0;
      for (int k = 1; k <= 5; k++) depth += cloud(p + uSun * float(k * k) * 0.07, k < 3) * float(k);
      float h = (p.y - BASE) / (TOP - BASE);
      vec3 light = uSunColor * (exp(-depth * 0.75) * 0.95 + exp(-depth * 0.16) * 0.16) * (0.75 + 1.1 * pow(toSun, 5.0)) + shade * (0.55 + 0.8 * h);
      float take = 1.0 - exp(-a * dt * 7.5);
      sum += through * take * light;
      through *= 1.0 - take;
    }
    float far = exp(-max(t0 - 3.0, 0.0) / 13.0);
    c = mix(clear, sum + clear * through, far);
  }
  color = vec4(sqrt(clamp(c / 4.0, 0.0, 1.0)), 1.0);
}`;

/** Sky and sea behind everything: one ray per pixel. uMirror holds the ship upside down, as the water sees it. */
export const SEA_FS = `${COMMON}${SHADOW}
uniform vec2 uSize;
uniform vec3 uEye, uRight, uUp, uBack;
uniform vec4 uLens;     // half width and height at distance 1, then the lens shift
uniform float uTime, uTravel, uSpeed;
uniform sampler2D uMirror;
out vec4 color;
float waves(vec2 p, int n) {
  float f = 1.0, a = 1.0, speed = 1.6, sum = 0.0, all = 0.0, turn = 0.0;
  for (int i = 0; i < n; i++) {
    vec2 k = vec2(sin(turn), cos(turn));
    float x = dot(k, p) * f + uTime * speed, w = exp(sin(x) - 1.0);
    p += k * w * -cos(x) * a * 0.34;
    sum += w * a; all += a;
    a *= 0.81; f *= 1.18; speed *= 1.06; turn += 1232.399963;
  }
  return sum / all;
}
float grain(vec2 p) {
  vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
  #define H(o) fract(sin(dot(i + o, vec2(127.1, 311.7))) * 43758.5453)
  return mix(mix(H(vec2(0, 0)), H(vec2(1, 0)), f.x), mix(H(vec2(0, 1)), H(vec2(1, 1)), f.x), f.y);
}
void main() {
  vec2 uv = gl_FragCoord.xy / uSize, n2 = uv * 2.0 - 1.0 + uLens.zw;
  vec3 d = normalize(uRight * n2.x * uLens.x + uUp * n2.y * uLens.y - uBack);
  vec3 c;
  if (d.y > -0.0004) {
    float s = max(dot(d, uSun), 0.0);
    c = sky(d) + uSunColor * (smoothstep(0.99962, 0.99985, s) * 7.0 + pow(s, 900.0) * 1.1 + pow(s, 90.0) * 0.22);
  } else {
    float t = -uEye.y / d.y;
    vec3 p = uEye + d * t;
    vec2 q = (p.xz + vec2(uTravel, 0.0)) * 0.3;
    float e = 0.035 + t * 0.0004;
    float h = waves(q, 22), hx = waves(q + vec2(e, 0.0), 22), hz = waves(q + vec2(0.0, e), 22);
    vec3 n = normalize(vec3((h - hx) / e * 0.75, 1.0, (h - hz) / e * 0.75));
    n = normalize(mix(n, vec3(0, 1, 0), 0.95 * min(1.0, sqrt(t * 0.003))));
    vec3 r = reflect(d, n); r.y = abs(r.y) + 0.01; r = normalize(r);
    float fresnel = 0.03 + 0.97 * pow(1.0 - max(dot(n, -d), 0.0), 5.0), open = lit(p);
    vec3 sea = mix(vec3(0.012, 0.075, 0.12), vec3(0.004, 0.012, 0.03), uNight) * (0.55 + 0.9 * h) * (0.6 + 0.4 * open);
    vec3 above = sky(r) + uSunColor * pow(max(dot(r, uSun), 0.0), 420.0) * 26.0 * open;
    vec4 m = texture(uMirror, uv + n.xz * vec2(0.05, 0.11) * (30.0 / (30.0 + t)) * 2.2);
    above = mix(above, m.rgb * m.rgb * 4.0, m.a);
    c = sea + above * fresnel;
    // Foam along the hull, off the bow and astern.
    float bow = smoothstep(34.0, 94.0, p.x), w = 14.0 * sqrt(max(1.0 - bow * bow, 0.0)), side = abs(p.z) - w;
    float along = smoothstep(-97.0, -93.0, p.x) * smoothstep(95.0, 90.0, p.x);
    float foam = along * smoothstep(3.2 + 5.0 * uSpeed, 0.0, side) * step(-1.0, side);
    float spread = (92.0 - p.x) * 0.2 + 1.5;
    foam = max(foam, uSpeed * smoothstep(3.5, 0.0, abs(abs(p.z) - spread - w * 0.35)) * smoothstep(96.0, 88.0, p.x) * smoothstep(-160.0, 60.0, p.x));
    foam = max(foam, uSpeed * smoothstep(-92.0, -98.0, p.x) * smoothstep(-330.0, -95.0, p.x) * smoothstep(15.0, 4.0, abs(p.z) + 3.0 * grain(p.xz * 0.2)));
    vec2 fp = p.xz + vec2(uTravel, 0.0);
    foam *= smoothstep(0.35, 0.85, grain(fp * 0.55) * 0.6 + grain(fp * 1.7) * 0.4 + foam * 0.25);
    c = mix(c, (uSunColor * 0.3 * open + sky(vec3(0, 1, 0)) * 0.8 + 0.12 * (1.0 - uNight)) * 0.9, foam * 0.85);
    c = haze(c, d, t);
  }
  color = vec4(film(c), 1.0);
}`;

/** Everything solid: a box per instance, and the hull as one instance of its own mesh. */
export const SOLID_VS = `#version 300 es
precision highp float;
layout(location = 0) in vec3 aPosition;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in mat4 aMatrix;
layout(location = 6) in vec4 aPaint; // colour, kind
uniform mat4 uView;
uniform vec3 uOffset;
uniform float uFlip; // -1 draws the scene upside down, for the reflection
out vec3 vWorld, vNormal, vLocal, vSize;
flat out vec4 vPaint;
flat out vec3 vFace;
flat out float vId;
void main() {
  mat3 m = mat3(aMatrix);
  vec4 p = aMatrix * vec4(aPosition, 1.0);
  p.xyz += uOffset;
  vWorld = p.xyz;
  vNormal = normalize(m * aNormal);
  vSize = vec3(length(m[0]), length(m[1]), length(m[2]));
  vLocal = aPosition * vSize;
  vPaint = aPaint;
  vFace = aNormal;
  vId = float(gl_InstanceID);
  gl_Position = uView * vec4(p.x, p.y * uFlip, p.z, 1.0);
}`;

export const DEPTH_FS = `#version 300 es
precision highp float;
flat in vec4 vPaint;
void main() { if (vPaint.a > 6.5) discard; } // railings cast no shadow`;

export const SOLID_FS = `${COMMON}${SHADOW}
in vec3 vWorld, vNormal, vLocal, vSize;
flat in vec4 vPaint;
flat in vec3 vFace;
flat in float vId;
uniform vec3 uEye;
uniform float uFlip;
uniform sampler2D uName;
uniform vec3 uPage;     // the page's background, as shown on screen
uniform float uOpen;    // how far the logo's blocks have turned into that colour
uniform float uGlint;   // where the glint is, along x + y
out vec4 color;
float dot2(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
float grain(vec2 p) {
  vec2 i = floor(p), k = fract(p);
  k = k * k * (3.0 - 2.0 * k);
  return mix(mix(dot2(i), dot2(i + vec2(1, 0)), k.x), mix(dot2(i + vec2(0, 1)), dot2(i + 1.0), k.x), k.y);
}
// The lettering picture has three rows: the hull's name, the containers' name, and their number.
float written(vec2 uv, float top, float bottom) {
  float ink = texture(uName, vec2(uv.x, mix(top, bottom, 1.0 - uv.y))).r;
  return uv == clamp(uv, 0.0, 1.0) ? ink : 0.0;
}
void main() {
  if (vWorld.y < -0.05) discard;
  vec3 n = normalize(vNormal), base = vPaint.rgb, glow = vec3(0.0), view = normalize(uEye - vWorld);
  int kind = int(vPaint.a + 0.5);
  float gloss = 0.12, dark = 1.0, t = length(uEye - vWorld), near = exp(-t * 0.006);
  vec3 side = abs(vFace);
  // Position on this face, and its size, in metres.
  vec2 f = side.x > 0.5 ? vLocal.zy : side.y > 0.5 ? vLocal.xz : vLocal.xy;
  vec2 s = side.x > 0.5 ? vSize.zy : side.y > 0.5 ? vSize.xz : vSize.xy;
  vec2 edge = s * 0.5 - abs(f);
  // Read here, not in the branches below, where the texture would be too blurred or too sharp at the edges.
  float facing = vFace.z < 0.0 ? -1.0 : 1.0;
  float letter = written(vec2((vWorld.x + 28.0) / 76.0, (vWorld.y - 2.7) / 6.0), 0.0, 0.3);
  float brand = written(vec2(f.x * facing / 8.0 + 0.5, f.y / 1.25 + 0.5), 0.34, 0.66);
  float number = written(vec2((f.x * facing - 2.5) / 3.0, (f.y - 0.72) / 0.42), 0.7, 0.98);
  float pixel = max(fwidth(f.x), fwidth(f.y)); // in metres
  float done = kind == 3 ? (vPaint.a - 3.0) / 0.4 : 0.0, glint = 0.0;
  if (kind == 1 || kind == 3) { // Container: ribbed steel in a frame, doors at the ends.
    float frame = min(edge.x, edge.y), mark = 0.0;
    float own = dot2(vec2(vId, vPaint.r * 91.0)), fine = smoothstep(0.2, 0.05, pixel);
    vec2 spot = f + own * 57.0;
    base = mix(base, vec3(dot(base, vec3(0.3, 0.6, 0.1))), own * 0.3) * (0.8 + 0.4 * fract(own * 7.3)); // faded by sun and salt
    if (side.x > 0.5) { // Two doors, four bars with their handles.
      dark *= 1.0 - 0.6 * smoothstep(0.05, 0.02, abs(f.x)) * fine;
      float bar = min(abs(abs(f.x) - 0.35), abs(abs(f.x) - 1.05));
      dark *= 1.0 - 0.45 * smoothstep(0.07, 0.03, abs(bar - 0.05)) * fine;
      base = mix(base, vec3(0.5), smoothstep(0.045, 0.02, bar) * 0.6 * fine);
    } else if (frame > 0.15) {
      float k = f.x * 21.0;
      n = normalize(n + vec3(1, 0, 0) * clamp(sin(k) * 2.2, -1.0, 1.0) * 0.5 * fine);
      dark *= 1.0 - 0.2 * (0.5 - 0.5 * cos(k)) * fine;
      if (side.z > 0.5) {
        mark = max(own > 0.62 ? brand : 0.0, number) * 0.85;
        if (kind == 3) mark *= step(uGlint, vWorld.x + vWorld.y * 0.6);
      }
    }
    base = mix(base, dot(base, vec3(0.33)) > 0.3 ? vec3(0.04, 0.09, 0.2) : vec3(0.75), mark);
    // Dirt that ran down, rust along the lower edge and at the corners.
    float run = grain(vec2(spot.x * 5.0, spot.y * 0.5)) * grain(spot * 1.3);
    float rust = smoothstep(0.5, 0.75, grain(spot * 2.6) * 0.6 + 0.5 * exp(-frame * 5.0)) * 0.45;
    base = mix(base * (1.0 - 0.45 * run), vec3(0.13, 0.05, 0.025), rust);
    dark *= mix(0.3, 1.0, smoothstep(0.0, 0.05 + pixel, frame));
    gloss = 0.22;
    if (kind == 3) {
      float g = vWorld.x + vWorld.y * 0.6 - uGlint;
      glint = exp(-g * g * 0.35) + 0.5 * exp(-(g + 4.0) * (g + 4.0) * 2.0);
      glow += vec3(1.0, 0.88, 0.62) * glint * 1.6;
    }
  } else if (kind == 2) { // Superstructure: small windows deck by deck, a few of them lit.
    if (side.y < 0.5) {
      vec2 g = vec2(f.x / 1.7, (f.y + s.y * 0.5) / 2.8), c = abs(fract(g) - vec2(0.5, 0.58)) * vec2(1.7, 2.8);
      float inside = step(0.6, edge.x) * step(0.4, edge.y);
      float hole = length(max(c - vec2(0.24, 0.32), 0.0)) - 0.1;
      float pane = smoothstep(pixel, 0.0, hole) * inside, rim = smoothstep(pixel, 0.0, hole - 0.09) * inside;
      float on = step(mix(0.93, 0.45, uNight), dot2(floor(g) + s));
      base *= 1.0 - 0.3 * grain(vec2(f.x * 3.0, f.y * 0.35)) * grain(f * 0.6 + 7.0);
      base = mix(mix(base, base * 0.55, rim), vec3(0.02, 0.03, 0.05), pane);
      glow += vec3(1.0, 0.62, 0.28) * pane * on * mix(0.5, 1.3, uNight);
      gloss = mix(gloss, 0.9, pane);
    }
  } else if (kind == 6) { // The bridge: a band of windows all around, between thin posts.
    if (side.y < 0.5) {
      float pane = step(abs(f.y - 0.35), 0.62) * step(0.09, abs(fract(f.x / 1.25) - 0.5) * 1.25) * step(0.2, edge.x);
      base = mix(base, vec3(0.015, 0.03, 0.045), pane);
      glow += vec3(0.25, 0.5, 0.45) * pane * uNight * 0.25;
      gloss = mix(gloss, 1.6, pane);
    }
  } else if (kind == 7) { // Railing: posts and three rails, the rest is air.
    float thin = max(0.028, pixel * 0.55), y = s.y * 0.5 - f.y;
    float rail = min(y, abs(y - 0.42));
    if (pixel < 0.12) rail = min(rail, abs(y - 0.8));
    if (side.y > 0.5 || (rail > thin && abs(fract(f.x / 1.6) - 0.5) * 1.6 > thin)) discard;
  } else if (kind == 4) { // Concrete and far-off buildings.
    base *= 0.85 + 0.15 * fract(sin(dot(floor(vWorld.xz * 0.2), vec2(3.1, 7.7))) * 951.1);
    gloss = 0.0;
  } else if (kind == 5) { // The hull, painted by height.
    float y = vWorld.y;
    float x = vWorld.x;
    if (n.y > 0.9) base = vec3(0.16, 0.07, 0.05) * (0.75 + 0.5 * grain(vWorld.xz * 0.9));
    else {
      base = mix(vec3(0.23, 0.035, 0.025), base * 0.8, smoothstep(1.7, 1.75, y));
      base = mix(base, vec3(0.7), smoothstep(1.7, 1.75, y) * smoothstep(2.0, 1.95, y));
      if (vWorld.z > 0.0) base = mix(base, vec3(0.8), letter);
      // Draught marks at the bow and the stern.
      float at = min(abs(x - 71.0), abs(x + 84.0));
      base = mix(base, vec3(0.75), step(at, 0.3) * step(fract(y * 1.25), 0.45) * step(2.4, y) * step(y, 7.5) * 0.9);
      // Plates, bent a little between their frames, and their seams.
      vec2 plate = vec2(x / 8.0 + 0.5 * mod(floor(y / 2.4), 2.0), y / 2.4);
      vec2 seam = abs(fract(plate) - 0.5) * vec2(8.0, 2.4);
      seam = vec2(4.0, 1.2) - seam;
      dark *= 1.0 - 0.28 * smoothstep(0.05 + pixel, 0.0, min(seam.x, seam.y)) * near;
      base *= 0.9 + 0.2 * dot2(floor(plate));
      n = normalize(n + vec3(sin(x * 2.6) * 0.012 + (grain(vec2(x * 0.3, y * 0.3)) - 0.5) * 0.03, (grain(vec2(x * 0.2 + 9.0, y * 0.4)) - 0.5) * 0.025, 0.0));
      // Rust that runs down from the scuppers, scrapes from quays and tugs, and weed at the waterline.
      float cell = floor(x / 6.5), from = (fract(x / 6.5) - 0.5) * 6.5 + (dot2(vec2(cell, 3.0)) - 0.5) * 4.0;
      float fall = (9.0 - y) * 0.16, run = exp(-from * from * 14.0 / (0.3 + fall)) * grain(vec2(x * 9.0, y * 0.4)) * step(0.55, dot2(vec2(cell, 8.0)));
      float scrape = smoothstep(0.66, 0.8, grain(vec2(x * 0.45, y * 3.0))) * smoothstep(7.5, 4.0, y) * smoothstep(1.9, 2.6, y);
      base = mix(base, vec3(0.085, 0.05, 0.04), clamp(run * exp(-fall * 2.0) * 0.75, 0.0, 0.6));
      base = mix(base, base * 1.35 + 0.006, scrape * 0.4);
      base = mix(base, vec3(0.05, 0.06, 0.035), smoothstep(0.9 + grain(vec2(x * 1.7, 2.0)), 0.1, y) * 0.75);
    }
    gloss = 0.4;
  } else { // Painted steel.
    base *= 0.78 + 0.3 * grain(vec2(vWorld.x + vWorld.z, vWorld.y) * 0.7);
  }
  float sun = max(dot(n, uSun), 0.0) * lit(vWorld + normalize(vNormal) * 0.4);
  vec3 up = sky(vec3(0.0, 0.8, 0.6)), around = sky(normalize(vec3(n.x, 0.12, n.z) + vec3(1e-4)));
  vec3 ambient = mix(around * 0.7, up * 1.5, 0.5 + 0.5 * n.y) * mix(0.62, 1.0, smoothstep(6.0, 34.0, vWorld.y));
  vec3 c = base * dark * (uSunColor * sun * 0.95 + ambient * 0.85 + mix(0.05, 0.02, uNight));
  vec3 r = reflect(-view, n);
  float fresnel = 0.04 + 0.96 * pow(1.0 - max(dot(n, view), 0.0), 5.0);
  c += gloss * dark * (sky(vec3(r.x, abs(r.y), r.z)) * fresnel + uSunColor * pow(max(dot(r, uSun), 0.0), 60.0) * 0.7 * sun);
  c += glow;
  if (uFlip < 0.0) { color = vec4(sqrt(clamp(haze(c, -view, t) / 4.0, 0.0, 1.0)), 1.0); return; }
  color = vec4(film(haze(c, -view, t)), 1.0);
  if (done > 0.0) {
    // One of the logo's: freshly painted, in exactly its colour. Top and end in their own tone, as in the logo
    // (components/brand/logo.tsx): its blue seen against light, its white against the ink.
    vec3 behind = vPaint.b > vPaint.r * 1.5 ? mix(vec3(1.0), vec3(0.02, 0.05, 0.1), uNight) : vec3(0.04, 0.16, 0.33);
    vec3 fresh = mix(behind, vPaint.rgb, side.y > 0.5 ? 0.55 : side.x > 0.5 ? 0.78 : 1.0);
    fresh *= mix(1.0, dark, 0.3);
    color.rgb = mix(color.rgb, fresh + vec3(1.0, 0.95, 0.85) * glint * 0.8, done);
  }
  if (kind == 3) color.rgb = mix(color.rgb, uPage * mix(1.0, side.y > 0.5 ? 0.72 : side.x > 0.5 ? 0.84 : 1.0, 0.8), uOpen);
}`;
