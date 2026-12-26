#version 150

// The substance of a cast. Each look has a shape of its own, so an element can be told without its color.
// The output is premultiplied: light adds to the world, and shade keeps it readable by day.

uniform sampler2D Prims;
uniform sampler2D Marks;
uniform sampler2D Scene;      // the finished picture without effects, which water, air and space bend
uniform sampler2D SceneDepth;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Calm;           // 1: nothing flickers

flat in int part;
flat in vec4 rnd;
in vec2 uv;
in float along;
in float run;
in vec3 at;
flat in float day;            // how bright the surroundings are
flat in vec3 root;            // a crystal: where it stands
flat in vec3 lie;             // and which way it points

out vec4 fragColor;

// A shader with everything in it is slow, even where it draws nothing. So each family of looks gets a shader of its own, made
// from this file by build.gradle, with another number here. 0 draws every look. EffectParts.family says which look belongs where.
const int FAMILY = 0;

const float TAU = 6.2831853;

float smoke(vec2 p) { return texture(Marks, p * 32.0 / vec2(textureSize(Marks, 0))).b; }
float cloud(vec2 p) { return smoke(p) * 0.62 + smoke(p * 2.3 + 7.1) * 0.38; }
float rand(float n) { return fract(sin(n * 91.345 + 3.7) * 47453.5453); }
vec4 lit(vec3 color, float light, float shade) { return vec4(color * light, clamp(shade, 0.0, 1.0)); }
vec4 over(vec4 top, vec4 low) { return top + low * (1.0 - top.a); }

/** From the edge color through the middle one to white-hot. */
vec3 ramp(vec3 edge, vec3 mid, float heat) {
    vec3 c = mix(edge, mid, clamp(heat * 1.8, 0.0, 1.0));
    return mix(c, vec3(1.0, 0.97, 0.9), clamp(heat * 1.9 - 0.95, 0.0, 1.0));
}

/** What is behind, seen through something that bends light by this much of the picture. */
vec3 behind(vec2 bend) { return texture(Scene, clamp(gl_FragCoord.xy / vec2(textureSize(Scene, 0)) + bend, 0.001, 0.999)).rgb; }

vec2 turned(vec2 p, float a) { return mat2(cos(a), sin(a), -sin(a), cos(a)) * p; }

/** Distance to a regular star or polygon outline of radius 1. */
float polygon(vec2 p, float n, float skip) {
    float turn = atan(p.x, p.y), each = TAU / n, best = 1e3;
    for (int i = -1; i <= 1; i++) {
        float from = (floor(turn / each + 0.5) + float(i)) * each;
        for (int way = 0; way < 2; way++) {
            float to = from + each * skip * (1.0 - 2.0 * float(way));
            vec2 a = vec2(sin(from), cos(from)), b = vec2(sin(to), cos(to)), ab = b - a;
            best = min(best, length(p - a - ab * clamp(dot(p - a, ab) / dot(ab, ab), 0.0, 1.0)));
        }
    }
    return best;
}

float line(float far, float wide, float pixel) { return 1.0 - smoothstep(wide - pixel, wide + pixel, far); }

/** Plates with straight edges. x: how far the nearest edge is, y: a number of its own for each plate. */
vec2 plates(vec2 p) {
    vec2 cell = floor(p), best = vec2(0.0), near_ = vec2(9.0);
    float own = 0.0, gap = 9.0;
    for (int i = 0; i < 9; i++) {
        vec2 id = cell + vec2(float(i % 3), float(i / 3)) - 1.0;
        vec2 to = id + 0.15 + 0.7 * vec2(rand(id.x * 7.1 + id.y * 31.7), rand(id.x * 13.3 + id.y * 17.9 + 0.5)) - p;
        float d = dot(to, to);
        if (d < near_.x) {
            near_.x = d;
            best = to;
            own = rand(id.x * 3.7 + id.y * 23.1 + 0.2);
        }
    }
    for (int i = 0; i < 9; i++) {
        vec2 id = cell + vec2(float(i % 3), float(i / 3)) - 1.0;
        vec2 to = id + 0.15 + 0.7 * vec2(rand(id.x * 7.1 + id.y * 31.7), rand(id.x * 13.3 + id.y * 17.9 + 0.5)) - p;
        vec2 apart = to - best;
        if (dot(apart, apart) > 1e-5) gap = min(gap, dot(0.5 * (to + best), normalize(apart)));
    }
    return vec2(gap, own);
}

/** Thin branches that run outward from the middle and fork twice. */
float branches(float an, float r, float many, float wander, float seed, float pixel) {
    float a = 0.0;
    for (int i = 0; i < 3; i++) {
        float n = many * exp2(float(i)), shift = (smoke(vec2(r * 0.55 + float(i) * 3.3, seed * 7.0 + float(i))) - 0.5) * wander;
        float x = an / TAU * n + shift, id = mod(floor(x), n);
        float bow = (smoke(vec2(r * 0.9 + id * 1.7, seed * 3.0 + id * 0.37)) - 0.5) * 1.1;
        float off = abs(fract(x) - 0.5 - bow) * TAU / n * r, from = 0.55 * float(i) + rand(id + seed + float(i) * 9.0) * 0.5;
        a = max(a, line(off, 0.030 / (1.0 + float(i)), pixel) * smoothstep(from, from + 0.3, r) * (1.0 - 0.22 * float(i)));
        a = max(a, exp(-off * 9.0) * 0.22 * smoothstep(from, from + 0.3, r));
    }
    return a;
}

/** How far away the world is at this pixel. */
float worldAt() {
    float depth = texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r;
    return ProjMat[3][2] / (2.0 * depth - 1.0 + ProjMat[2][2]);
}

const int ARCANE = 0, FIRE = 1, ICE = 2, VOID = 3, WATER = 4, AIR = 5, EARTH = 6, LIGHTNING = 7, TIME = 8, SPACE = 9, LIGHT = 10, DARK = 11, NATURE = 12, SOUND = 13;
/** Not an element: the air that somebody who falls slowly sinks through. */
const int UPDRAFT = 14;

/** Smoke that closes around a ring. turn: 0..1 around. */
float wound(float turn, float cells, float y) {
    return mix(cloud(vec2(turn * cells, y)), cloud(vec2(turn * cells - cells, y)), smoothstep(0.8, 1.0, turn));
}

/** How a line looks whose slope is k: its real distance from a height difference. */
float slant(float high, float k) { return abs(high) / sqrt(1.0 + k * k); }

/** 0..1 and back, one time in every 1. */
float saw(float x) { return abs(fract(x) - 0.5) * 2.0; }

/**
 * A band that lies around a body, one shape for each element. All lengths are blocks.
 * turn: 0..1 around it, y: from its middle, high: half its height, girth: its length around, p: one pixel up, ps: one pixel along.
 */
vec4 girdle(int style, float turn, float y, float high, float girth, float t, float grown, float left, float seed, float p, float ps, vec3 mid, vec3 edge) {
    vec4 o = vec4(0.0);
    vec3 pale = mix(mid, vec3(1.0), 0.55);
    float u = (y + high) / (2.0 * high), inside = step(0.0, u) * step(u, 1.0), pp = max(p, ps);
    if (style == FIRE) {
        // Fire: tongues that lick up from a burning thread.
        float n = wound(turn, 11.0, y * 2.6 - t * 1.5), m = wound(turn, 23.0, y * 5.0 - t * 2.7 + 3.0);
        float f = (n - 0.40) * 2.9 + (m - 0.5) * 1.1 - u * 1.15 + 0.16;
        float a = smoothstep(0.0, 0.22, f) * smoothstep(-0.06, 0.04, u) * step(u, 1.0) * grown;
        float hot = clamp(f * 0.95, 0.0, 1.0);
        float base = line(abs(y + high * 0.94 - (n - 0.5) * 0.05), 0.012, p);
        o = lit(ramp(edge, mid, hot), a * (0.65 + 0.45 * hot), a * 0.66) + lit(mix(mid, vec3(1.0, 0.95, 0.8), 0.35), base * 0.8, base * 0.7) * (1.0 - a * 0.7);
        o += lit(mid, exp(-abs(y + high) * 14.0) * 0.30, 0.0);
    } else if (style == WATER) {
        // Water: a rope that runs round and round, and a thin one that crosses it.
        float open = smoothstep(turn - 0.03, turn + 0.03, grown * 1.06);
        for (int i = 0; i < 2; i++) {
            float k = float(i), way = 1.0 - 2.0 * k, wave = sin(TAU * (2.0 + k) * turn - way * t * 2.6 + k * 2.0) * 0.34 + 0.13 * sin(TAU * 5.0 * turn - way * t * 4.1);
            float thick = high * (0.40 - 0.24 * k) * (0.85 + 0.30 * sin(TAU * 7.0 * turn - way * t * 6.0));
            float x = (y - high * wave) / thick, a = line(abs(x), 1.0, p / thick) * open, z = sqrt(max(0.0, 1.0 - x * x));
            vec3 seen = behind(vec2(wave * 0.01, -x * 0.020));
            float rim = pow(1.0 - z, 2.0), glint = pow(max(0.0, 1.0 - abs(x - 0.45) * 3.6), 2.0) * (0.55 + 0.45 * sin(TAU * 11.0 * turn - way * t * 7.0));
            o = over(vec4(seen * mix(vec3(1.0), mid, 0.5) + edge * 0.40 + mid * (rim * 0.95 + 0.12) + glint * 0.9, 1.0) * a * 0.90, o);
        }
    } else if (style == EARTH) {
        // Stone: slabs that grind around the shins in small steps, with a gap between each and the next.
        float n = 8.0, push = floor(t * 0.8) + smoothstep(0.0, 0.22, fract(t * 0.8));
        float x = fract(turn + push * 0.02) * n, id = floor(x), h = rand(id + seed * 5.0), h2 = rand(id + 11.0);
        float q = (fract(x) - 0.5) * girth / n, half_ = girth / n * (0.36 + 0.07 * h), top = high * (0.10 + 0.80 * h2) * grown, low = -high * (0.92 - 0.12 * h);
        float rough = (smoke(vec2(q * 5.0 + id * 3.0, y * 5.0)) - 0.5) * 0.05;
        float d = max(abs(q + y * (h - 0.5) * 0.25) - half_, max(y - top - q * (h2 - 0.5) * 0.3, low - y)) + rough, a = line(d, 0.0, pp);
        float bevel = smoothstep(-0.035, -0.004, d), grain = 0.75 + 0.5 * cloud(vec2(q * 7.0 + id * 5.0, y * 7.0));
        float lit_ = 0.46 + 0.28 * h + 0.55 * bevel * smoothstep(-0.05, 0.06, y - top + 0.05) - 0.22 * bevel * step(y, 0.0);
        float vein = line(abs(q * 0.7 + y - (h - 0.5) * 0.12 + rough * 2.0), 0.006, pp) * a;
        o = lit(mix(edge, mid, clamp(lit_, 0.0, 1.0)) * grain * lit_ * 1.25 + mid * vein * 0.8, a, a * 0.97);
        float dust = wound(turn, 7.0, y * 2.0) * exp(-abs(y + high) * 11.0);
        o += lit(mid, dust * 0.16, dust * 0.4) * (1.0 - o.a);
    } else if (style == LIGHTNING) {
        // Lightning: a broken line that jumps, and never lies in the same place twice.
        for (int i = 0; i < 2; i++) {
            float k = float(i), tick = mix(floor(t * 11.0 + k * 0.5), 2.0, Calm), n = 17.0 - 4.0 * k, x = turn * n, id = floor(x);
            float a_ = (rand(mod(id, n) + tick * 3.7 + k * 19.0 + seed) - 0.5) * 1.7, b_ = (rand(mod(id + 1.0, n) + tick * 3.7 + k * 19.0 + seed) - 0.5) * 1.7;
            float d = slant(y - high * mix(a_, b_, fract(x)), high * (b_ - a_) * n / girth), beat = mix(0.45 + 0.55 * rand(tick + k), 0.8, Calm);
            float core = line(d, 0.013 - 0.005 * k, pp), glow = exp(-d * 42.0) * 0.60 + exp(-d * 14.0) * 0.10;
            float on = mix(step(0.22, rand(floor(turn * 5.0) + tick + k * 7.0)), 1.0, Calm) * grown;
            o += (lit(vec3(1.0, 1.0, 0.96), core * 1.15, core) + lit(mid, glow, glow * 0.4) * (1.0 - core)) * beat * on * (1.0 - 0.35 * k);
        }
    } else if (style == SPACE) {
        // Space: the body is cut into slices that have slipped a little to the side.
        float n = 5.0, id = floor(u * n), slip = (rand(id + floor(t * 0.7) + seed * 3.0) - 0.5), ease = smoothstep(0.0, 0.25, fract(t * 0.7));
        float was = (rand(id + floor(t * 0.7) - 1.0 + seed * 3.0) - 0.5), move_ = mix(was, slip, ease) * grown;
        float gate = smoothstep(0.06, 0.10, saw(turn * 3.0 + move_ * 0.6 + id * 0.21)), cut = min(fract(u * n), 1.0 - fract(u * n)) * 2.0 * high / n;
        float a = inside * gate, hair = line(cut, 0.004, p) * inside * gate, stop_ = line(abs(saw(turn * 3.0 + move_ * 0.6 + id * 0.21) - 0.08) * girth / 6.0, 0.005, ps) * inside;
        o = vec4(behind(vec2(move_ * 0.10, 0.0)) * mix(vec3(1.0), mid, 0.16) + mid * 0.05, 1.0) * a;
        o = over(lit(pale, max(hair * 0.8, stop_ * 1.1), max(hair * 0.7, stop_)), o);
    } else if (style == VOID) {
        // Void: a black gap with a frayed rim. What is near it is drawn in.
        float n = wound(turn, 9.0, y * 2.0 + t * 0.12), wide = high * (0.26 + 0.42 * (n - 0.5)) * grown, d = abs(y) - wide;
        float a = line(d, 0.0, p * 1.5), hair = line(abs(d), 0.005, p), pull = exp(-max(d, 0.0) * 16.0);
        float wisp = smoothstep(0.5, 0.85, wound(turn, 21.0, abs(y) * 3.0 + t * 0.7)) * exp(-max(d, 0.0) * 11.0) * step(0.0, d);
        o = vec4(behind(vec2(0.0, sign(y) * 0.02 * pull)) * (1.0 - 0.45 * pull), 1.0) * smoothstep(high, high * 0.5, abs(y));
        o = over(lit(mix(edge, mid, 0.6), wisp * 0.7, wisp * 0.6), o);
        o = over(vec4(0.0, 0.0, 0.0, 1.0) * a, o) + lit(mix(mid, vec3(1.0), 0.4), hair * 0.95, 0.0);
    } else if (style == AIR) {
        // Air: hairlines that slide past each other, open where they fade.
        for (int i = 0; i < 5; i++) {
            float k = float(i), run_ = turn * (1.0 + mod(k, 2.0)), at_ = high * ((k - 2.0) * 0.36 + 0.22 * sin(TAU * run_ - t * (2.2 + 0.5 * k) + k * 2.1));
            float gap = smoothstep(0.25, 0.7, saw(turn + 0.23 * k - t * (0.34 + 0.05 * k))), d = abs(y - at_);
            float a = line(d, 0.006, p) * gap * 0.95 + exp(-d * 55.0) * 0.16 * gap;
            o = over(lit(pale, a, a * 0.6), o);
        }
        o = over(o, vec4(behind(vec2(0.0, sin(TAU * 3.0 * turn - t * 5.0) * 0.006)), 1.0) * smoothstep(1.0, 0.4, abs(y) / high) * 0.8) * grown;
    } else if (style == TIME) {
        // Time: a dial of twelve. One tick goes out for each twelfth that has passed.
        float n = 12.0, x = turn * n, id = floor(x), q = (fract(x) - 0.5) * girth / n, on = step(id + 0.5, left * n);
        float tall = high * (0.42 + 0.40 * step(mod(id, 3.0), 0.5)), tick = line(abs(q), 0.013, ps) * step(abs(y), tall);
        float hoop = line(abs(abs(y) - high * 0.92), 0.005, p), step_ = floor(t * 2.0) / n, hand = line(abs(fract(turn - step_ + 0.5) - 0.5) * girth, 0.024, ps) * step(abs(y), high * 0.92);
        float a = tick * mix(0.22, 1.0, on) + hoop * 0.75, echo = exp(-fract(step_ - turn) * 26.0) * step(abs(y), high * 0.92) * 0.24;
        o = (lit(mix(mid, vec3(1.0), 0.35 + 0.35 * on), a, a * 0.85) + lit(pale, hand * 0.8 + echo, hand * 0.7 + echo * 0.4) * (1.0 - a)) * step(turn, grown + 0.001);
    } else if (style == LIGHT) {
        // Light: rays that stand like the bars of a cage and thin out upward.
        float n = 18.0, x = turn * n, id = floor(x), q = abs(fract(x) - 0.5) * girth / n, h = rand(id + seed), tall = (0.55 + 0.45 * mod(id, 2.0)) * grown;
        float fall = clamp(1.0 - u / tall, 0.0, 1.0) * step(0.0, u), core = line(q, 0.009 * fall + 0.001, ps) * fall, glow = exp(-q * 60.0) * 0.5 * fall * fall;
        float breath = mix(0.82 + 0.18 * sin(t * 1.7 + h * TAU), 1.0, Calm), hoop = line(abs(y + high * 0.97), 0.007, p);
        o = (lit(vec3(1.0, 1.0, 0.94), core * 1.1 + hoop, max(core, hoop) * 0.8) + lit(mid, glow + exp(-abs(y + high) * 24.0) * 0.4, glow * 0.4)) * breath;
    } else if (style == DARK) {
        // Dark: it lies on the ground, creeps and takes the light away.
        float n = wound(turn, 8.0, y * 2.2 + t * 0.16), m = wound(turn, 17.0, y * 4.0 + t * 0.30 + 5.0);
        float f = 0.80 - u * 1.15 + (n - 0.5) * 1.5 + (m - 0.5) * 0.6, a = smoothstep(0.05, 0.75, f) * smoothstep(-0.02, 0.10, u) * grown, rim = a * (1.0 - a) * 4.0;
        o = lit(mix(edge * 0.4, mix(mid, vec3(1.0), 0.25), 0.75 * rim), a * 0.20 + rim * 0.55, a * 0.88);
    } else if (style == NATURE) {
        // Nature: two shoots wind around each other and put out leaves.
        for (int i = 0; i < 2; i++) {
            float k = float(i), ph = TAU * 3.0 * turn + k * 3.1416 + seed * 3.0, at_ = high * 0.58 * sin(ph), slope = high * 0.58 * TAU * 3.0 * cos(ph) / girth;
            float d = slant(y - at_, slope), open = smoothstep(turn - 0.02, turn + 0.02, grown * 1.04), thick = 0.024 * (1.0 - 0.25 * k);
            float a = line(d, thick, pp) * open, round_ = clamp(1.0 - d / thick, 0.0, 1.0);
            float n = 9.0, x = turn * n + 0.5 * k, id = floor(x), h = rand(id + k * 7.0 + seed), q = (fract(x) - 0.5) * girth / n, side = step(0.5, fract(id * 0.5)) * 2.0 - 1.0;
            float base = high * 0.58 * sin(TAU * 3.0 * (id + 0.5 - 0.5 * k) / n + k * 3.1416 + seed * 3.0);
            vec2 v = turned(vec2(q, y - base), side * (0.7 + 0.5 * h)), l = vec2(v.x, v.y * side);
            float size = 0.125 * (0.7 + 0.5 * h) * smoothstep(0.1, 0.5, grown * 1.5 - turn), along_ = l.y / max(size, 1e-3), wide = 0.40 * size * sin(3.1416 * clamp(along_, 0.0, 1.0)) * (1.25 - 0.5 * along_);
            float leaf = line(abs(l.x), wide, pp) * step(0.02, along_) * step(along_, 1.0), rib = line(abs(l.x), 0.003, pp) * leaf;
            o = over(lit(mix(edge * 0.6, mid, 0.35 + 0.6 * round_), a, a), o);
            o = over(lit(mix(mix(edge, mid, 0.50 + 0.35 * step(0.0, l.x)), vec3(0.93, 1.0, 0.70), rib * 0.6), leaf * 0.95, leaf), o);
        }
    } else if (style == SOUND) {
        // Sound: a wave that stands. Its knots keep their place while the strings swing between them.
        for (int i = 0; i < 5; i++) {
            float k = float(i) - 2.0, ph = TAU * 4.0 * turn, swing = cos(t * 8.0) * (1.0 - 0.18 * abs(k)), at_ = high * k * 0.40 * abs(sin(ph)) * swing, d = slant(y - at_, high * k * 0.40 * TAU * 4.0 * cos(ph) * swing / girth);
            float a = line(d, 0.0055, pp) * (1.0 - 0.22 * abs(k)) + exp(-d * 60.0) * 0.12;
            o = over(lit(pale, a, a * 0.7), o);
        }
        float knot = length(vec2((saw(turn * 8.0 + 0.5) - 1.0) * girth / 16.0, y));
        o = over(lit(vec3(1.0), line(knot, 0.020, pp), line(knot, 0.020, pp)), o) * grown;
    } else if (style == UPDRAFT) {
        // Air that slides up past somebody who sinks. Each streak has its own pace, and they part and close at the ends.
        for (int i = 0; i < 2; i++) {
            float k = float(i), n = 11.0 + 6.0 * k, x = turn * n + 0.4 * k, id = floor(x), h = rand(mod(id, n) + seed + k * 17.0), q = (fract(x) - 0.5 - (h - 0.5) * 0.5) * girth / n;
            float v = fract(u * (0.7 + 0.5 * h) - t * (0.75 + 0.45 * h) + h * 7.0), tail = smoothstep(0.35, 0.95, v) * (1.0 - smoothstep(0.95, 1.0, v)), ends = smoothstep(0.0, 0.22, u) * smoothstep(1.0, 0.55, u);
            float a = (line(abs(q), 0.0065 - 0.002 * k, ps) + exp(-abs(q) * 70.0) * 0.16) * tail * ends;
            o = over(lit(pale, a, a * 0.65), o);
        }
        o *= grown;
    } else {
        // Arcane: two hoops laced with two threads that turn against each other.
        float n = 9.0, hoop = line(abs(abs(y) - high * 0.94), 0.007, p), lace = 0.0, glow = exp(-abs(abs(y) - high * 0.94) * 42.0) * 0.20;
        for (int i = 0; i < 2; i++) {
            float way = 1.0 - 2.0 * float(i), d = slant(y - high * 0.94 * (saw(turn * n + way * t * 0.22) * 2.0 - 1.0), 4.0 * high * 0.94 * n / girth);
            lace += line(d, 0.0045, pp) * 0.75 + exp(-d * 60.0) * 0.12;
        }
        float show = smoothstep(turn - 0.02, turn + 0.02, grown * 1.04), a = clamp(hoop + lace * inside, 0.0, 1.0);
        float knot = length(vec2((fract(turn * n + 0.5) - 0.5) * girth / n, abs(y) - high * 0.94)), stud = line(knot, 0.018, pp);
        o = (lit(mix(mid, vec3(1.0), 0.45), a, a * 0.85) + lit(mid, glow * inside, glow * 0.4)) * show;
        o = over(lit(vec3(1.0, 0.98, 1.0), stud, stud) * show, o);
    }
    return o;
}

/** Shards of no two the same size that close around a ball without a gap. many: how many lie along each axis, so that they are long one way. x: how far the nearest joint is, y: a number of the shard, z: how far its middle is. */
vec3 plates(vec3 n, vec3 many) {
    vec3 q = n * many + 7.0, base = floor(q - 0.5), one = vec3(0.0), two = vec3(0.0);
    float near_ = 9.0, then_ = 9.0, id = 0.0;
    for (int i = 0; i < 8; i++) {
        vec3 cell = base + vec3(float(i & 1), float((i >> 1) & 1), float(i >> 2));
        float k = dot(cell, vec3(1.0, 17.0, 71.0));
        vec3 to = cell + 0.5 + 0.62 * (vec3(rand(k), rand(k + 0.37), rand(k + 0.71)) - 0.5) - q;
        float d = dot(to, to);
        if (d < near_) { then_ = near_; two = one; near_ = d; one = to; id = k; }
        else if (d < then_) { then_ = d; two = to; }
    }
    vec3 way = normalize(two - one);
    return vec3(dot(0.5 * (one + two), way) / length(many * way), id, sqrt(near_) / 2.1);
}

/**
 * The skin of a barrier. n: where on the ball, face: 1 where it is seen straight on and 0 at its rim, wide: blocks for one radius.
 * hit: where it was struck last, in the same measure, and w how many seconds ago. bare: 1 where no body is close behind it,
 * so that only there it may be thick. left: how much mana it still holds. blow: how bright the last blow was.
 */
vec4 mantle(int style, vec3 n, float face, float wide, float t, float grown, float left, vec4 hit, float blow, float bare, float seed, float p, vec3 mid, vec3 edge) {
    // Stone splits along its bedding, so its slabs are long and low and lie at a slant. Ice grows in blades. Drawn magic breaks up unevenly.
    vec3 many = vec3(2.1), bent = n + 0.16 * (vec3(cloud(n.yz * 0.9), cloud(n.zx * 0.9 + 0.3), cloud(n.xy * 0.9 + 0.6)) - 0.5);
    if (style == EARTH) { many = vec3(1.35, 3.3, 1.35); bent = n + 0.06 * (vec3(cloud(n.yz), cloud(n.zx), cloud(n.xy)) - 0.5); bent.y += 0.16 * n.x + 0.06 * n.z; }
    if (style == ICE) { many = vec3(3.1, 0.95, 3.1); bent.x += 0.30 * n.y; }
    vec3 cell = plates(bent, many);
    float id = cell.y, h = rand(id + seed * 11.0), rim = pow(1.0 - face, 2.6), px = p / wide / max(face, 0.25), high = n.y * 0.5 + 0.5;
    float turn = atan(n.x, n.z) / TAU + 0.5, up = smoothstep(high - 0.12, high + 0.02, grown * 1.14), kept = step(h, left);
    float far_ = acos(clamp(dot(n, hit.xyz), -1.0, 1.0)), wave = exp(-pow((far_ - hit.w * 4.6) * 7.0, 2.0)) * exp(-hit.w * 3.6) + exp(-far_ * far_ * 14.0) * exp(-hit.w * 6.0);
    float show = 0.16 + 0.84 * rim;
    vec4 o = vec4(0.0);
    vec3 pale = mix(mid, vec3(1.0), 0.5);
    if (style == EARTH) {
        // Stone: slabs that hang a hand's breadth apart. Over the body only their corners can be seen.
        float gap = 0.012 + 0.018 * h + 0.045 * (1.0 - left) + (smoke(n.xy * 3.0 + n.zz * 2.0 + id) - 0.5) * 0.022, a = line(gap - cell.x, 0.0, px) * kept, d = cell.x - gap;
        float light_ = 0.42 + 0.42 * h + 0.25 * n.y + 0.45 * smoothstep(0.035, 0.0, d), grain = 0.72 + 0.55 * cloud(n.xy * 2.6 + vec2(n.z * 2.0, id));
        float corner = line(abs(d), 0.007, px) * smoothstep(0.16, 0.34, cell.z), body = a * max(smoothstep(0.62, 0.16, face), 0.92 * bare);
        float bed = bent.y * 17.0 + (cloud(n.zx * 1.2 + id) - 0.5) * 1.2, vein = 0.45 * smoothstep(0.86, 1.0, smoke(vec2(floor(bed) * 0.37 + h, 0.5)) + 0.5 * saw(bed)) * body;
        grain *= 0.86 + 0.24 * saw(bed);
        o = over(lit(mix(edge, mid, clamp(light_, 0.0, 1.0)) * grain * light_ * 1.15 + mid * (vein * 0.7 + wave * 0.8), body, body * 0.95), lit(mix(mid, vec3(1.0, 0.94, 0.8), 0.3), corner * 0.75 * kept, corner * 0.7 * kept));
    } else if (style == ICE) {
        // Ice: every plate is cut into faces that catch the light one by one.
        vec3 lean = normalize(n + (vec3(rand(id), rand(id + 3.0), rand(id + 7.0)) - 0.5) * 0.9);
        float shine = pow(max(0.0, dot(lean, normalize(vec3(0.4, 0.8, 0.5)))), 5.0), joint = line(cell.x, 0.011, px), split = line(abs(dot(n - lean * dot(n, lean), vec3(0.6, 0.5, -0.6))), 0.005, px);
        float rime = smoothstep(0.075, 0.0, cell.x) * smoothstep(0.35, 0.75, cloud(n.xy * 4.0 + n.z * 3.0));
        float a = (0.05 + 0.10 * shine + 0.55 * rim) * kept;
        o = vec4(behind(vec2(h - 0.5, rand(id + 5.0) - 0.5) * 0.030 * show), 1.0) * smoothstep(0.75, 0.2, face) * 0.75 * kept;
        o = over(lit(mix(edge, mid, 0.4 + 0.6 * h), a, a * 0.8) + lit(mix(mid, vec3(1.0), 0.6), (joint * show * 0.95 + split * show * 0.35 + rime * show * 0.55) * kept, (joint * 0.8 + rime * 0.4) * show * kept), o);
    } else if (style == LIGHTNING) {
        // Lightning: it runs along the joints and never stays.
        float tick = mix(floor(t * 9.0), 4.0, Calm), shake = (smoke(n.xy * 5.0 + n.zx * 3.0 + tick * 1.7) - 0.5) * 0.10, d = abs(cell.x + shake * 0.5);
        float on = mix(step(0.45, rand(id + tick * 3.1)), 0.65, Calm), core = line(d, 0.006, px), glow = exp(-d * 34.0) * 0.5;
        o = (lit(vec3(1.0, 1.0, 0.95), core, core) + lit(mid, glow, glow * 0.4)) * (0.12 + 0.88 * on) * (0.30 + 0.70 * rim) * kept + lit(mid, rim * 0.28, rim * 0.2);
    } else if (style == NATURE) {
        // Nature: leaves that lie over each other like tiles.
        float rows = 6.0, lat = acos(clamp(n.y, -1.0, 1.0)) / 3.14159 * rows, best = 0.0;
        for (int i = 1; i >= 0; i--) {
            float row = floor(lat) - float(i), ring_ = floor(3.0 + 9.0 * sin(3.14159 * clamp((row + 0.8) / rows, 0.05, 0.95))), x = turn * ring_ + 0.5 * mod(row, 2.0), k = floor(x), own = rand(mod(k, ring_) + row * 13.0 + seed);
            vec2 q = vec2((fract(x) - 0.5) * 2.0, (lat - row) / 1.55);
            float wide_ = 0.92 * sin(3.14159 * clamp(q.y, 0.0, 1.0)) * (1.15 - 0.45 * q.y), a = line(abs(q.x), wide_, px * 5.0) * step(0.0, q.y) * step(q.y, 1.0) * step(own, left) * step(0.0, row);
            float border = line(abs(abs(q.x) - wide_), 0.05, px * 5.0) * a, rib = line(abs(q.x), 0.03, px * 5.0) * a;
            vec3 c = mix(edge, mid, 0.40 + 0.35 * own + 0.18 * step(0.0, q.x));
            float cover = a * (0.05 + 0.85 * max(smoothstep(0.62, 0.15, face), 0.75 * bare));
            o = over(lit(c, cover * 0.9, cover) + lit(mix(mid, vec3(0.95, 1.0, 0.72), 0.5), (border * 0.8 + rib * 0.5) * show, (border * 0.6 + rib * 0.3) * show) * (1.0 - cover * 0.6), o);
        }
    } else if (style == WATER || style == AIR || style == FIRE || style == SOUND || style == DARK) {
        // What flows has no plates. Where it is used up it tears.
        float drift = style == FIRE ? -0.55 : 0.18;
        float cloth = wound(turn, 9.0, n.y * 1.6 + t * drift), least = mix(0.70, 0.20, left), whole = smoothstep(least - 0.02, least + 0.06, cloth);
        if (style == WATER) {
            float line_ = pow(clamp(1.0 - abs(cloud(n.xy * 1.7 + vec2(n.z * 1.3, -t * 0.35)) - 0.5) * 7.0, 0.0, 1.0), 3.0), swell = sin(n.y * 13.0 + 1.2 * sin(TAU * 3.0 * turn + t) - t * 2.6);
            o = vec4(behind(vec2(swell * 0.006, swell * 0.004) - n.xy * rim * 0.02) * mix(vec3(1.0), mid, 0.35), 1.0) * smoothstep(0.85, 0.35, face) * 0.85 * whole;
            o = over(lit(mix(mid, vec3(1.0), 0.45), (line_ * 0.55 * show + rim * 0.75 + 0.12 * max(0.0, swell) * show) * whole, (line_ * 0.3 * show + rim * 0.45) * whole), o);
        } else if (style == AIR) {
            float a = 0.0;
            for (int i = 0; i < 4; i++) {
                float k = float(i), d = abs(n.y - (-0.75 + 0.5 * k) - 0.16 * sin(TAU * turn * (1.0 + mod(k, 2.0)) - t * (1.6 + 0.3 * k) + k)), gap = smoothstep(0.2, 0.7, saw(turn - t * (0.16 + 0.04 * k) + 0.3 * k));
                a += (line(d, 0.007, px) + exp(-d * 40.0) * 0.14) * gap;
            }
            o = vec4(behind(-n.xy * rim * 0.025), 1.0) * smoothstep(0.6, 0.1, face) * 0.8 * whole;
            o = over(lit(pale, (a * (0.35 + 0.65 * rim) + rim * 0.22) * whole, (a * 0.4 + rim * 0.12) * whole), o);
        } else if (style == FIRE) {
            float tongue = wound(turn, 17.0, n.y * 2.6 - t * 1.3), f = (cloth - 0.44) * 2.6 + (tongue - 0.5) * 1.2 + rim * 0.9 - 0.22 - 0.42 * n.y, a = smoothstep(0.0, 0.4, f) * whole * (0.08 + 0.92 * max(smoothstep(0.7, 0.15, face), 0.55 * bare));
            o = lit(ramp(edge, mid, clamp(f, 0.0, 1.0)), a * 0.95, a * 0.55) + lit(mid, rim * 0.25 * whole, rim * 0.15 * whole);
        } else if (style == SOUND) {
            float q = high * 9.0 - t * 1.6, crest = pow(0.5 + 0.5 * cos(q * TAU), 14.0) * (0.55 + 0.45 * cos(TAU * 4.0 * turn));
            o = lit(pale, (crest * show * 0.9 + rim * 0.25) * whole, (crest * show * 0.6 + rim * 0.12) * whole);
        } else {
            float a = smoothstep(0.30, 0.75, cloth + rim * 0.45 - 0.15) * (0.06 + 0.94 * smoothstep(0.8, 0.2, face)) * whole, border = a * (1.0 - a) * 4.0;
            o = lit(mix(edge * 0.4, mid, 0.5 * border), a * 0.18 + border * 0.18, a * 0.80);
        }
    } else {
        // Drawn magic: thin joints, a second line inside each shard, and nothing else.
        float joint = line(cell.x, 0.0075, px), inner = line(abs(cell.x - 0.052), 0.0035, px), glow = exp(-cell.x * 30.0) * 0.16, core = 0.0, sheet = rim * 0.20;
        if (style == SPACE) o = vec4(behind(-n.xy * (0.012 + 0.035 * rim)), 1.0) * smoothstep(0.7, 0.25, face) * kept;
        // Time: twelve hour lines, short strokes for the minutes between them, and one hand that goes round and drags its past behind it.
        if (style == TIME) {
            float beat = floor(t * 2.0) / 12.0, level = sqrt(max(1.0 - n.y * n.y, 0.02)), hour = abs(fract(turn * 12.0 + 0.5) - 0.5) / 12.0 * TAU * level, minute = abs(fract(turn * 60.0 + 0.5) - 0.5) / 60.0 * TAU * level;
            float belt = abs(n.y - 0.12), no = floor(turn * 12.0 + 0.5);
            joint = line(hour, 0.0055, px) * smoothstep(0.93, 0.80, abs(n.y)); glow = exp(-hour * 38.0) * 0.10;
            inner = line(minute, 0.0035, px) * line(belt, 0.045, px) + line(abs(belt - 0.045), 0.0035, px);
            core = exp(-fract(beat - turn) * 9.0) * 0.55; kept = step(rand(mod(no, 12.0) + seed * 5.0), left);
        }
        // Light has no pieces. In a thin skin it cancels and adds by the length of its way through, so the fringes follow the eye.
        if (style == LIGHT) {
            float way = 1.5 / max(face, 0.24) + 1.8 * cloud(n.xy * 0.8 + vec2(n.z, t * 0.05));
            vec3 split = 0.5 + 0.5 * cos(TAU * way * vec3(0.90, 1.0, 1.13)); split = split * split * split;
            o = lit(mix(mid, vec3(1.0), 0.35) * mix(vec3(dot(split, vec3(0.333))), split, 0.6), (0.05 + 0.50 * smoothstep(0.85, 0.20, face)) * kept, 0.22 * rim * kept);
            joint = 0.0; inner = 0.0; glow = 0.0;
        }
        // Space is a grid that is drawn together where the barrier was struck and lies uneven elsewhere.
        if (style == SPACE) {
            vec3 pull = n + (hit.xyz - n) * 0.5 * exp(-far_ * far_ * 5.0) * exp(-hit.w * 2.2) + 0.10 * (vec3(cloud(n.yz * 0.8 + t * 0.02), cloud(n.zx * 0.8), cloud(n.xy * 0.8)) - 0.5);
            vec3 web = abs(fract(pull * 3.2 + 0.5) - 0.5) / 3.2, flat_ = sqrt(max(vec3(1.0) - n * n, vec3(0.03)));
            web /= flat_; joint = max(line(web.x, 0.0050, px), max(line(web.y, 0.0050, px), line(web.z, 0.0050, px)));
            glow = exp(-min(web.x, min(web.y, web.z)) * 40.0) * 0.14; inner = 0.0; kept = smoothstep(h - 0.05, h + 0.05, left * 1.1);
        }
        if (style == VOID) { joint = 0.0; glow = 0.0; inner *= 1.6; o = vec4(0.0, 0.0, 0.0, 1.0) * line(cell.x, 0.030, px) * (0.35 + 0.6 * rim) * kept; }
        // Raw mana has no shards at all. It streams from the feet over the head in threads, as the lines of a field do.
        if (style == ARCANE) {
            float sway = (wound(turn, 6.0, n.y * 0.7 + t * 0.06) - 0.5) * 0.16, thread = (turn + sway) * 18.0, no = floor(thread), one = rand(mod(no, 18.0) + seed * 5.0);
            float d = abs(fract(thread) - 0.5) / 18.0 * TAU * sqrt(max(1.0 - n.y * n.y, 0.02)), pulse = pow(0.5 + 0.5 * cos(TAU * (high * 1.3 - t * (0.30 + 0.25 * one) + one)), 5.0);
            joint = line(d, 0.0055, px) * (0.30 + 0.90 * pulse); glow = exp(-d * 34.0) * (0.10 + 0.30 * pulse); inner = 0.0; kept = smoothstep(one - 0.05, one + 0.05, left * 1.1);
        }
        float a = (joint + inner * 0.65 + core * 0.7 + glow) * (0.34 + 0.30 * bare + 0.40 * rim);
        o = over(lit(mix(mid, vec3(1.0), 0.35 + 0.4 * rim), a * kept, a * kept * 0.75) + lit(mid, sheet * kept, sheet * 0.5 * kept), o);
        // A plate that has gone leaves the trace of its joints.
        o += lit(mid, joint * 0.16 * (1.0 - kept), 0.0);
    }
    // Mana gives light by how dense it is, so a worn barrier is dimmer. A thin skin stays, because it still softens blows.
    o = o * (0.40 + 0.60 * left) + lit(mid, rim * 0.16, rim * 0.08);
    // It opens from the feet. Its upper edge is a bright line while it does.
    float seam = line(abs(high - grown * 1.14 + 0.06), 0.008, px * 0.5) * step(grown, 0.999);
    o = o * up + lit(pale, seam, seam * 0.8);
    float struck = wave * (0.30 + 0.70 * line(cell.x, 0.02, px * 1.5) + 0.35 * smoothstep(0.46, 0.30, far_)) * blow;
    return o + lit(mix(mid, vec3(1.0), 0.55), struck * up, struck * 0.45 * up);
}

/** Both sides of what stands around c, seen from the eye. The world's own depth hides what is behind the body or in the ground. */
vec4 around(int look, vec3 c, vec4 f, vec4 g, vec4 w, float seed, float here, float ground, float grain, vec3 mid, vec3 edge) {
    vec3 stretch = look == 42 ? vec3(1.0, 0.0, 1.0) : vec3(1.0, f.x / f.y, 1.0), d = at * stretch, o_ = -c * stretch;
    float a = dot(d, d), b = dot(d, o_), e = dot(o_, o_) - f.x * f.x, root = b * b - a * e;
    int style = int(w.z + 0.5);
    float px = grain * length(at);
    if (root <= 0.0 || a < 1e-9) return vec4(0.0);
    root = sqrt(root);
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 2; i++) {
        // The far side first.
        float s = (-b + root * (1.0 - 2.0 * float(i))) / a;
        if (s <= 0.0) continue;
        vec3 q = at * s - c;
        float gap = ground - here * s, near_ = smoothstep(0.12, 0.45, length(at * s)), show = smoothstep(-0.02, 0.02, gap) * near_, p = px * s;
        if (show <= 0.0) continue;
        vec4 one;
        if (look == 42) {
            if (abs(q.y) > f.y * 1.6) continue;
            float face = abs(dot(normalize(at.xz), normalize(q.xz))), level = length(at.xz) / length(at);
            one = girdle(style, atan(q.x, q.z) / TAU + 0.5, q.y, f.y, TAU * f.x, w.x, w.y, w.w, seed, p / max(level, 0.2), p / max(face, 0.2), mid, edge) * mix(0.62, 1.0, float(i));
            if (style == UPDRAFT) one *= mix(1.3, 0.28, float(i));  // Mostly behind the body, so that it stays easy to see.
        } else {
            vec3 n = q * vec3(1.0, f.x / f.y, 1.0) / f.x, face_ = normalize(n * vec3(1.0, f.x / f.y, 1.0));
            one = mantle(style, n, abs(dot(normalize(at), face_)), f.x, w.x, w.y, w.w, g, f.z, smoothstep(0.8, 1.5, gap) * float(i), seed, p, mid, edge) * mix(0.30, 1.0, float(i));
            // Where it meets the ground.
            float foot = line(gap, 0.015, p * 2.0) * step(n.y, -0.4) * smoothstep(0.0, 0.3, w.y);
            one += lit(mix(mid, vec3(1.0), 0.3), foot * 0.55, foot * 0.4);
        }
        sum = over(one * show, sum);
    }
    return sum;
}

/** How bright it is around here. Ice and stone give no light of their own. */
/** Frost on the ground around a place, thicker the longer it has been cold there. share: how much of the area is reached, gone: how much has melted. */
vec4 frost(vec2 q, float r, float share, float gone, float t, float seed, float p, float rise_, vec3 mid) {
    float d = length(q), cold = share - gone - d * d / (r * r), front = r * sqrt(share);
    // Most of the ground around it is bare, and that is seen at once.
    if (cold < -0.18 && (gone > 0.0 || abs(d - front) > 1.6)) return vec4(0.0);
    float rough = cloud(q * 0.9 + seed * 7.0), fine = cloud(q * 3.4 + 4.0);
    // Its edge runs ahead in feathers where the ground is a little colder.
    // Well behind the edge the crust has grown over them.
    float young = 1.0 - smoothstep(0.30, 0.45, cold), fern = young <= 0.0 ? 0.0 : young * branches(atan(q.y, q.x) + 3.14159, d * 1.6, 13.0, 1.4, seed, p * 1.6);
    float edge_ = cold + (rough - 0.5) * 0.16 + (fine - 0.5) * 0.07, thick = sqrt(max(edge_, 0.0));
    float thin = smoothstep(0.0, 0.05, cold + 0.07 * fern + (rough - 0.5) * 0.10);
    // The crust casts small shadows on itself.
    float bump = cloud(q * 3.4 + 4.0 + vec2(0.05, 0.03)) - fine, grit = rand(floor(q.x * 46.0) * 0.731 + 37.0 * rand(floor(q.y * 46.0) * 0.913 + seed));
    vec2 grain_ = fract(q * 46.0) - 0.5;
    float crust = thick < 0.05 ? 1.0 : plates(vec3(q * 1.6 + (vec2(rough, fine) - 0.5) * 0.9, seed * 5.0), vec3(2.1)).x, white = clamp(thick * (0.80 + 0.45 * fine) + smoothstep(0.05, 0.0, crust) * 0.22 * smoothstep(0.05, 0.4, thick), 0.0, 0.90), feather = fern * thin * (1.0 - white) * 0.75;
    vec3 snow = mix(mid, vec3(1.0), 0.70) * day * (0.86 + 2.2 * bump);
    float spark = step(0.985, grit) * smoothstep(0.35, 0.05, length(grain_)) * smoothstep(0.10, 0.35, thick) * (0.5 + 0.5 * sin(t * 1.3 + grit * 900.0)) * step(p, 0.05);
    vec4 o = lit(snow, white + feather, white + feather) + lit(vec3(1.0), spark * day * 0.7, 0.0);
    // Fog where the air meets the cold. It lies on the ground and rolls ahead with the edge.
    float fog = exp(-pow((d - front) / (0.22 + 0.10 * r * 0.3), 2.0)) * smoothstep(0.0, 0.05, share) * step(gone, 0.0);
    if (fog < 0.01) return o * rise_;
    fog *= smoothstep(0.30, 0.75, cloud(q * 0.8 - normalize(q + 1e-4) * t * 0.9 + seed * 3.0));
    return over(lit(mix(mid, vec3(1.0), 0.8) * day, fog * 0.42, fog * 0.42) + lit(mid, exp(-pow((d - front) * 4.5, 2.0)) * 0.10 * step(gone, 0.0), 0.0), o) * rise_;
}

/** The edge of a reach, laid over the ground as it is. f: radius, shape, how far up and down it is drawn. */
vec4 reach(vec3 c, vec4 f, vec4 g, vec4 w, float seed, float here, float ground, float grain, vec3 mid, vec3 edge) {
    vec3 p = at * (ground / here) - c;
    // What spreads has come as far as the energy that went into it, which is an even share of the area.
    float r = f.x * mix(1.0, sqrt(g.x), g.z), t = w.x, grown = w.y, size = length(at) * ground / here * grain;
    int style = int(w.z + 0.5);
    if (abs(p.y) > f.z || ground > 200.0) return vec4(0.0);
    vec2 q = p.xz;
    // Frost settles on what lies flat, not up the sides of whoever stands there.
    float level_ = smoothstep(0.35, 0.75, abs(normalize(cross(dFdx(p), dFdy(p)) + vec3(0.0, 1e-9, 0.0)).y));
    if (style == ICE && g.z > 0.5) return level_ <= 0.0 ? vec4(0.0) : level_ * frost(q, f.x, g.x, g.y, t, seed, size / max(abs(normalize(at).y), 0.15), 1.0 - smoothstep(f.z * 0.5, f.z, abs(p.y)), mid);
    vec3 eye = normalize(at);
    vec2 look_ = normalize(eye.xz + vec2(1e-5)), out_;
    float d = r - length(q), turn = atan(q.x, q.y) / TAU + 0.5, len = TAU * r;
    out_ = q / max(length(q), 1e-4);
    // A pixel covers more ground along the look than across it.
    float dip = max(abs(eye.y), 0.04), across = size * length(vec2(dot(out_, look_) / dip, dot(out_, vec2(-look_.y, look_.x)))), side = size * length(vec2(dot(vec2(-out_.y, out_.x), look_) / dip, dot(out_, look_)));
    across = min(across, 0.5); side = min(side, 0.5);
    float inside = step(0.0, d), rim = line(abs(d), 0.016, across), glow = exp(-abs(d) * 9.0) * mix(0.10, 0.30, inside), deep = d;
    // The edge itself is exact. What grows inwards from it is drawn larger on a wide reach, so that it can be told apart from afar.
    float big = clamp(r * 0.62, 0.9, 2.5);
    d /= big; len /= big; across /= big; side /= big;
    float n = max(4.0, floor(len * 1.2 / 4.0) * 4.0), x = turn * n, id = floor(x), h = rand(id + seed * 5.0), s = (fract(x) - 0.5) * len / n;
    float m = 0.0, soft = 0.0;
    vec3 tint = mix(mid, vec3(1.0), 0.4);
    if (style == FIRE) { float k = wound(turn, floor(len * 1.6), d * 2.0 + t * 0.8); float hot = (k - 0.35) * 2.4 - d * 3.2; soft = smoothstep(0.0, 0.5, hot) * inside * 0.55; tint = ramp(edge, mid, clamp(hot * 0.75, 0.0, 0.8)); }
    else if (style == ICE) { m = line(abs(s) - 0.055 * (1.0 - d / (0.14 + 0.24 * h)), 0.0, side) * inside * step(d, 0.14 + 0.24 * h) * 0.8; }
    else if (style == VOID || style == DARK) { float k = wound(turn, floor(len), d * 1.5 - t * 0.2), dark = step(10.5, float(style)); soft = smoothstep(0.30, 0.7, k) * exp(-d * mix(3.5, 2.2, dark)) * inside * mix(1.0, 1.4, dark); tint = mix(edge, mid, mix(0.5, 0.12, dark)); }
    else if (style == WATER) { m = line(abs(d - 0.13 - 0.045 * sin(turn * TAU * n * 0.5 - t * 3.0)), 0.012, across) * 0.75; }
    else if (style == AIR) { m = line(abs(d - 0.10 - 0.07 * sin(turn * TAU * floor(len * 0.35) - t * 1.4)), 0.008, across) * smoothstep(0.1, 0.6, saw(turn * floor(len * 0.35) - t * 0.25)) * 0.9; }
    else if (style == EARTH) { float k = 0.05 + 0.05 * h; m = line(max(abs(s) - 0.16 - 0.14 * h, abs(d - 0.10 - k) - k), 0.0, max(side, across)) * 0.75; tint = mix(edge, mid, 0.5 + 0.4 * h); }
    else if (style == LIGHTNING) { float tick = mix(floor(t * 9.0), 1.0, Calm), j = turn * n * 2.0, one = rand(mod(floor(j), n * 2.0) + tick * 3.0), two = rand(mod(floor(j) + 1.0, n * 2.0) + tick * 3.0); m = line(slant(d - 0.03 - 0.20 * mix(one, two, fract(j)), 0.20 * (two - one) * n * 2.0 / len), 0.010, across) * mix(step(0.3, rand(floor(turn * 9.0) + tick)), 0.8, Calm); }
    else if (style == TIME) { m = line(abs(s), 0.012, side) * step(d, 0.10 + 0.14 * step(mod(id, 4.0), 0.5)) * inside * mix(0.4, 1.0, step(turn, floor(t * 2.0) / 12.0 - floor(t / 6.0))); }
    else if (style == SPACE) { m = max(line(abs(d - 0.16), 0.010, across) * step(0.35, fract(x)), line(abs(abs(fract(x) - 0.675) - 0.325) * len / n, 0.010, side) * step(abs(d - 0.13), 0.04)) * 0.85; }
    else if (style == LIGHT) { m = line(abs(s), 0.012 * (1.0 - d / 0.4), side) * inside * step(d, 0.4) * (1.0 - d / 0.4); }
    else if (style == NATURE) { vec2 v = turned(vec2(s, d - 0.02), (h - 0.5) * 1.4); float u = v.y / (0.16 + 0.08 * h); m = line(abs(v.x), 0.05 * sin(3.1416 * clamp(u, 0.0, 1.0)), max(side, across)) * step(0.0, u) * step(u, 1.0); tint = mix(edge, mid, 0.6 + 0.4 * h); }
    else if (style == SOUND) { m = (line(abs(d - 0.09), 0.008, across) * 0.8 + line(abs(d - 0.20), 0.006, across) * 0.55 + line(abs(d - 0.33), 0.005, across) * 0.3) * (0.55 + 0.45 * cos(turn * TAU * n * 0.5 + t * 2.0)); }
    else { m = max(line(abs(s), 0.009, side) * step(d, 0.13) * inside, line(abs(d - 0.13), 0.007, across)) * 0.8; }
    float show = smoothstep(turn - 0.01, turn + 0.01, grown * 1.02);
    float fade = (1.0 - smoothstep(f.z * 0.5, f.z, abs(p.y))) * show;
    vec4 o = lit(mix(mid, vec3(1.0), 0.5), rim, rim * 0.85) + lit(mid, glow, glow * 0.4);
    o = over(o, lit(tint, m * 0.95 + soft * 0.8, m * 0.85 + soft * 0.6));
    // What it has passed over keeps a little of it, most where it has just been.
    float wake = g.z * inside * (0.05 + 0.20 * exp(-deep * 1.4)) * (0.6 + 0.8 * cloud(q * 0.8 + seed * 5.0));
    o += lit(mid, wake, wake * 0.5);
    return o * fade;
}

/**
 * A crystal of ice that has grown out of the ground, with six sides and a point. The ray from the eye really meets its
 * faces, so it has volume, bends what is behind it and gets bluer the thicker it is. Where it stands comes from the vertex
 * shader, with two numbers of its own, its height and its width in rnd.
 */
vec4 spire(float far_, float grain, vec3 mid) {
    vec3 ray = normalize(at), s = normalize(cross(lie, vec3(0.31, 0.17, 0.93))), q = cross(lie, s), na = vec3(0.0), nb = vec3(0.0);
    float h = rnd.x, tall = rnd.z, wide = rnd.w, a = -1e9, b = 1e9, next = -1e9;
    vec3 o_ = vec3(dot(-root, s), dot(-root, lie), dot(-root, q)), d = vec3(dot(ray, s), dot(ray, lie), dot(ray, q));
    // Rays that pass by are seen at once.
    if (abs(dot(o_.xz, normalize(vec2(d.z, -d.x) + 1e-5))) > wide * 1.16) return vec4(0.0);
    for (int j = 0; j < 13; j++) {
        // Six sides that lean in a little, six that make the point, and the ground.
        float an = h * 1.05 + float(j) * TAU / 6.0;
        vec4 cut = j < 6 ? vec4(cos(an), 0.10, sin(an), wide) : j < 12 ? vec4(cos(an), 0.62, sin(an), 0.62 * tall * (0.93 + 0.07 * rand(float(j) + h * 9.0))) : vec4(0.0, -1.0, 0.0, 0.03);
        float away = cut.w - dot(cut.xyz, o_), along_ = dot(cut.xyz, d);
        if (abs(along_) < 1e-6) { if (away < 0.0) return vec4(0.0); continue; }
        float hit = away / along_;
        if (along_ < 0.0) { if (hit > a) { next = a; a = hit; na = cut.xyz; } else next = max(next, hit); }
        else if (hit < b) { b = hit; nb = cut.xyz; }
    }
    a = max(a, 0.0);
    if (a >= b || a > far_) return vec4(0.0);
    float enter = a, leave = min(b, far_), size = wide, rib = (a - next) / wide;
    vec3 face = normalize(s * na.x + lie * na.y + q * na.z), back = normalize(s * nb.x + lie * nb.y + q * nb.z), foot = root;
    vec3 own = vec3(dot(ray * a - root, lie) / max(tall, 1e-3), rnd.xy);
    vec3 p = ray * enter - foot, to = mat3(ModelViewMat) * face, from = mat3(ModelViewMat) * back, sun = normalize(vec3(0.35, 0.85, 0.40));
    float thick = leave - enter, rough = cloud(vec2(p.x + p.z * 0.7, p.y * 0.8 + p.z * 0.4) * 5.0 / max(size * 14.0, 0.2) + own.yz * 5.0);
    float rim = pow(1.0 - abs(dot(face, ray)), 3.0), up = 0.55 + 0.45 * dot(face, sun);
    // What is seen through it is bent at both faces, and red is swallowed first.
    vec3 seen = behind(vec2(to.x - from.x, to.y - from.y) * 0.022) * exp(-(vec3(1.05) - mid) * thick / size * 0.75);
    float milk = clamp(0.30 + smoothstep(0.40, 0.75, rough) * 0.40 + exp(-max(own.x, 0.0) * 4.0) * 0.50, 0.0, 0.88);
    float glint = pow(max(0.0, dot(reflect(ray, face), sun)), 26.0), inner = 0.5 + 0.5 * dot(back, vec3(-0.5, 0.3, 0.8));
    vec3 color = mix(seen * (0.86 + 0.34 * inner), mix(mid, vec3(0.86, 0.94, 1.0), 0.72) * day * (0.36 + 0.56 * up), milk);
    color += mix(mid, vec3(1.0), 0.5) * day * (rim * 0.45 + 0.16 * up * inner + (1.0 - smoothstep(0.0, 0.16, rib)) * 0.16) + vec3(1.0) * glint * day * 0.8 + mix(mid, vec3(0.45, 0.72, 1.0), 0.5) * (0.04 + 0.20 * day * (1.0 - exp(-thick / size * 0.7)));
    return vec4(color, 1.0) * smoothstep(0.0, 2.5 * grain * enter, thick);
}

/**
 * A broken stone that tumbles. It is cut by sixteen planes about as far from its middle as the radius of a ball of the
 * same volume, so it is as big as the matter that was thrown. f: radius, turns in radians so far. b is the axis it turns about.
 */
vec4 stone(vec3 c, vec3 axis, vec4 f, float seed, float far_, float grain, vec3 mid, vec3 edge) {
    float co = cos(f.y), si = sin(f.y), size = f.x, a = -1e9, b = 1e9, next = -1e9;
    vec3 ray = normalize(at), k = normalize(axis);
    // Turned back into the stone's own measure.
    vec3 o_ = -c * co - cross(k, -c) * si + k * dot(k, -c) * (1.0 - co), d = ray * co - cross(k, ray) * si + k * dot(k, ray) * (1.0 - co), face = d;
    float own = 0.0;
    for (int i = 0; i < 16; i++) {
        float j = float(i), y = 1.0 - (j + 0.5) / 8.0, an = j * 2.39996 + rand(j + seed * 31.0) * 1.1, level = sqrt(1.0 - y * y);
        vec3 n = normalize(vec3(cos(an) * level, y, sin(an) * level) + 0.35 * (vec3(rand(j + seed * 7.0), rand(j + seed * 13.0), rand(j + seed * 19.0)) - 0.5));
        float away = size * (0.80 + 0.26 * rand(j * 1.7 + seed * 43.0)) - dot(n, o_), along_ = dot(n, d);
        if (abs(along_) < 1e-6) { if (away < 0.0) a = 1e9; continue; }
        float hit = away / along_;
        if (along_ < 0.0) { if (hit > a) { next = a; a = hit; face = n; own = j; } else next = max(next, hit); }
        else b = min(b, hit);
    }
    if (a >= b || a <= 0.0 || a > far_) return vec4(0.0);
    vec3 p = (o_ + d * a) / size, turned_ = face * co + cross(k, face) * si + k * dot(k, face) * (1.0 - co);
    float bed = p.y * 5.0 + (cloud(p.xz * 0.5 + seed) - 0.5) * 1.6, rough = cloud(p.xz * 0.9 + p.y * 0.7 + own * 0.31), fine = smoke(p.xy * 3.0 + p.z * 2.1 + own);
    float sun = max(0.0, dot(turned_, normalize(vec3(0.35, 0.85, 0.40)))), chipped = 1.0 - smoothstep(0.0, 0.07, (a - next) / size + (fine - 0.5) * 0.05);
    vec3 color = mix(edge, mid, clamp(0.02 + 1.05 * rough + 0.10 * saw(bed) + 0.16 * chipped, 0.0, 1.0)) * (0.62 + 0.70 * fine);
    color = mix(color, vec3(dot(color, vec3(0.333))), 0.30);
    color *= day * (0.72 + 0.80 * sun) * (1.0 + 0.16 * chipped);
    return vec4(color, 1.0) * smoothstep(0.0, 2.5 * grain * a, b - a);
}

/** Which way somebody is made to look. f.x: radius, g: the way they look now, the way they are drawn to, how far to each side it works. */
vec4 gaze(vec3 c, vec4 f, vec4 g, vec4 w, float grain, vec3 mid) {
    vec2 q = (at - c).xz;
    float r = length(q), an = atan(q.x, q.y), p = grain * length(at) / max(abs(normalize(at).y), 0.06), R = f.x, t = w.x;
    float off = mod(an - g.y + 9.4248, TAU) - 3.14159, sight = mod(g.x - g.y + 9.4248, TAU) - 3.14159, pa = min(p, 0.4);
    float within = step(abs(off), g.z), arc = line(abs(r - R), 0.012, pa) * within, ends = line(abs(abs(off) - g.z) * R, 0.011, pa) * step(abs(r - R), 0.08);
    float hoop = line(abs(r - R), 0.007, pa) * step(0.5, fract(an / TAU * 32.0)) * (1.0 - within) * 0.80;
    // From where they look now, marks run to where they are drawn.
    float u = off / min(sight, -1e-3), v = off / max(sight, 1e-3), on = mix(v, u, step(sight, 0.0)), way = mix(1.0, -1.0, step(sight, 0.0));
    float x = abs(off) * R, run_ = fract(x / 0.13 + t * 2.2 - abs(r - R) / 0.13 * 0.9) - 0.5, chev = line(abs(run_) * 0.13, 0.018, pa) * step(abs(r - R), 0.062) * step(0.0, on) * step(on, 1.0);
    float notch = line(abs(off - sight) * R, 0.010, pa) * step(abs(r - R), 0.10);
    // An open eye where the one stands who draws them.
    vec2 e = vec2(off * R, r - R - 0.22);
    float lid = 0.115 * (1.0 - e.x * e.x / 0.0484), almond = line(abs(abs(e.y) - max(lid, 0.0)), 0.011, pa) * step(abs(e.x), 0.22), iris = line(abs(length(e) - 0.068), 0.009, pa) + line(length(e), 0.028, pa);
    float a = clamp(arc * 0.9 + ends * 0.9 + hoop + chev + notch * 0.8 + almond + iris, 0.0, 1.0) * w.y, glow = exp(-abs(r - R) * 34.0) * 0.18 * within * w.y;
    return lit(mix(mid, vec3(1.0), 0.55), a, a * 0.85) + lit(mid, glow, glow * 0.4);
}

/**
 * A cloud that rises because it is lighter than the air, swells as air is drawn into it, and thins out as it mixes.
 * p: blocks of its own size, 0 at the ground. tall: how far up it gets, age: 0..1 of its life, last: how long new steam keeps coming.
 */
vec4 plume(vec2 p, float tall, float age, float last, float seed, vec3 mid, vec3 edge) {
    vec2 bent = vec2(cloud(p * 0.42 + vec2(seed * 7.0, -age * 0.8)), cloud(p * 0.42 + vec2(4.7, seed * 5.0 - age * 0.8))) - 0.5;
    vec2 fine = vec2(smoke(p * 1.7 + seed * 3.0 - vec2(0.0, age * 1.4)), smoke(p * 1.7 + 6.1 - vec2(0.0, age * 1.4))) - 0.5;
    vec2 curl = vec2(smoke(p * 4.1 + seed * 5.0 - vec2(0.0, age * 2.6)), smoke(p * 4.1 + 2.3 - vec2(0.0, age * 2.6))) - 0.5;
    vec2 q = p + bent * 0.60 * (0.4 + age) + fine * 0.50 + curl * 0.24;
    float clear = 1.0, weight = 1e-3;
    vec2 face = vec2(0.0);
    for (int i = 0; i < 9; i++) {
        float k = float(i), h = fract(k * 0.618 + seed * 7.0), h2 = rand(k * 1.7 + seed * 17.0 + 4.0), born = last * k / 9.0, own = clamp((age - born) / (1.0 - born), 0.0, 1.0);
        float top = 1.0 - 2.0 * abs(h - 0.5), up = pow(own, 0.60) * (0.40 + 0.30 * h2 + 0.30 * top), size = (0.26 + 0.38 * up) * (0.72 + 0.45 * top);
        vec2 c = vec2((h - 0.5) * (0.80 + 0.75 * up), size * 0.55 + (tall - 1.0) * up), off = (q - c) / size;
        float d = dot(off, off), body = (1.0 - smoothstep(0.25, 1.0, d)) * step(1e-4, own) * smoothstep(0.0, 0.04, own) * pow(1.0 - own, 1.15);
        clear *= 1.0 - 0.80 * body;
        face += off * body;
        weight += body;
    }
    face /= weight;
    float grain = cloud(p * 1.15 + vec2(seed * 9.0, -age * 1.6)) * 0.65 + cloud(q * 3.1 + seed) * 0.35, dense = 1.0 - clear;
    float a = smoothstep(0.02, 0.75, dense - (grain - 0.35) * (0.70 + 1.10 * age));
    float lamp = clamp(0.52 + 0.46 * face.y + 0.16 * face.x + (grain - 0.5) * 1.1, 0.0, 1.1);
    vec3 color = mix(mix(edge, mid, 0.6), mix(mid, vec3(1.0), 0.8), lamp) * (0.16 + 1.10 * day);
    return lit(color, a * 0.86, a * 0.86);
}

/** Ice that shoots over still water. It starts at the walls, where the water is coldest, and runs inward in needles. grown: 0..1 of the face. */
vec4 freezing(vec2 q, float grown, float seed, float p, vec3 mid) {
    float best = -9.0, own = 0.0, rib = 0.0;
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        vec2 f = turned(q, k * TAU / 4.0);
        float deep = 1.0 - f.y;
        for (int j = 0; j < 2; j++) {
            // Needles that lean each to its own side.
            float n = 5.0 + 6.0 * float(j), lean = (rand(k * 3.0 + float(j) + seed * 11.0) - 0.5) * 1.1, x = (f.x + deep * lean) * n * 0.5, id = floor(x), mid_ = abs(fract(x) - 0.5) * 2.0;
            float reach = grown * (0.75 + 1.15 * rand(id * 1.3 + k * 7.0 + float(j) * 3.0 + seed * 23.0)) * (1.0 - 0.25 * float(j)), in_ = reach * (1.0 - 0.80 * mid_) - deep;
            if (in_ > best) { best = in_; own = rand(id + k * 5.0 + float(j) * 13.0); }
            rib = max(rib, line(mid_ / n, 0.006, p) * step(0.0, reach - deep) * 0.8);
        }
    }
    float closed = smoothstep(0.86, 1.0, grown), ice = max(smoothstep(-p, p, best), closed), front = exp(-abs(best) * 26.0) * (1.0 - closed);
    float rime = smoothstep(0.35, 0.75, cloud(q * 1.1 + own * 3.0 + seed)), light_ = day + 0.10;
    vec3 seen = behind(vec2(own - 0.5, rime - 0.5) * 0.012);
    float white = 0.26 + 0.34 * rime + 0.20 * own;
    vec4 o = vec4(mix(seen, mix(mid, vec3(1.0), 0.55) * light_, white), 1.0) * ice;
    return o + lit(mix(mid, vec3(1.0), 0.8) * light_, (rib * 0.45 + front * 0.55) * max(ice, front), 0.0);
}

/** Ice that gives way. It breaks along its grain, every piece goes round and thin, and the water shines between them. grown: how much has melted. */
vec4 melting(vec2 q, float grown, float t, float seed, float p, vec3 mid, vec3 edge) {
    vec2 sway = vec2(cloud(q * 0.35 + vec2(t * 0.16, seed)), cloud(q * 0.35 + vec2(seed + 5.0, -t * 0.14))) - 0.5;
    vec2 c = plates(q * 1.45 + sway * 0.40 * grown + seed * 9.0);
    float left = 1.0 - grown * (0.80 + 0.45 * c.y), gone = 0.52 * (1.0 - left), light_ = day + 0.10;
    // The corners go first, so the pieces turn round.
    float in_ = c.x - gone + (smoke(q * 0.9 + seed * 5.0) - 0.5) * 0.10 * grown, ice = smoothstep(-1.5 * p, 1.5 * p, in_) * smoothstep(0.0, 0.12, left);
    float rim = exp(-max(in_, 0.0) * 13.0), wet = clamp(1.0 - abs(in_ + 0.03) * 22.0, 0.0, 1.0);
    vec2 wave = vec2(smoke(q * 0.8 + vec2(t * 0.45, 0.0)), smoke(q * 0.8 + vec2(3.0, -t * 0.4))) - 0.5;
    float glint = pow(clamp(1.0 - abs(cloud(q * 0.9 + wave * 0.9) - 0.5) * 8.0, 0.0, 1.0), 3.0) * smoothstep(0.05, 0.35, grown);
    vec3 water = behind(wave * 0.030) * mix(vec3(1.0), mix(edge, mid, 0.5), 0.35) + mix(mid, vec3(1.0), 0.5) * glint * 0.45 * light_;
    vec3 body = mix(behind(vec2(c.y - 0.5, 0.5 - c.y) * 0.02), mix(mid, vec3(1.0), 0.45) * light_, (0.30 + 0.35 * c.y) * clamp(left + 0.25, 0.0, 1.0)) + vec3(1.0) * (rim * 0.34 + wet * 0.20) * light_;
    return over(vec4(body, 1.0) * ice, vec4(water, 1.0) * 0.85 * smoothstep(0.0, 0.15, grown));
}

/** A thin place in a wall. Mana finds the grain of the stone and shines out of it, wider the more comes through. flow: 0..1. */
vec4 fissure(vec2 q, float flow, float t, float seed, float p, vec3 mid) {
    float a = 0.0, glow = 0.0;
    vec2 f = turned(q, seed * TAU);
    for (int i = 0; i < 3; i++) {
        float k = float(i), size = (0.42 + 0.50 * sqrt(flow)) * (1.0 - 0.30 * k);
        vec2 g = turned(f - vec2(0.0, 0.10 * k), k * 2.2 + rand(seed + k) * 0.8);
        float u = g.y / size, w_ = (smoke(vec2(g.y * 1.3 + k * 3.1, seed * 7.0)) - 0.5) * 0.55 + (smoke(vec2(g.y * 5.0, k + seed)) - 0.5) * 0.13;
        float off = abs(g.x - w_ * smoothstep(0.0, 0.25, abs(u) + 0.05 * k)), open = (0.008 + 0.030 * flow) * max(0.0, 1.0 - u * u) * (0.6 + 0.8 * smoke(vec2(g.y * 3.0 - t * 0.5, k)));
        float on = step(-1.0 + min(k, 1.0), u) * step(u, 1.0);
        a = max(a, line(off, open, p) * on);
        glow += exp(-off * (17.0 - 7.0 * flow)) * max(0.0, 1.0 - u * u) * on * 0.40;
    }
    float beat = 0.82 + 0.18 * mix(sin(t * 2.2 + seed * 9.0), 0.5, Calm);
    return (lit(mix(mid, vec3(1.0), 0.35 + 0.4 * flow), a * 1.1, a) + lit(mid, glow * (0.25 + 0.75 * flow), glow * 0.18)) * beat * smoothstep(1.0, 0.75, length(q));
}

/** Air over warm ground. It is not seen itself, only that it bends what is behind it. excess: 0..1 above the air. */
vec4 shimmer(vec2 p, float tall, float excess, float t, float seed, vec3 mid) {
    float up = p.y / tall, wide = 0.34 + 0.40 * up, side = 1.0 - smoothstep(wide * 0.35, wide, abs(p.x + (cloud(vec2(seed * 5.0, p.y * 0.35 - t * 0.35)) - 0.5) * 0.5));
    float a = side * smoothstep(0.0, 0.10, up) * pow(max(0.0, 1.0 - up), 0.8);
    vec2 q = vec2(p.x * 1.5, p.y * 0.75 - t * 1.15) + seed * 9.0;
    float n = cloud(q), n2 = cloud(q + vec2(0.07, 0.0)), m = cloud(q + vec2(0.0, 0.07));
    vec2 slope = vec2(n2 - n, m - n);
    vec3 seen = behind(slope * (0.012 + 0.030 * excess) * a);
    // Where the light is gathered it is a little brighter, as on the ground beside a fire.
    float gather = clamp((n - 0.5) * 1.6, -0.4, 0.7) * a, line_ = pow(clamp(1.0 - abs(n - 0.54) * 11.0, 0.0, 1.0), 2.0) * a;
    return vec4(seen * (1.0 + 0.22 * gather), 1.0) * smoothstep(0.02, 0.30, a) + lit(mix(mid, vec3(1.0), 0.55), line_ * (0.05 + 0.15 * excess) * (0.35 + 0.65 * day), 0.0);
}

void main() {
    vec4 head = texelFetch(Prims, ivec2(0, part), 0);
    vec4 tone = texelFetch(Prims, ivec2(1, part), 0);
    vec4 edge_ = texelFetch(Prims, ivec2(2, part), 0);
    vec4 w = texelFetch(Prims, ivec2(7, part), 0);
    int look = int(head.y + 0.5);
    float seed = head.z, light = head.w, heat = tone.a, dark = edge_.a;
    vec3 mid = tone.rgb, edge = edge_.rgb;
    vec4 o = vec4(0.0);
    float ground = worldAt(), here = 1.0 / gl_FragCoord.w;
    // The picture this is drawn into has no depth of its own.
    // Looks 42 to 44 find their own depth further down.
    if ((look < 42 || look > 44 && look < 48 || look >= 50) && here > ground + 0.012) discard;
    float across = abs(uv.y), far = length(uv);
    float px = max(length(vec2(dFdx(uv.y), dFdy(uv.y))), 1e-4);
    vec2 px2 = vec2(length(vec2(dFdx(uv.x), dFdy(uv.x))), px);
    float pix = max(max(px2.x, px2.y), 1e-4);

    if (FAMILY < 2 && (look < 10 || look == 40 || look == 41 || look == 60)) {
        // Ribbons. tail is 0 at the end that fades and 1 at the head.
        float time = w.z;
        float tail = clamp((along - w.x) / max(w.y - w.x, 1e-4), 0.0, 1.0);
        float ends = smoothstep(0.0, 0.25, tail) * smoothstep(0.0, 0.04, 1.0 - tail);
        if (look == 0) {
            // A strand of light.
            float core = line(across, 0.10, px);
            float glow = exp(-across * across * 11.0) * 0.55 + 0.25 * exp(-across * 3.2) * (1.0 - across);
            o = lit(mix(mid, vec3(1.0), 0.45 + 0.5 * heat), core, core * dark) + lit(mid, glow * (0.6 + heat), glow * 0.5 * dark) * (1.0 - core * 0.6);
            o *= ends;
        } else if (look == 1) {
            // Fire. Tongues tear loose from the tail and lean back.
            float n = cloud(vec2(run * 2.6 - time * 2.6 + seed * 9.0, uv.y * 0.6 + seed * 5.0));
            float m = smoke(vec2(run * 6.0 - time * 4.4, uv.y * 1.5 + seed * 3.0));
            float wide = mix(0.95, 0.62, tail) * (0.55 + 0.45 * sin(3.14159 * clamp(tail * 0.9 + 0.12, 0.0, 1.0)));
            float body = 1.0 - (across + (n - 0.5) * 1.5 * (1.15 - tail)) / wide;
            float f = body + (m - 0.5) * 0.55 - (1.0 - tail) * (1.0 - tail) * 0.55;
            float a = smoothstep(0.04, 0.26, f) * smoothstep(0.0, 0.22, tail);
            float hot = clamp(f * 1.15, 0.0, 1.0) * (0.4 + 0.6 * tail) + heat * 0.25;
            o = lit(ramp(edge, mid, hot), a * (0.75 + 0.75 * hot), a * dark * 0.9);
            o += lit(edge, exp(-across * 3.0) * 0.35 * tail * (1.0 - across), 0.0);
        } else if (look == 2) {
            // Frost: needles that grow aslant from a thin spine and stay where they are.
            float spine = line(across, 0.045, px);
            float cell = floor(run * 9.0 + seed * 7.0), q = fract(run * 9.0 + seed * 7.0);
            float needles = 0.0;
            for (int i = 0; i < 2; i++) {
                float id = cell - float(i), h = rand(id + seed), side = step(0.5, rand(id + 5.0)) * 2.0 - 1.0;
                float reach = (0.35 + 0.6 * h) * smoothstep(0.0, 0.5, tail);
                float y = uv.y * side, x = (q + float(i)) - y * 1.5 * step(0.0, y);
                needles += line(abs(x - 0.2), 0.05 * (1.0 - y / reach) + 0.012, px * 1.5) * step(0.0, y) * step(y, reach) * (0.5 + 0.5 * h);
            }
            float a = clamp(spine + needles, 0.0, 1.0);
            float haze = exp(-across * across * 7.0) * 0.20;
            o = (lit(mix(mid, vec3(1.0), 0.5 + 0.4 * spine), a * 1.05, a * dark) + lit(edge, haze, haze * 0.7)) * ends;
        } else if (look == 3) {
            // Water: a rope that swells into beads, clear in the middle and bright on its rim.
            float swell = 0.42 + 0.34 * sin(run * 11.0 - time * 5.0 + seed * 9.0) * mix(1.0, 0.45, tail) + 0.12 * sin(run * 23.0 - time * 7.0);
            swell *= smoothstep(0.0, 0.10, tail) * smoothstep(0.0, 0.03, 1.0 - tail);
            float x = uv.y / max(swell, 0.02), inside = line(abs(x), 1.0, px / max(swell, 0.02));
            float z = sqrt(max(0.0, 1.0 - x * x));
            vec3 seen = behind(vec2(0.0, -x * 0.022) + (cloud(vec2(run * 3.0 - time, seed)) - 0.5) * 0.012);
            float rim = pow(1.0 - z, 2.0), glint = pow(max(0.0, 1.0 - abs(x - 0.42) * 4.0), 3.0) * (0.6 + 0.4 * sin(run * 19.0 - time * 8.0));
            vec3 body = seen * mix(vec3(1.0), mid, 0.5) + edge * 0.45 + mid * (rim * 0.95 + 0.10) + vec3(1.0) * glint * 0.9;
            o = vec4(body, 1.0) * inside * 0.94;
        } else if (look == 4) {
            // Ink or thick smoke. It swallows light, so it is drawn as shade.
            float n = cloud(vec2(run * 1.7 - time * 0.9 + seed * 4.0, uv.y * 0.8 + seed * 9.0));
            float body = 1.0 - (across + (n - 0.5) * 1.6 * (1.1 - 0.6 * tail)) / 0.75;
            float a = smoothstep(0.0, 0.85, body) * ends * smoothstep(0.2, 0.6, n + 0.35 * tail);
            float rim = a * (1.0 - a) * 4.0;
            o = lit(mix(edge * 0.25, mid, 0.4 * rim), a * 0.3 + rim * 0.2, a * 0.92);
        } else if (look == 5) {
            // Lightning. The way is broken by the vertices, here is only its white-hot thread.
            float core = line(across, 0.055 + 0.05 * heat, px);
            float glow = exp(-across * 6.5) * 0.75 + 0.22 * exp(-across * across * 5.0) * (1.0 - across);
            float beat = mix(0.55 + 0.45 * rand(floor(time * 24.0) + seed * 7.0), 0.9, Calm);
            o = (lit(vec3(1.0, 1.0, 0.98), core * 1.2, core) + lit(mid, glow, glow * 0.5 * dark) * (1.0 - core)) * beat * smoothstep(0.0, 0.05, tail);
        } else if (look == 6) {
            // A vine: a round green stem with thorns, thinner where it is young.
            float wide = 0.26 * smoothstep(0.0, 0.35, 1.0 - tail) + 0.04;
            float x = uv.y / wide, inside = line(abs(x), 1.0, px / wide), z = sqrt(max(0.0, 1.0 - x * x));
            float cell = fract(run * 7.0 + seed), side = step(0.5, fract(floor(run * 7.0 + seed) * 0.5)) * 2.0 - 1.0;
            float y = uv.y * side, thorn = line(abs(cell - 0.5 - y * 0.25), 0.16 * (1.0 - y / 0.62), px * 2.0) * step(0.0, y) * step(y, 0.62);
            float bands = 0.85 + 0.15 * sin(run * 60.0 + uv.y * 6.0);
            vec3 stem = mix(edge * 0.55, mid, 0.25 + 0.65 * z * (0.55 + 0.45 * (x * 0.5 + 0.5))) * bands;
            float a = max(inside, thorn * 0.9);
            o = lit(stem, a * 0.9, a) + lit(mid, exp(-across * 4.0) * 0.22 * (1.0 - across), 0.0);
        } else if (look == 7) {
            // Air: a few hairlines that slide past each other, and the world bent between them.
            float a = 0.0;
            for (int i = 0; i < 4; i++) {
                float k = float(i), y = sin(run * (2.2 + k * 0.6) - time * (3.0 + k) + k * 2.1 + seed * 9.0) * 0.62;
                float d = abs(uv.y - y), gap = smoothstep(0.35, 0.6, smoke(vec2(run * 0.9 - time * 2.4 + k * 3.7, k * 1.9 + seed)));
                a += line(d, 0.018, px) * gap + exp(-d * 16.0) * 0.16 * gap;
            }
            a *= ends;
            float bow = (1.0 - across * across) * ends * 0.8;
            o = vec4(behind(vec2(sin(run * 9.0 - time * 7.0) * 0.006, uv.y * 0.012)), 1.0) * bow;
            o = over(lit(mix(mid, vec3(1.0), 0.55), a * 0.9, a * 0.55), o);
        } else if (look == 8) {
            // Time: the same mark left behind at even steps. Each stands still and only grows old.
            float q = fract(run * 5.0), id = floor(run * 5.0), age = 1.0 - tail;
            float bar = line(abs(q - 0.5) - 0.03, 0.05, px * 2.0) * line(across, 0.75 - 0.35 * age, px);
            float ring = line(abs(length(vec2((q - 0.5) * 1.3, uv.y * 0.75)) - 0.36), 0.035, px * 1.4);
            float a = max(bar * 0.9, ring) * pow(tail, 1.4);
            float thread = line(across, 0.025, px) * 0.6 * ends;
            o = lit(mix(mid, vec3(1.0), 0.35 + 0.4 * tail), max(a, thread), max(a, thread) * dark) + lit(mid, exp(-across * 3.5) * 0.18 * tail * (1.0 - across), 0.0);
        } else if (look == 60) {
            // Mana on its way: fine threads that wind about each other, and brighter grains that the stream carries along.
            // It spreads and pales as it mixes with what is there already. heat: how much flows.
            float a = 0.0, glow = 0.0, gone = along * along;
            for (int i = 0; i < 4; i++) {
                float k = float(i), wide = 0.10 + 0.62 * sqrt(along), y = sin(run * (3.1 + k * 0.8) - time * (1.6 + 0.5 * k) + k * 1.9 + seed * 9.0) * wide * (0.45 + 0.18 * k);
                y += (smoke(vec2(run * 1.1 - time * 0.6 + k * 2.7, seed * 5.0 + k)) - 0.5) * wide;
                float d = abs(uv.y - y), here_ = step(k, 1.0 + 3.0 * heat), x = fract(run * 1.9 - time * (1.3 + 0.25 * k) + k * 0.37 + seed) - 0.5;
                float grain_ = exp(-(x * x * 90.0 + d * d * 55.0));
                a += (line(d, 0.012 + 0.016 * (1.0 - along), px) * (0.26 + 0.22 * heat) + grain_ * 0.80) * here_;
                glow += exp(-d * 6.5) * 0.20 * here_;
            }
            a *= 1.0 - gone;
            glow *= (1.0 - gone) * (1.0 - across * across);
            o = (lit(mix(mid, vec3(1.0), clamp(0.12 + 0.35 * a, 0.0, 0.7)), a, a * 0.6) + lit(mid, glow * (0.8 + 0.8 * heat), glow * 0.45)) * smoothstep(0.0, 0.03, along) * smoothstep(0.0, 0.2, 1.0 - along);
        } else if (look == 40) {
            // A shaft of light: a thread, the air it lights up, and brighter stretches that run the way the light goes.
            float air = cloud(vec2(run * 0.55 - time * 0.05, uv.y * 0.22 + seed * 5.0)), hair = smoke(vec2(run * 0.35 + seed, uv.y * 1.3 + seed * 3.0));
            float q = fract(run * 0.16 - time * 1.5 + seed) - 0.5, crest = exp(-q * q * 70.0) * (1.0 - Calm);
            float core = line(across, 0.075 + 0.05 * crest, px);
            float glow = exp(-across * across * 26.0) * 0.60 + exp(-across * across * 5.0) * (1.0 - across) * (0.10 + 0.42 * air) + 0.16 * smoothstep(0.5, 0.8, hair) * (1.0 - across);
            float power = 0.35 + 0.65 * heat;
            glow *= power + 0.7 * crest;
            o = lit(mix(mid, vec3(1.0), 0.75), core * (power + 0.3), core * 0.8) + lit(mix(mid, vec3(1.0), 0.25 * crest), glow, glow * 0.45 * dark) * (1.0 - core * 0.7);
        } else if (look == 41) {
            // Heat on its way: the air shakes over it, and its glow runs in points toward the colder end.
            float shake = cloud(vec2(run * 3.0 - time * 1.6, uv.y * 0.8 + seed * 7.0)) - 0.5;
            float bow = (1.0 - across * across) * ends;
            vec4 air = vec4(behind(vec2(shake * 0.014, shake * 0.010)), 1.0) * bow * 0.8;
            float q = fract(run * 5.0 + across * 0.75 - time * 2.6 + seed), tip = smoothstep(0.30, 0.90, q) * (1.0 - smoothstep(0.90, 0.99, q));
            float wide = 0.62 + 0.25 * shake, body = smoothstep(wide, wide * 0.35, across), spine = exp(-across * across * 60.0);
            float hot = clamp(0.22 + 0.55 * tip + 0.45 * spine + heat * 0.35 + shake * 0.5, 0.0, 1.0);
            float a = body * (0.30 + 0.70 * tip + 0.5 * spine) * ends;
            o = over(lit(ramp(edge, mid, hot), a * (0.65 + 0.75 * hot), a * 0.75), air) + lit(mix(edge, mid, 0.5), exp(-across * 3.2) * (1.0 - across) * 0.35 * ends, 0.0);
        } else {
            // Space: straight pieces, each put down a little beside the last, with nothing between them.
            float id = floor(run * 3.0 + seed * 3.0), q = fract(run * 3.0 + seed * 3.0), shift = (rand(id + seed) - 0.5) * 1.1;
            float d = abs(uv.y - shift), piece = smoothstep(0.02, 0.05, q) * smoothstep(0.02, 0.05, 0.82 - q);
            float core = line(d, 0.05, px) * piece, caps = line(abs(abs(q - 0.42) - 0.38), 0.012, px) * line(d, 0.22, px);
            float glow = exp(-d * 9.0) * 0.4 * piece;
            vec4 pane = vec4(behind(vec2(shift * 0.03, 0.02 * shift)), 1.0) * line(d, 0.30, px * 3.0) * piece * 0.85;
            o = (over(lit(mix(mid, vec3(1.0), 0.6), max(core, caps), max(core, caps) * dark), pane) + lit(mid, glow, 0.0)) * ends;
        }
    } else if ((FAMILY == 0 || FAMILY == 2 || FAMILY == 3) && look > 41 && look < 45) {
        // Around somebody: a band, a barrier, and what lies on the ground about them. Each finds its own place in the picture.
        vec4 c = texelFetch(Prims, ivec2(3, part), 0), f = texelFetch(Prims, ivec2(5, part), 0), g = texelFetch(Prims, ivec2(6, part), 0);
        float grain = length(dFdx(normalize(at)));
        if (FAMILY != 3 && look < 44) o = around(look, c.xyz, f, g, w, seed, here, ground, grain, mid, edge);
        else if (FAMILY != 2 && f.y < 1.5) o = reach(c.xyz, f, g, w, seed, here, ground, grain, mid, edge);
        else if (FAMILY != 2) o = gaze(c.xyz, f, g, w, grain, mid) * smoothstep(-0.02, 0.02, ground - here);
    } else if ((FAMILY == 0 || FAMILY == 4) && look == 48) {
        o = spire(ground * length(at) / here, length(dFdx(normalize(at))), mid);
    } else if ((FAMILY == 0 || FAMILY == 4) && look == 49) {
        vec4 c = texelFetch(Prims, ivec2(3, part), 0), axis = texelFetch(Prims, ivec2(4, part), 0), f = texelFetch(Prims, ivec2(5, part), 0);
        o = stone(c.xyz, axis.xyz, f, seed, ground * length(at) / here, length(dFdx(normalize(at))), mid, edge);
    } else if ((FAMILY == 0 || FAMILY == 5) && look >= 50) {
        // Quiet things that happen to one block. Bodies stand on uv.y = -1, flat ones fill a square of their own size.
        float t = w.x, grown = w.y, size = texelFetch(Prims, ivec2(3, part), 0).w;
        vec2 up = vec2(uv.x, (uv.y + 1.0) * along);
        if (look == 50) o = plume(up * 1.4, 2.8 * along, grown, w.z, seed, mid, edge);
        else if (look == 51) o = fissure(uv, heat, t, seed, pix, mid);
        else if (look == 52) o = freezing(uv, grown, seed, pix, mid);
        else if (look == 53) o = melting(uv, grown, t, seed, pix, mid, edge);
        else if (look == 54) o = frost(uv * size, size * 1.4, grown * heat, w.z, t, seed, pix * size, 1.0, mid);
        else o = shimmer(up, 2.0 * along, heat, t, seed, mid);
    } else if ((FAMILY == 0 || FAMILY == 6) && look == 45) {
        // A body of fire or dust that boils. Its tops cool first, the gaps between them stay hot, and it goes out in holes.
        float t = w.x, grown = w.y, z = sqrt(max(0.0, 1.0 - far * far));
        vec2 q = uv / (0.65 + 0.75 * z) * (1.0 - 0.22 * grown) + vec2(0.0, -t * 0.22) + seed * 7.0;
        vec2 bent = vec2(smoke(q * 0.9 + 3.1), smoke(q * 0.9 + 8.7)) - 0.5;
        float big = cloud(q * 0.62 + bent * 0.35), lump = abs(cloud(q * 1.15 + bent * 0.6 + 5.0) * 2.0 - 1.0), small = abs(smoke(q * 3.3 + bent) * 2.0 - 1.0);
        float tops = clamp(sqrt(lump) * 0.95 + small * 0.25, 0.0, 1.0);
        float f = 0.56 + (big - 0.5) * 0.75 + 0.20 * tops - far;
        float left = 1.0 - grown, holes = smoothstep(grown * 1.25 - 0.42, grown * 1.25 - 0.20, big * 0.55 + tops * 0.45 + 0.25 * f);
        float a = smoothstep(0.0, 0.09, f) * holes * smoothstep(1.0, 0.86, far);
        float gaps = 1.0 - smoothstep(0.10, 0.75, tops), hot = left * (0.20 + 0.62 * gaps + 0.42 * clamp(f, 0.0, 0.6) * (0.5 + gaps)) + 0.75 * exp(-t * 14.0) + heat * left;
        float lamp = 0.45 + 0.35 * tops + 0.35 * uv.y;
        vec3 soot = mix(edge * 0.35, edge, lamp);
        o = lit(mix(soot, ramp(edge, mid, hot), smoothstep(0.10, 0.34, hot)), a * mix(lamp, 0.62 + 0.95 * hot, smoothstep(0.1, 0.34, hot)), a * mix(0.55, 0.95, smoothstep(0.05, 0.4, hot)) * (0.35 + 0.65 * left));
        o += lit(mix(edge, mid, 0.5), pow(max(0.0, 1.0 - far), 2.0) * 0.5 * left * left, 0.0) * (1.0 - a);
        // Whoever stands beside it or in it looks through it: it must never fill the view.
        vec4 ball = texelFetch(Prims, ivec2(3, part), 0);
        o *= mix(0.22, 1.0, smoothstep(0.7, 2.0, length(ball.xyz) / max(ball.w, 0.01)));
    } else if ((FAMILY == 0 || FAMILY == 6) && look == 46) {
        // How far a blast reached. Its edge is drawn on whatever really stands at that distance, and what it leaves
        // lies on the ground inside. Between them is a thin skin, so nothing is hidden.
        float t = w.x, left = 1.0 - w.y, size = texelFetch(Prims, ivec2(3, part), 0).w, last = texelFetch(Prims, ivec2(4, part), 0).w, floor_ = texelFetch(Prims, ivec2(4, part), 0).y;
        vec3 mid_ = texelFetch(Prims, ivec2(3, part), 0).xyz, spot = at * (ground / here), off = spot - mid_, way = normalize(at);
        int what = int(w.z + 0.5);
        float d = length(off), after = size - d, fine = max(length(fwidth(at)) * ground / here, 1e-3);
        float in_ = line(d, size, fine), age = clamp(after / max(last, 0.1), 0.0, 1.0);
        // Which way the surface faces, so that a wall is marked as cleanly as the ground.
        vec3 face = abs(normalize(cross(dFdx(spot), dFdy(spot)) + 1e-9));
        vec2 f = mix(mix(off.xy, off.zy, step(face.z, face.x)), off.xz, step(max(face.x, face.z), face.y));
        float r = length(f), an = atan(f.y, f.x) + 3.14159;
        vec2 ray = f / max(r, 0.01); // the way outward, which has no seam
        float rough = cloud(f * 0.55 + seed * 5.0) - 0.5, rim = 0.0, m = 0.0, hide = 0.0;
        vec3 paint = mid;
        vec4 under = vec4(0.0);
        // The edge itself: a line at exactly that distance and a tail behind it.
        float edge_line = line(abs(after - 0.030), 0.030, fine) + exp(-max(after, 0.0) * 3.2) * 0.34;
        if (in_ > 0.0) {
            if (what == 1) {
                // Fire: the ground glows in its cracks and is charred between them.
                float crack = pow(clamp(1.0 - abs(cloud(f * 0.75 + seed * 3.0) - 0.5) * 8.0, 0.0, 1.0), 2.0), lick = cloud(ray * 6.5 + vec2(after * 0.4, after * 1.2 - t * 1.5)), tongue = smoothstep(0.10, 0.45, lick - after * (0.55 + 1.3 * (1.0 - left)) + 0.12);
                float hot = clamp(left * 1.15 - 0.45 * age, 0.0, 1.0);
                m = max(crack * hot * 0.9, tongue * 0.85 * left);
                paint = ramp(edge, mid, 0.16 + 0.42 * hot * crack + 0.50 * tongue * left);
                hide = smoothstep(-0.10, 0.30, 0.55 - age + rough) * 0.62 * smoothstep(0.0, 0.5, left) * smoothstep(0.0, 0.5, after) + m * 0.5;
            } else if (what == 2) {
                // Ice: plates of frost, each with a tone of its own.
                vec2 warp = vec2(rough, cloud(f * 0.55 + 9.0) - 0.5), c = plates(f * 0.95 + warp * 1.1 + seed * 9.0), c2 = plates(f * 3.1 + c.y * 7.0);
                float cut = line(c.x, 0.018, fine), hair = line(c2.x, 0.030, fine * 3.0) * 0.30, haze = 0.14 + 0.22 * c.y + 0.16 * c2.y * step(0.35, c.y);
                float rime = smoothstep(0.42, 0.62, cloud(ray * 5.0 + r * 0.25)) * age;
                m = (cut * 0.55 + hair + haze * (1.3 - 0.6 * rime)) * smoothstep(0.0, 0.25, left);
                paint = mix(mid, vec3(0.92, 0.97, 1.0), 0.35 + 0.4 * cut);
                hide = clamp(m * 1.15, 0.0, 0.85);
            } else if (what == 4) {
                // Water: a sheet that runs outward in waves and bends the ground under it.
                float ph = after * 5.5 - t * 3.0, h = sin(ph + rough * 3.0), crest = pow(max(0.0, h), 6.0);
                float net = pow(clamp(1.0 - abs(cloud(f * 0.9 + vec2(t * 0.25, -t * 0.2)) - 0.5) * 7.0, 0.0, 1.0), 2.0);
                under = vec4(behind(vec2(h, cos(ph)) * 0.006 * left) * mix(vec3(1.0), 0.45 + 0.55 * mid, 0.55), 1.0) * 0.85 * smoothstep(0.0, 0.35, left);
                m = (crest * 0.35 + net * 0.40 + 0.5 * exp(-after * 3.5) * smoothstep(0.35, 0.65, rough + 0.5)) * left;
                paint = mix(mid, vec3(1.0), 0.45);
                hide = m * 0.5;
            } else if (what == 6) {
                // Earth: the ground is shaken into plates that settle again.
                vec2 warp = vec2(rough, cloud(f * 0.55 + 9.0) - 0.5) + (smoke(f * 2.3) - 0.5) * 0.18, c = plates(f * (0.55 + 0.9 / max(last, 1.0)) + warp * 0.9 + seed * 9.0);
                float open = (0.008 + 0.050 * smoothstep(0.0, 0.6, left)) * (0.35 + 0.95 * age) * (0.5 + 1.2 * cloud(f * 1.3)), crack = line(c.x, open, fine), lip = exp(-max(0.0, c.x - open) * 14.0) * (1.0 - crack);
                hide = (crack * 0.88 + (0.10 + 0.34 * c.y + 0.12 * lip) * (1.0 - crack)) * smoothstep(0.0, 0.45, left);
                m = (lip * 0.16 + 0.10 * c.y + 0.05) * (1.0 - crack) * left;
                paint = mix(edge, mid, 0.8);
            } else if (what == 7) {
                // Lightning: burned-in branches that run to the edge.
                float b = branches(an, r, 7.0, 1.3, seed, fine);
                m = b * (0.25 + 1.0 * left * left) * smoothstep(0.0, 0.2, left);
                paint = mix(mid, vec3(1.0), b * left);
                hide = b * 0.6 * left;
            } else if (what == 9) {
                // Space: the world's own lattice comes to light and is drawn to the middle.
                vec3 g = off * (1.0 + 0.9 * left * left * exp(-d * d / max(last * last * 0.18, 0.1)));
                vec3 far_ = abs(fract(g + 0.5) - 0.5), lines = (1.0 - smoothstep(vec3(0.016), vec3(0.016 + 1.5 * fine), far_)) * (1.0 - smoothstep(vec3(0.7), vec3(0.95), face));
                float net = max(lines.x, max(lines.y, lines.z));
                m = net * (0.40 + 0.6 * exp(-after * 0.8)) * smoothstep(0.0, 0.5, left);
                paint = mix(mid, vec3(1.0), 0.35);
                hide = net * 0.5 * left;
            } else if (what == 0) {
                // Arcane: writing that stands along the edge.
                float n = floor(last * 9.0 + 6.0), x = an / TAU * n, id = floor(x), q = fract(x), row = after - 0.22, tall = 0.10 + 0.22 * rand(id + seed);
                float sign_ = line(abs(q - 0.5) * TAU / n * r, 0.020, fine) * step(0.0, row) * step(row, tall);
                sign_ = max(sign_, line(abs(row - tall * rand(id + 4.0)), 0.018, fine) * step(abs(q - 0.5), 0.30) * step(0.25, rand(id + 2.0)));
                m = (sign_ + line(abs(row - 0.42), 0.014, fine) * 0.8 + line(abs(row + 0.06), 0.010, fine) * 0.5) * smoothstep(0.0, 0.4, left);
                paint = mix(mid, vec3(1.0), 0.45);
                hide = m * 0.6;
            } else if (what == 8) {
                // Time: twelve hours, and rings that stand where the edge stood before.
                float x = an / TAU * 12.0, off_ = abs(fract(x + 0.5) - 0.5) * TAU / 12.0 * r, ring = abs(fract(d / max(last, 0.1) * 6.0) - 0.5);
                m = (line(off_, 0.022, fine) * step(0.62 * last, d) + line((0.5 - ring) * last / 6.0, 0.018, fine) * 0.7) * smoothstep(0.0, 0.5, left);
                paint = mix(mid, vec3(1.0), 0.35);
                hide = m * 0.55;
            } else if (what == 12) {
                // Nature: runners through moss.
                float moss = smoothstep(0.46, 0.66, cloud(f * 0.8 + seed * 5.0) + 0.12 * (1.0 - age)), b = branches(an, r, 5.0, 2.6, seed, fine);
                m = (moss * 0.38 + b * 0.7) * smoothstep(0.0, 0.5, left);
                paint = mix(edge, mid, 0.55 + 0.45 * b);
                hide = (moss * 0.5 + b * 0.8) * smoothstep(0.0, 0.5, left);
            } else if (what == 13) {
                // Sound: dust on the ground gathers in the still lines of the wave.
                float still = pow(0.5 + 0.5 * cos(d * 7.0) * cos(an * 6.0), 8.0) + pow(0.5 + 0.5 * cos(d * 7.0 - t * 10.0), 14.0) * exp(-after * 0.8);
                m = still * 0.55 * left;
                paint = mix(mid, vec3(1.0), 0.3);
                hide = m * 0.5;
            } else if (what == 10) {
                // Light: everything it falls on is bright, with the shadow of a grating.
                float ray = smoothstep(0.42, 0.75, smoke(ray * 5.0 + seed * 5.0)) * (1.0 - age * 0.2);
                m = (0.10 + 0.34 * ray) * left * left;
                paint = mix(mid, vec3(1.0), 0.4);
            } else if (what == 5) {
                // Air: long strokes swept round and outward.
                float stroke = smoothstep(0.58, 0.78, smoke(turned(ray, r * 0.35 - t * 1.6) * 3.5 + r * 0.12));
                m = stroke * 0.32 * left;
                paint = mix(mid, vec3(1.0), 0.5);
                under = vec4(behind(vec2(rough, -rough) * 0.014 * left), 1.0) * 0.8 * left;
            } else {
                // Void and dark take the light out of the ground. Nothing is left of the void's but its edge.
                float wisp = smoothstep(0.30, 0.62, cloud(turned(ray, r * 0.30) * 3.0 + r * 0.12 + t * 0.4));
                hide = (0.30 + 0.45 * wisp) * smoothstep(0.0, 0.6, left) * (1.0 - 0.35 * age);
                m = 0.10 * wisp * left;
            }
        }
        float edge_tone = what == 6 || what == 11 || what == 1 ? 0.35 : 1.0;
        // Air and sound are little more than this skin. Stone, fire and the dark hardly have one.
        float thick = 0.30 * step(1.5, float(what)) * step(float(what), 4.5) + step(4.5, float(what)) * step(float(what), 5.5) + step(12.5, float(what)) + 0.22 * step(6.5, float(what)) * step(float(what), 12.5) + 0.25 * step(float(what), 0.5);
        o = over(lit(paint, m, hide), under) * in_;
        o = over(lit(mix(mid, vec3(1.0), 0.35), edge_line * edge_tone * (0.25 + 0.75 * left) * smoothstep(0.0, 0.12, left), edge_line * 0.45 * dark * left) * in_, o);
        // The skin of the ball where the world does not stand in the way, first its far side and then the near one.
        float along_ = dot(way, mid_), beside = sqrt(max(0.0, dot(mid_, mid_) - along_ * along_)), wall = length(spot);
        if (beside < size) {
            float deep = sqrt(size * size - beside * beside), skin = pow(1.0 - deep / size, 4.0), fade = left * left * (0.35 + 0.65 * exp(-t * 4.0));
            float side_ = line(beside, size, max(length(fwidth(at)) / here * max(along_, 0.1), 1e-3));
            for (int i = 0; i < 2; i++) {
                float s = along_ + deep * (1.0 - 2.0 * float(i)), seen_ = step(0.0, s) * step(s, wall) * side_;
                if (seen_ <= 0.0) continue;
                // The last stretch before the ground or a body fades.
                seen_ *= clamp((wall - s) * 5.0, 0.0, 1.0);
                vec3 n = (way * s - mid_) / size;
                float high = n.y * size + floor_;
                vec2 round_ = normalize(n.xz + 1e-4), bow = (mat3(ModelViewMat) * n).xy;
                o = over(vec4(behind(-bow * skin * 0.030 * left), 1.0) * seen_ * skin * left * exp(-t * 3.0) * 0.9, o);
                o = over(lit(mix(mid, vec3(1.0), 0.35 * skin), seen_ * fade * thick * (skin * 0.75 + 0.02), seen_ * fade * thick * skin * 0.35 * dark), o);
                if (what == 1) {
                    // Flames stand along the edge.
                    float tall = size * (0.10 + 0.50 * cloud(round_ * 1.9 + seed * 5.0 + t * 0.5)) * exp(-t * 1.9);
                    float f_ = 1.0 - high / tall + (cloud(round_ * 3.4 + vec2(high * 0.35, high * 1.3 - t * 3.6)) - 0.5) * 1.9, a = smoothstep(0.10, 0.55, f_) * smoothstep(0.0, 0.35, left) * seen_;
                    o = over(lit(ramp(edge, mid, clamp(f_ * 0.62, 0.0, 0.85)), a * 0.95, a * 0.55), o);
                } else if (what == 2) {
                    vec2 c = plates(n.xz / (1.0 + abs(n.y)) * size * 2.0 + seed * 5.0);
                    float a = (line(c.x, 0.020, 0.02) * 0.55 + 0.20 * c.y) * seen_ * exp(-t * 6.0);
                    o = over(lit(mix(mid, vec3(1.0), 0.4), a, a * 0.5), o);
                } else if (what == 4) {
                    // A wall of water runs outward, leans over and falls.
                    float up_ = cloud(round_ * 2.3 + seed * 5.0 + t * 0.3), tall = size * (0.10 + 0.62 * up_) * (1.0 - smoothstep(0.12, 0.85, t)) + 0.01;
                    float fall = cloud(vec2(atan(n.z, n.x) * 2.5, high * 0.5 + t * 1.6)), a = line(high, tall, 0.05) * seen_ * smoothstep(0.0, 0.10, t);
                    float foam = exp(-(tall - high) * 5.0) * smoothstep(0.35, 0.60, fall) + 0.5 * exp(-(tall - high) * 16.0), vein = pow(clamp(1.0 - abs(fall - 0.5) * 7.0, 0.0, 1.0), 2.0);
                    vec3 water = behind(vec2(fall - 0.5, up_ - 0.5) * 0.05) * mix(vec3(1.0), mid, 0.60) * 0.85 + edge * 0.30 + mid * (0.10 + 0.35 * vein) + foam * 0.75;
                    o = over(vec4(water, 1.0) * a * 0.86, o);
                } else if (what == 6) {
                    // Earth is torn up along the edge.
                    float dirt = cloud(round_ * 3.6 + vec2(high * 0.3, high * 0.9 - t * 1.1)), tall = size * (0.08 + 0.62 * cloud(round_ * 2.1 + seed * 7.0)) * (0.3 + 0.7 * smoothstep(0.0, 0.25, t));
                    float a = smoothstep(0.05, 0.75, 1.0 - high / tall + (dirt - 0.5) * 1.9) * smoothstep(0.35, 0.95, left) * seen_;
                    o = over(lit(mix(edge * 0.7, mid, smoothstep(0.3, 0.75, dirt)), a * 0.62, a * 0.86), o);
                } else if (what == 7) {
                    float b = branches(atan(n.z, n.x) + 3.14159, acos(clamp(n.y, -1.0, 1.0)) * size, 5.0, 1.6, seed + 0.4, 0.02) * seen_ * exp(-t * 3.2);
                    o = over(lit(mix(mid, vec3(1.0), b), b * 0.9, b * 0.5), o);
                } else if (what == 9) {
                    vec3 g = abs(fract(n * size + 0.5) - 0.5), lines = (1.0 - smoothstep(vec3(0.012), vec3(0.035), g / max(sqrt(1.0 - n * n), 0.15))) * (1.0 - smoothstep(vec3(0.85), vec3(0.97), abs(n)));
                    float net = max(lines.x, max(lines.y, lines.z)) * seen_ * fade * 0.40;
                    o = over(lit(mix(mid, vec3(1.0), 0.3), net, net * 0.5), o);
                }
            }
        }
    } else if ((FAMILY == 0 || FAMILY == 6) && look == 47) {
        // A drawn figure that comes apart. Every piece keeps its share of the lines, turns and drifts off.
        float t = w.x, grown = w.y, count = w.z;
        vec2 p = uv * 2.0;
        for (int i = 0; i < 9; i++) {
            float k = float(i), ring_ = step(0.5, k), own = rand(k + seed * 11.0), a0 = (k + 0.7 * own) * TAU / 8.0;
            vec2 home = vec2(cos(a0), sin(a0)) * ring_ * (0.55 + 0.2 * own);
            vec2 q = turned(p - home * (1.0 + grown * (0.55 + 0.9 * own)), (own - 0.5) * 3.2 * grown) + home;
            float gap = 9.0;
            for (int j = 0; j < 9; j++) {
                float l = float(j), own2 = rand(l + seed * 11.0), a1 = (l + 0.7 * own2) * TAU / 8.0;
                vec2 other = vec2(cos(a1), sin(a1)) * step(0.5, l) * (0.55 + 0.2 * own2), apart = other - home;
                if (j != i) gap = min(gap, dot(0.5 * (home + other) - q, normalize(apart)));
            }
            float r = length(q), fit = smoothstep(0.0, pix * 3.0, gap - 0.02 * grown) * step(r, 1.0);
            if (fit > 0.0) {
                float d1 = polygon(turned(q, t * 0.2) / 0.85, count, 2.0) * 0.85, d2 = polygon(q / 0.42, 3.0, 1.0) * 0.42;
                float a = line(abs(r - 0.95), 0.016, pix * 2.0) + line(abs(r - 0.86), 0.008, pix * 2.0) * 0.7 + line(d1, 0.013, pix * 2.0) + line(d2, 0.013, pix * 2.0);
                float split = line(abs(gap - 0.02 * grown), 0.012, pix * 2.0) * step(r, 0.97), glow = exp(-min(d1, abs(r - 0.95)) * 18.0) * 0.22 + 0.05;
                float gone = 1.0 - smoothstep(0.35 + 0.5 * own, 0.65 + 0.5 * own, grown);
                o += (lit(mix(mid, vec3(1.0), 0.5), min(a, 1.0), min(a, 1.0) * dark) + lit(mix(mid, vec3(1.0), 0.75), split * (1.0 - 0.6 * grown), split * 0.5) + lit(mid, glow, glow * 0.6 * dark)) * fit * gone;
            }
        }
    } else if ((FAMILY == 0 || FAMILY == 7) && look < 20) {
        // Small pieces. along is how much of its life has gone.
        float fade = smoothstep(0.0, 0.08, along) * (1.0 - smoothstep(0.55, 1.0, along));
        float turn = (rnd.w - 0.5) * 2.0;
        if (look == 10) {
            // An ember: cools as it goes.
            float core = exp(-far * far * 22.0), soft = pow(max(0.0, 1.0 - far), 2.0);
            float cool = clamp(1.0 - along * 1.25, 0.0, 1.0);
            o = lit(ramp(edge, mid, cool + heat * 0.4), core * 1.5 + soft * 0.30, core * dark) * fade;
        } else if (look == 11) {
            // A shard of ice: flat faces, one of them catching the light.
            vec2 q = vec2(uv.x * 2.4, uv.y);
            float d = abs(q.x) + abs(q.y + 0.18 * sign(q.y)) * 0.92 - 0.86;
            float a = line(d, 0.0, pix * 2.2), ridge = line(abs(q.x + q.y * 0.18), 0.05, pix * 2.0);
            float face = 0.40 + 0.35 * step(0.0, q.x) + 0.25 * step(0.25, q.y + q.x * 0.4);
            float flash = pow(max(0.0, sin(along * 9.0 + rnd.z * 20.0)), 12.0) * (1.0 - Calm);
            o = lit(mix(edge, mid, face) + vec3(0.55) * ridge + vec3(0.8) * flash, a * 0.95, a * 0.82) * (1.0 - smoothstep(0.7, 1.0, along));
            o += lit(mid, 0.16 * pow(max(0.0, 1.0 - far), 2.0), 0.0) * fade;
        } else if (look == 12) {
            // A drop: a lens with a bright edge below and a glint above.
            float r = length(vec2(uv.x * 1.25, uv.y)), a = line(r, 0.8, pix * 1.4), z = sqrt(max(0.0, 1.0 - r * r * 1.5));
            vec3 seen = behind(-uv * 0.02 * (1.0 - z));
            float rim = pow(1.0 - z, 2.0), glint = exp(-dot(uv - vec2(-0.25, 0.32), uv - vec2(-0.25, 0.32)) * 40.0);
            o = vec4(seen * mix(vec3(1.0), mid, 0.45) + mid * (rim * 0.9 + 0.10) + edge * 0.45 + glint, 1.0) * a * 0.92 * (1.0 - smoothstep(0.75, 1.0, along));
        } else if (look == 13) {
            // A chip of stone with sharp corners, lit from above.
            float an = atan(uv.y, uv.x) + rnd.x * 6.0, sides = 5.0 + floor(rnd.y * 2.99);
            float r = cos(floor(0.5 + an / TAU * sides) * TAU / sides - an) * far;
            float a = line(r, 0.62, pix * 1.3);
            float face = floor(an / TAU * sides) / sides, shade = 0.42 + 0.5 * rand(face * 7.0 + rnd.z) + 0.22 * uv.y;
            float grain = 0.8 + 0.4 * smoke(uv * 1.7 + rnd.xy * 9.0);
            float vein = line(abs(uv.x * 0.6 + uv.y - (rnd.w - 0.5) * 0.4), 0.045, pix) * heat;
            o = lit(mix(edge, mid, shade) * grain * shade + mid * vein * 1.6, a, a) * (1.0 - smoothstep(0.82, 1.0, along));
        } else if (look == 14) {
            // A leaf that turns over as it falls.
            float flip = cos(along * (9.0 + 8.0 * rnd.y) + rnd.z * 6.0);
            vec2 q = vec2(uv.x / max(abs(flip), 0.12), uv.y);
            float wide = 0.46 * (1.0 - q.y * q.y) * (1.0 - 0.35 * q.y), a = line(abs(q.x), wide, pix * 2.0) * step(abs(q.y), 0.98);
            float rib = line(abs(q.x), 0.035, pix), veins = line(abs(fract(q.y * 3.0 - abs(q.x) * 1.6) - 0.5), 0.05, pix * 3.0) * 0.35;
            vec3 c = mix(edge, mid, 0.55 + 0.35 * step(0.0, flip) - 0.2 * step(0.0, q.x));
            o = lit(mix(c, vec3(0.95, 1.0, 0.7), rib * 0.6 + veins * 0.4), a * 0.95, a) * (1.0 - smoothstep(0.8, 1.0, along));
        } else if (look == 15) {
            // A puff.
            float n = cloud(uv * 0.75 + rnd.xy * 11.0 + vec2(0.0, -along * 0.5));
            float a = smoothstep(1.0, 0.1, far + (n - 0.5) * 1.1) * smoothstep(0.0, 0.12, along) * pow(1.0 - along, 1.4);
            float rim = a * (1.0 - a) * 4.0 * smoothstep(0.6, 1.0, dark);
            o = lit(mix(edge, mid, clamp(n * 0.9 + uv.y * 0.15 + 0.3 * rim, 0.0, 1.0)), a * (0.42 + heat) + 0.2 * rim, a * dark);
        } else if (look == 16) {
            // A streak along its way.
            float body = line(abs(uv.x), 0.16 * (1.0 - abs(uv.y)), pix) + 0.4 * exp(-abs(uv.x) * 6.0) * pow(max(0.0, 1.0 - abs(uv.y)), 1.5);
            float flick = mix(step(0.25, rand(floor(along * 14.0) + rnd.x * 50.0)), 1.0, Calm);
            o = lit(mix(mid, vec3(1.0), 0.6 * exp(-abs(uv.x) * 9.0)), body * flick, body * 0.6 * dark * flick) * fade;
        } else if (look == 17) {
            // A star: four thin points.
            float rays = exp(-abs(uv.x) * 26.0) * pow(max(0.0, 1.0 - abs(uv.y)), 3.0) + exp(-abs(uv.y) * 26.0) * pow(max(0.0, 1.0 - abs(uv.x)), 3.0);
            float core = exp(-far * far * 60.0);
            float wink = mix(0.55 + 0.45 * sin(along * 20.0 + rnd.x * 30.0), 0.85, Calm);
            o = lit(mix(mid, vec3(1.0), 0.7), (rays * 0.9 + core * 1.4) * wink, (rays * 0.4 + core) * dark * wink * 0.7) * fade;
        } else if (look == 18) {
            // A curl of air.
            vec2 q = turned(uv, along * 5.0 * sign(turn));
            float an = atan(q.y, q.x), d = abs(far - (0.32 + 0.42 * (an / TAU + 0.5)));
            float a = (line(d, 0.022, pix) + 0.25 * exp(-d * 14.0)) * smoothstep(0.0, 0.35, an / TAU + 0.5) * step(far, 0.98);
            o = lit(mix(mid, vec3(1.0), 0.6), a * 0.9, a * 0.5) * fade;
        } else {
            // A flake of frost.
            float an = mod(atan(uv.y, uv.x), TAU / 6.0) - TAU / 12.0;
            vec2 q = far * vec2(cos(an), abs(sin(an)));
            float a = line(q.y, 0.03, pix) * step(q.x, 0.9);
            for (int i = 0; i < 3; i++) { float x = 0.32 + 0.2 * float(i); a = max(a, line(abs(q.y - (q.x - x) * 1.5), 0.035, pix) * step(x, q.x) * step(q.x, x + 0.16)); }
            o = lit(mix(mid, vec3(1.0), 0.6), a, a * 0.8 * dark) * fade;
        }
    } else if ((FAMILY == 0 || FAMILY == 9) && (look == 24 || look == 25)) {
        if (far > 1.0) discard;
        float t = w.x;
        if (look == 24) {
            // Light: a point, and rays as thin as they can be.
            float an = atan(uv.y, uv.x) + t * 0.12, core = exp(-far * far * 90.0), a = 0.0;
            for (int i = 0; i < 3; i++) {
                float n = 6.0 + 5.0 * float(i), q = an * n / TAU + float(i) * 0.31, id = mod(floor(q + 0.5), n), off = abs(fract(q + 0.5) - 0.5) * TAU / n * far;
                float reach = (0.45 + 0.55 * rand(id + float(i) * 13.0 + seed)) * (1.0 - 0.22 * float(i)) * mix(0.8 + 0.2 * sin(t * 3.0 + id * 2.0), 1.0, Calm);
                a += exp(-off / (0.006 + pix)) * pow(max(0.0, 1.0 - far / reach), 1.6) * (1.0 - 0.28 * float(i));
            }
            float ring = line(abs(far - 0.30), 0.006, pix) * 0.35;
            float halo = pow(max(0.0, 1.0 - far), 3.0) * 0.45;
            o = lit(mix(mid, vec3(1.0), 0.65), core * 1.6 + a + ring, (core + a * 0.6) * dark) + lit(mid, halo, halo * 0.25 * dark);
        } else {
            // Shine without a shape, to sit under the rest.
            float halo = pow(max(0.0, 1.0 - far), 2.2);
            o = lit(mix(edge, mid, halo), halo * (0.7 + heat), halo * 0.4 * dark);
        }
    } else if ((FAMILY == 0 || FAMILY == 8) && look < 30) {
        // Bodies that face the eye. w.x: time, w.y: how far grown.
        float t = w.x, grown = w.y;
        if (look == 20) {
            // A ball of fire. uv.y points the way its flames stream away from.
            vec2 p = vec2(uv.x, -uv.y * along);
            float r = 0.43, d = length(p - vec2(0.0, along - 0.64));
            float back = clamp((along - 0.64 - p.y) / (2.0 * along - 0.72), 0.0, 1.0);
            vec2 q = vec2(p.x * 0.9, p.y * 0.62 + t * 2.1);
            vec2 bent = vec2(smoke(q * 1.6 + seed * 3.0), smoke(q * 1.6 + 5.3)) - 0.5;
            float n = cloud(q * 1.25 + bent * 0.85 + seed * 7.0), m = smoke(q * 4.2 + bent * 1.6);
            float wide = r * (1.0 - 0.88 * pow(back, 1.15));
            float side = abs(p.x + bent.x * 0.7 * back) / max(wide, 0.02);
            float ball = 1.0 - d / r, sheet = 1.0 - side - 3.0 * (1.0 - smoothstep(0.0, 0.02, back));
            float f = max(ball, min(sheet, 1.0 - back * 0.9)) + (n - 0.52) * (0.55 + 1.5 * back) + (m - 0.5) * 0.35;
            float a = smoothstep(0.0, 0.16, f) * smoothstep(1.0, 0.8, abs(uv.x)) * smoothstep(1.0, 0.72, abs(uv.y));
            float swirl = smoothstep(0.35, 0.75, cloud(turned(p - vec2(0.0, along - 0.64), t * 1.4) * 2.4 + bent));
            float hot = clamp(f * 1.25 * (0.55 + 0.6 * swirl) + 0.12, 0.0, 1.0) * (1.0 - 0.45 * back);
            o = lit(ramp(edge, mid, hot), a * (0.75 + 0.85 * hot), a * 0.92);
            float halo = pow(max(0.0, 1.0 - length(vec2(uv.x, (p.y - along + 0.64) * 0.8))), 2.2);
            o += lit(mix(edge, mid, 0.5), halo * 0.5, 0.0) * (1.0 - a * 0.7);
        } else if (look == 21) {
            // A crystal: a long body with flat faces that turns about its way.
            vec2 p = vec2(uv.x, uv.y);
            float y = p.y * 0.5 + 0.5, wide = 0.40 * smoothstep(0.0, 0.42, y) * (1.0 - smoothstep(0.55, 1.0, y) * 0.999) + 0.002;
            float x = p.x / wide, a = line(abs(x), 1.0, px2.x / wide) * step(0.004, y) * step(y, 0.996);
            float turn_ = asin(clamp(x, -1.0, 1.0)) / 3.14159 * 3.0 + t * 0.9 + seed * 6.0;
            float id = floor(turn_), q = fract(turn_);
            float face = 0.32 + 0.62 * rand(mod(id, 6.0) + 2.0), ridge = line(min(q, 1.0 - q), 0.035, 0.03);
            float cut = line(abs(y - 0.55 - 0.05 * sin(id * 2.6)), 0.010, px);
            vec3 seen = behind(vec2((face - 0.5) * 0.035, (rand(id + 9.0) - 0.5) * 0.03));
            float frost = smoothstep(0.35, 0.8, cloud(vec2(x * 0.6 + id, y * 2.4)));
            vec3 body = seen * 0.45 + mix(edge, mid, face) * (0.42 + 0.35 * frost) + vec3(0.75, 0.92, 1.0) * (ridge * 0.6 + cut * 0.5);
            o = vec4(body, 1.0) * a * 0.96;
            float halo = exp(-abs(p.x) * 4.5) * pow(sin(3.14159 * y), 1.5) * 0.35;
            o += lit(mid, halo, 0.0) * (1.0 - a);
        } else if (look == 22) {
            // A body of water. Its skin runs in waves, the world behind stands on its head in it.
            vec2 p = uv * 1.28;
            float an = atan(p.y, p.x), skin = 0.80 + 0.055 * sin(an * 3.0 + t * 6.1) + 0.04 * sin(an * 5.0 - t * 8.3) + 0.03 * sin(an * 2.0 + t * 3.7);
            float r = length(p) / skin, a = line(r, 1.0, pix * 1.6), z = sqrt(max(0.0, 1.0 - r * r));
            vec2 wave = vec2(cloud(p * 0.9 + vec2(t * 0.7, 0.0)), cloud(p * 0.9 + vec2(3.0, -t * 0.6))) - 0.5;
            vec3 seen = behind(-p * (0.030 + 0.05 * (1.0 - z)) + wave * 0.05);
            float caustic = pow(clamp(1.0 - abs(cloud(p * 1.6 + wave * 1.8 + t * 0.35) - 0.5) * 5.5, 0.0, 1.0), 3.0);
            float rim = pow(1.0 - z, 2.4), glint = exp(-dot(p - vec2(-0.30, 0.36) - wave * 0.2, p - vec2(-0.30, 0.36) - wave * 0.2) * 34.0);
            float low = exp(-dot(p - vec2(0.26, -0.44), p - vec2(0.26, -0.44)) * 14.0) * 0.4;
            vec3 body = seen * mix(vec3(0.95), mid, 0.55) + edge * 0.5 * z + mid * (rim * 0.85 + caustic * 0.45 * z + low) + glint * 1.1;
            o = vec4(body, 1.0) * a * 0.97;
        } else if (look == 23) {
            // A hole. No light comes out of it, and what is around it is pulled out of shape.
            float r = far / 0.52, a = line(r, 1.0, pix * 2.0);
            float pull = smoothstep(1.0, 0.52, far);
            vec2 way = uv / max(far, 1e-3);
            vec3 seen = behind(-way * 0.055 * pull * pull);
            float an = atan(uv.y, uv.x), wisps = cloud(vec2(an / TAU * 9.0 + far * 2.6 - t * 0.6, far * 2.2 + t * 1.5));
            float ring = exp(-abs(r - 1.03) * 17.0), hair = line(abs(r - 1.02), 0.016, pix * 2.0);
            o = vec4(seen * (1.0 - 0.55 * pull), 1.0) * smoothstep(1.0, 0.86, far);
            float w_ = smoothstep(0.42, 0.8, wisps) * smoothstep(1.0, 0.55, far) * smoothstep(0.9, 1.1, r);
            o = over(lit(mix(edge, mid, wisps), w_ * 0.65, w_ * 0.65), o);
            o = over(vec4(0.0, 0.0, 0.0, 1.0) * a, o) + lit(mix(mid, vec3(1.0), 0.55 * hair), ring * 0.55 + hair * 0.9, 0.0);
        } else if (look == 26) {
            // The edge of a ball seen from outside: thin in the middle, bright at the rim. Nothing inside it is hidden.
            float r = far / 0.96, a = line(r, 1.0, pix * 1.5);
            float rim = pow(clamp(r, 0.0, 1.0), 9.0), n = cloud(uv * 2.4 + vec2(t * 0.5, seed * 3.0));
            float torn = smoothstep(grown * 0.95, grown * 0.95 + 0.25, n * 0.7 + rim * 0.55);
            vec3 seen = behind(-uv * rim * 0.028);
            o = vec4(seen, 1.0) * a * smoothstep(0.35, 0.95, r) * (1.0 - grown);
            o = over(lit(mix(mid, vec3(1.0), rim * 0.4 * (1.0 - grown)), a * (rim * 0.9 + 0.05 * n) * torn, a * rim * 0.35 * torn * dark), o);
        } else if (look == 28) {
            // A window: a clean cut through the world with stars far behind it.
            // It may be taller than wide, and its rim is as thick all the way round.
            float fall = max(length(vec2(dFdx(far), dFdy(far))), 1e-5), rim = abs(far - 0.90) * px2.x / fall;
            float a = line(far, 0.90, fall * 1.5), ring = line(rim, 0.018, px2.x), glow = exp(-abs(far - 0.90) * 16.0) * step(0.9, far) * 0.5;
            vec3 deep = mix(vec3(0.012, 0.010, 0.05), edge * 0.55, smoothstep(0.35, 0.85, cloud(uv * 0.9 + at.xy * 0.25 + seed * 3.0)));
            deep += mid * 0.30 * pow(smoothstep(0.4, 0.9, cloud(uv * 1.5 - at.xy * 0.2 + 4.0)), 2.0);
            for (int i = 0; i < 3; i++) {
                float k = float(i);
                vec2 q = vec2(uv.x, uv.y * along) * (4.0 + 3.0 * k) + at.xy * (1.0 + k) + k * 5.3, id = floor(q), h = vec2(rand(id.x * 7.0 + id.y * 31.0 + k), rand(id.x * 13.0 + id.y * 17.0 + k + 0.5));
                vec2 d = fract(q) - 0.2 - 0.6 * h;
                deep += vec3(1.0, 0.95, 1.0) * exp(-dot(d, d) * (240.0 - 40.0 * k)) * step(0.45, h.x) * (1.0 - 0.22 * k) * (0.7 + 0.3 * sin(t * 4.0 + h.y * 20.0) * (1.0 - Calm));
            }
            o = over(lit(mix(mid, vec3(1.0), 0.65), ring * 1.1, ring), vec4(deep, 1.0) * a) + lit(mid, glow * (1.0 - far) * 6.0, 0.0);
        } else if (look == 29) {
            // A ball that soaks up light: the longer the way through it, the less comes out. grown: how much it soaks up.
            float way = 2.0 * sqrt(max(0.0, 1.0 - far * far)), n = cloud(uv * 1.3 + vec2(seed * 3.0, -t * 0.12));
            o = lit(edge * 0.05, 1.0, 1.0) * (1.0 - exp(-1.3 * grown * way * (0.8 + 0.4 * n)));
        } else {
            // A ball of threads that never hold still.
            float a = 0.0;
            for (int i = 0; i < 4; i++) {
                float k = float(i), tick = mix(floor(t * 16.0 + k * 0.25), 3.0, Calm), an = rand(tick + k * 7.0 + seed) * TAU;
                vec2 q = turned(uv, an);
                float y = (smoke(vec2(q.x * 1.4 + tick * 1.7, k * 3.0)) - 0.5) * 0.9 * (1.0 - q.x) * step(0.0, q.x) * smoothstep(0.0, 0.2, q.x);
                float reach = 0.55 + 0.4 * rand(tick + k);
                float d = abs(q.y - y);
                a += (line(d, 0.016, pix) * 1.1 + exp(-d * 15.0) * 0.28) * step(0.0, q.x) * smoothstep(reach, reach * 0.6, q.x);
            }
            float core = exp(-far * far * 46.0), halo = pow(max(0.0, 1.0 - far), 2.6) * 0.5;
            o = lit(mix(mid, vec3(1.0), 0.75), a + core * 1.6, (a * 0.7 + core) * dark) + lit(mid, halo, 0.0);
        }
    } else if (FAMILY == 0 || FAMILY == 8) {
        // Marks that lie flat. w.x: time, w.y: how far grown, w.z: a number of their own.
        float t = w.x, grown = w.y, count = w.z;
        float an = atan(uv.x, uv.y), turn = an / TAU + 0.5;
        if (look == 30) {
            // A ring of light, thin, with a tail to the inside.
            float d = far - 0.94, body = line(abs(d), 0.012 + 0.03 * (1.0 - grown), pix), back = exp(d * 9.0) * step(d, 0.0) * 0.4;
            o = lit(mix(mid, vec3(1.0), 0.4 + heat), body + back, (body + back * 0.6) * dark);
        } else if (look == 31) {
            // Rings on water, closer together the farther out, bending what is under them.
            float rough = smoothstep(1.0, 0.86, far), ph = far * 17.0 - t * 13.0;
            float inner = smoothstep(grown - 0.55, grown, far) * smoothstep(grown + 0.04, grown - 0.02, far);
            float h = sin(ph) * inner, crest = pow(max(0.0, h), 5.0);
            vec3 seen = behind(uv * h * 0.013);
            o = vec4(seen + mid * crest * 0.8 + edge * 0.22 * inner, 1.0) * inner * rough * 0.9;
        } else if (look == 32) {
            // A dial. Its ticks light up one by one, and the hand jumps from one to the next.
            float n = count, q = fract(0.5 - turn + 1.0) , id = floor(q * n + 0.5), off = abs(q * n - id) / n * TAU * far;
            float long_ = step(mod(id, 3.0), 0.5), tick = line(off, 0.012, pix) * step(0.80 - 0.10 * long_, far) * step(far, 0.92);
            float passed = step(mod(id, n) / n, grown + 0.001);
            float rim = line(abs(far - 0.96), 0.010, pix) + line(abs(far - 0.66), 0.006, pix) * 0.6;
            float hand = floor(grown * n) / n;
            vec2 p = turned(uv, hand * TAU);
            float arm = line(abs(p.x), 0.016 * (1.0 - p.y), pix) * step(0.0, p.y) * step(p.y, 0.62);
            float hub = line(far, 0.045, pix);
            float a = rim * 0.75 + tick * mix(0.28, 1.0, passed) + arm + hub;
            float sweep = step(q, hand) * step(0.66, far) * step(far, 0.96) * 0.13;
            o = lit(mix(mid, vec3(1.0), 0.35 + 0.35 * passed * tick), a + sweep, a * dark) + lit(mid, exp(-abs(far - 0.96) * 14.0) * 0.22, 0.0);
        } else if (look == 33) {
            // A drawn figure: two stars in a ring, each turning against the other.
            float ring = line(abs(far - 0.95), 0.012, pix) + line(abs(far - 0.86), 0.006, pix) * 0.7;
            float d1 = polygon(turned(uv, t * 0.7) / 0.85, count, 2.0) * 0.85, d2 = polygon(turned(uv, -t * 1.1) / 0.42, 3.0, 1.0) * 0.42;
            float show = smoothstep(turn - 0.02, turn + 0.02, grown * 1.04);
            float a = (ring + line(d1, 0.010, pix)) * show + line(d2, 0.010, pix) * smoothstep(0.5, 0.9, grown);
            float glow = (exp(-d1 * 22.0) + exp(-abs(far - 0.95) * 22.0)) * 0.28 * show * step(far, 1.0);
            o = lit(mix(mid, vec3(1.0), 0.45 + heat), a, a * dark) + lit(mid, glow, glow * 0.4 * dark);
        } else if (look == 34) {
            // Frost that grows over a face: six arms, each with side arms.
            float a6 = mod(an, TAU / 6.0) - TAU / 12.0;
            vec2 q = far * vec2(cos(a6), abs(sin(a6)));
            float open = grown * 0.98, a = line(q.y, 0.014 * (1.2 - q.x), pix) * step(q.x, open);
            for (int i = 0; i < 6; i++) {
                float x = 0.16 + 0.13 * float(i), long_ = 0.34 * (1.0 - x) + 0.07;
                float d = abs(q.y - (q.x - x) * 1.732);
                a = max(a, line(d * 0.5, 0.008, pix) * step(x, q.x) * step(q.y, long_ * clamp((open - x) * 4.0, 0.0, 1.0)));
            }
            float rime = smoothstep(0.42, 0.75, cloud(uv * 2.6 + seed * 5.0)) * smoothstep(open, open * 0.5, far) * 0.24;
            o = lit(mix(mid, vec3(1.0), 0.5), a, a * dark) + lit(mid, rime, rime * 0.8);
        } else if (look == 35) {
            // Dust that rolls outward along the ground.
            float n = cloud(vec2(turn * 13.0, far * 2.0 - t * 1.1)), n2 = cloud(vec2(turn * 13.0 - 13.0, far * 2.0 - t * 1.1));
            n = mix(n, n2, smoothstep(0.85, 1.0, turn));
            float r = far - grown * 0.82, body = exp(-r * r * mix(60.0, 16.0, grown));
            float a = body * smoothstep(0.22, 0.62, n) * smoothstep(1.0, 0.8, far) * (1.0 - grown);
            o = lit(mix(edge, mid, n), a * 0.55, a * 0.8);
        } else if (look == 36) {
            // Sound: the same ring many times, pressed together and pulled apart as the wave passes.
            float q = far * count - t * 6.0, crest = pow(0.5 + 0.5 * cos(q * TAU * 0.5), 9.0), inside = smoothstep(1.0, 0.8, far) * smoothstep(grown + 0.03, grown - 0.05, far) * smoothstep(0.02, 0.2, far);
            float gate = 0.65 + 0.35 * cos(an * 2.0);
            vec3 seen = behind(uv * crest * 0.010);
            o = over(lit(mix(mid, vec3(1.0), 0.35 * crest), crest * 0.85 * gate, crest * 0.55 * dark), vec4(seen, 1.0) * crest * 0.7) * inside;
        } else if (look == 37) {
            // What fire leaves: a burn that glows in its cracks and goes out.
            float n = cloud(uv * 1.7 + seed * 7.0), rough = smoothstep(0.95, 0.35, far + (n - 0.5) * 0.7);
            float crack = pow(clamp(1.0 - abs(cloud(uv * 3.4 + seed * 3.0) - 0.5) * 9.0, 0.0, 1.0), 2.0);
            o = lit(ramp(edge, mid, 0.8 - grown), crack * rough * (1.0 - grown) * 1.2, rough * 0.62 * (1.0 - grown * grown));
        } else {
            // Space folded: a net of squares drawn toward the middle, cut off at a clean edge.
            float pull = 1.0 + 1.3 * exp(-far * far * 5.0) * grown;
            vec2 q = turned(uv, 0.4 * grown * exp(-far * 2.0)) * pull * 5.0, g = abs(fract(q) - 0.5);
            float lines = line(0.5 - max(g.x, g.y), 0.022, pix * 6.0), rim = line(abs(far - 0.95), 0.012, pix), inside = step(far, 0.95);
            vec3 seen = behind(-uv * 0.045 * grown * exp(-far * far * 3.0));
            o = over(lit(mix(mid, vec3(1.0), 0.3), lines * (0.35 + 0.5 * far) * inside + rim, (lines * 0.5 * inside + rim) * dark), vec4(seen * 0.8, 1.0) * inside);
        }
    }
    // Where it goes through the ground or a body it fades out instead of being cut.
    bool thin = look < 20 || look == 40 || look == 41 || look == 60, flat_ = look >= 30 && look < 40 || look > 41 && look != 45 && look != 50 && look != 55 && look != 60;
    float hard = thin ? 14.0 : 5.0;
    float soft = flat_ ? 1.0 : clamp((ground - here) * hard + 0.05, 0.0, 1.0);
    float near = look == 46 ? 1.0 : smoothstep(0.22, 0.75, length(at));
    o *= light * near * soft;
    if (max(max(o.r, o.g), max(o.b, o.a)) < 0.003) discard;
    fragColor = o;
}
