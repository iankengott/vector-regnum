#version 150

// One mouth of an opening in space. It is a ball, and in it stands what is around the other mouth, bent as by a lens.
// Lengths are given in radii of the ball unless they are called blocks, so all of it shrinks when the ball does.
// The output is premultiplied: light adds to the world, and shade covers it.

uniform sampler2D Marks;
uniform sampler2D View;       // everything around the other mouth, see OpeningOptics
uniform sampler2D Scene;      // the finished picture without this
uniform sampler2D SceneDepth;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Ripples;         // each column: where somebody crossed, seen from the middle, and seconds since, or less than 0
uniform vec3 Centre;          // from the eye, in blocks
uniform vec2 Axes;            // half its width and half its height, in blocks
uniform vec4 Life;            // time, seconds since it began, power 0..1, how much of the view has come
uniform vec4 Look;            // 1: nothing flickers, how strong a flash may be, how much of all is shown, how far it has shut
uniform vec4 Lens;
uniform vec3 Ink;
uniform vec3 Rim;             // the darker ink
uniform vec4 Mark;            // the cell of the sigil
uniform float Hoops;          // how many rings turn around it
uniform float DepthOnly;      // 1: only says how far away the ball is, so that what lies behind it is hidden

in vec3 at;

out vec4 fragColor;

const float TAU = 6.2831853, PI = 3.1415927;
/** How far out anything is drawn. */
const float REACH = 1.9;

float smoke(vec2 p) { return texture(Marks, p * 32.0 / vec2(textureSize(Marks, 0))).b; }
float cloud(vec2 p) { return smoke(p) * 0.62 + smoke(p * 2.3 + 7.1) * 0.38; }
float rand(float n) { return fract(sin(n * 91.345 + 3.7) * 47453.5453); }
vec4 lit(vec3 color, float light, float shade) { return vec4(color * light, clamp(shade, 0.0, 1.0)); }
vec4 over(vec4 top, vec4 low) { return top + low * (1.0 - top.a); }
vec2 turned(vec2 p, float a) { return mat2(cos(a), sin(a), -sin(a), cos(a)) * p; }
float saw(float x) { return abs(fract(x) - 0.5) * 2.0; }

/** A line that fades instead of growing when it is thinner than a pixel. */
float hair(float far, float wide, float pixel) {
    float w = max(wide, 0.5 * pixel);
    return (1.0 - smoothstep(w - 0.5 * pixel, w + 0.5 * pixel, abs(far))) * min(1.0, wide / max(0.5 * pixel, 1e-6));
}

/** How much the depth of a point grows with each block along this look. */
float deepens(vec3 way) { return (ProjMat * ModelViewMat * vec4(way, 0.0)).w; }

/** Depth of the world at a pixel. */
float worldAt(ivec2 pixel) {
    float depth = texelFetch(SceneDepth, pixel, 0).r;
    return ProjMat[3][2] / (2.0 * depth - 1.0 + ProjMat[2][2]);
}

/** The far side in a direction. spread: how many radians of it fall into one pixel. */
vec3 farSide(vec3 way, float spread) {
    vec2 size = vec2(textureSize(View, 0));
    vec2 q = vec2(0.5 + atan(way.x, way.z + 1e-6) / TAU, acos(clamp(way.y, -1.0, 1.0)) / PI) * size - 0.5;
    float level = clamp(log2(max(spread, 1e-5) * size.x / TAU), 0.0, 5.0);
    // The points are large, so their edges are kept a little sharper than a plain blend. That suits a world of blocks.
    vec2 cell = floor(q), part = fract(q), f = mix(smoothstep(vec2(0.18), vec2(0.82), part), part, clamp(level, 0.0, 1.0));
    vec2 uv = (cell + f + 0.5) / size;
    vec3 seen = textureLod(View, uv, level).rgb;
    // Where dark meets bright, as at the edge of a hill, a pen has gone along it.
    vec2 one = vec2(1.0) / size;
    vec3 grey = vec3(0.3, 0.55, 0.15);
    float across = dot(textureLod(View, uv + vec2(one.x, 0.0), level).rgb - textureLod(View, uv - vec2(one.x, 0.0), level).rgb, grey);
    float down = dot(textureLod(View, uv + vec2(0.0, one.y), level).rgb - textureLod(View, uv - vec2(0.0, one.y), level).rgb, grey);
    float edge = smoothstep(0.14, 0.42, length(vec2(across, down)));
    return seen + mix(Ink, vec3(1.0), 0.35) * edge * 0.16;
}

/** Space between the two sides, before anything of the far one is seen: smoke that runs down a drain, and stars in it. p: 0 in the middle, 1 at the rim. */
vec3 between(vec2 p, float r, float time) {
    vec2 q = turned(p, 1.9 / (r + 0.35) - time * 0.35);
    float n = cloud(q * 2.6 + vec2(0.0, 3.1)), m = cloud(turned(p, 3.1 / (r + 0.30) - time * 0.6) * 5.2 + 9.0);
    vec3 c = Rim * (0.10 + 0.30 * r) + Ink * pow(clamp(n * 1.25, 0.0, 1.0), 3.0) * (0.35 + 0.65 * m);
    vec2 s = q * 13.0, id = floor(s), here = fract(s) - 0.5;
    float h = rand(id.x * 7.3 + id.y * 31.1);
    c += vec3(0.85, 0.82, 1.0) * step(0.80, h) * exp(-dot(here, here) * 90.0) * (0.3 + 0.7 * rand(h * 9.0));
    return c + Ink * exp(-r * 7.0) * 0.8;
}

/** Threads of light that run in from the rim. turn: 0..1 around, r: 0 in the middle, 1 at the rim. */
float threads(float turn, float r, float pixel, float time, float calm) {
    float sum = 0.0;
    for (int i = 0; i < 2; i++) {
        float k = float(i), n = 17.0 + 12.0 * k, way = 1.0 - 2.0 * k;
        // They all lean the same way, more so toward the middle, as water does over a drain.
        float x = turn * n + way * (0.9 + 0.5 * k) * (1.0 - r) * (2.0 - r) + (smoke(vec2(r * 1.3 + k * 4.0, 2.7 + time * 0.05)) - 0.5) * 0.8;
        float id = mod(floor(x), n), own = rand(id + k * 41.0 + 0.5), own2 = rand(id * 3.1 + k * 17.0 + 2.0);
        float off = (fract(x) - 0.5 - (own - 0.5) * 0.5) * TAU / n * r;
        float from = 1.0 - (0.22 + 0.55 * own2 * own2), body = smoothstep(from, 1.0, r);
        // A bright head goes in along each, again and again.
        float beat = fract((1.0 - r) * 1.7 - time * (0.35 + 0.45 * own) + own2), head = mix(0.25 + 1.1 * pow(1.0 - beat, 5.0), 0.6, calm);
        sum += (hair(off, 0.0035, pixel) + exp(-abs(off) * 85.0) * 0.28) * body * head * (1.0 - 0.35 * k);
    }
    return sum;
}

/** A ring with arcs, ticks and sigils, that turns around the ball on its own axis. eye and ray in radii. near: where the ball begins on this look. */
vec4 hoop(float k, vec3 eye, vec3 ray, float near_, float wall, float grain, float time, float born) {
    float turn = time * (0.13 + 0.05 * k) + 2.1 * k, lean = 0.30 + 0.48 * k, big = 1.12 + 0.10 * k;
    vec3 normal = vec3(sin(lean) * cos(turn), cos(lean), sin(lean) * sin(turn));
    float slope = dot(ray, normal);
    if (abs(slope) < 1e-4) slope = 1e-4;
    float t = -dot(eye, normal) / slope;
    vec3 p = eye + ray * t;
    float r = length(p), off = r - big;
    vec3 a = normalize(cross(normal, vec3(0.0, 0.0, 1.0))), b = cross(normal, a);
    // Pixels cover more of it where it is seen from the side.
    float along_ = abs(dot(normalize(p + 1e-5), normalize(ray - normal * slope + 1e-6)));
    float flat_ = grain * t, pixel = flat_ / max(mix(1.0, abs(slope), along_), 0.03);
    float round_ = atan(dot(p, b), dot(p, a)) / TAU + 0.5 + time * 0.035 * (1.0 - 2.0 * mod(k, 2.0));
    vec4 o = vec4(0.0);
    if (t > 0.0 && t < near_ && abs(off) < 0.20) {
        float drawn = smoothstep(0.0, 0.03, clamp(born * 1.6 - 0.25 * k, 0.0, 1.04) - fract(round_));
        float line_ = hair(off, 0.0045, pixel);
        // Heavy arcs that leave gaps between them.
        float arcs = hair(off + 0.026, 0.0085, pixel) * smoothstep(0.0, 0.03, saw(round_ * (3.0 + k)) - 0.42);
        float many = 72.0 - 12.0 * k, cell = fract(round_ * many) - 0.5, tall = 0.013 + 0.017 * step(mod(floor(round_ * many), 6.0), 0.5);
        float ticks = hair(cell * TAU / many * big, 0.0026, flat_ / max(abs(slope), 0.2)) * step(0.0, off) * smoothstep(tall + pixel, tall - pixel, off);
        float marks = 0.0;
        if (k < 0.5) {
            // The mark of a jump, eight times around the first ring.
            float n = 8.0, size = 0.17;
            vec2 q = vec2(-(fract(round_ * n) - 0.5) * TAU / n * big, off - 0.105) / size;
            if (max(abs(q.x), abs(q.y)) < 0.5) {
                float far = textureLod(Marks, Mark.xy + vec2(0.5 + q.x, 0.5 - q.y) * Mark.zw, 0.0).r * 3.0 * size / 22.0;
                marks = hair(far, 0.45 * size / 22.0, max(flat_, 0.6 * pixel)) + exp(-far * 160.0) * 0.18;
            }
        }
        float glow = exp(-abs(off) * 42.0) * 0.16;
        float all = clamp(line_ * 0.7 + arcs + ticks * 0.8 + marks, 0.0, 1.3) * drawn;
        float shown = smoothstep(0.0, 0.05, wall - t);
        o = (lit(mix(Ink, vec3(1.0), 0.50), all * (0.55 + 0.75 * Life.z), all * 0.6) + lit(Ink, glow * drawn * (0.4 + Life.z), 0.0)) * shown;
    }
    return o;
}

void main() {
    vec3 d = normalize(at), axes = vec3(Axes.x, Axes.y, Axes.x);
    // The eye and the look as if the ball were round and one block in radius. blocks: how far one step of the look goes.
    vec3 eye = -Centre / axes, ray = d / axes;
    float blocks = 1.0 / length(ray);
    ray *= blocks;
    float middle = -dot(eye, ray), away = length(eye);
    vec3 nearest = eye + ray * middle;
    float s = length(nearest), inside = 1.0 - step(1.0, away), half_ = sqrt(max(0.0, 1.0 - s * s));
    float near_ = mix(middle - half_, 0.0, inside);
    float touches = step(s, 1.0) * step(0.0, middle + half_) * max(inside, step(0.0, middle - half_));
    gl_FragDepth = gl_FragCoord.z;
    if (DepthOnly > 0.5) {
        vec4 there = ProjMat * ModelViewMat * vec4(d * near_ * blocks, 1.0);
        if (touches < 0.5 || inside > 0.5 || there.w < 0.05) discard;
        gl_FragDepth = clamp(0.5 + 0.5 * there.z / there.w, 0.0, 1.0);
        fragColor = vec4(0.0);
    } else {
        float time = Life.x, power = Life.z, calm = Look.x, flash = Look.y, shut = Look.w;
        float grain = max(length(vec2(dFdx(s), dFdy(s))), 1e-5), deep = max(deepens(d), 1e-4);
        // How far away the world is on this look, in radii.
        float wall = worldAt(ivec2(gl_FragCoord.xy)) / deep / blocks;
        float own = max(length(d - normalize(Centre) * dot(d, normalize(Centre))), 1e-6), full = length(Centre);
        vec3 ahead = normalize(Centre), side = (d - ahead * dot(d, ahead)) / own;
        vec3 right = normalize(cross(ahead, mix(vec3(0.0, 1.0, 0.0), vec3(1.0, 0.0, 0.0), step(0.94, abs(ahead.y))))), up = cross(right, ahead);
        vec2 dir = vec2(dot(side, right), dot(side, up));
        float turn = atan(dir.y, dir.x + 1e-7) / TAU + 0.5;
        vec3 pale = mix(Ink, vec3(1.0), 0.72), outward = nearest / max(s, 1e-5);
        // Blocks from the rim to where the look passes it.
        float beside = (s - 1.0) * length(outward * axes);
        float limb = smoothstep(-0.02, 0.06, wall - middle) * step(0.0, middle) * smoothstep(1.0, 1.12, away);
        vec4 o = vec4(0.0);

        // Around the ball space is bent too. What is behind it is pulled around its rim.
        float reach = clamp((REACH - s) / (REACH - 1.0), 0.0, 1.0);
        if (s > 1.0 - 2.0 * grain && reach > 0.0 && limb > 0.0) {
            // When it opens, one wave of bent space runs out.
            float front = 1.0 + 1.7 * Life.y, wave = exp(-pow((s - front) * 7.0, 2.0)) * exp(-Life.y * 3.0) * (1.0 - calm);
            // What is close behind the ball is moved less than what is far behind it.
            float from = s - (0.95 * reach * reach * reach) * smoothstep(0.0, 1.8, wall - middle) - wave * 0.22 * sin((s - front) * 16.0) * smoothstep(0.0, 0.25, reach);
            vec4 there = ProjMat * ModelViewMat * vec4(Centre + outward * from * axes, 1.0);
            vec2 uv = there.xy / max(there.w, 0.05) * 0.5 + 0.5, room = min(uv, 1.0 - uv), size = vec2(textureSize(Scene, 0));
            vec2 safe = clamp(uv, 0.001, 0.999);
            // Nothing that stands in front of the ball may be pulled along.
            float behind_ = smoothstep(-0.06, 0.04, worldAt(ivec2(safe * size)) / max(there.w, 0.05) - 1.0) * smoothstep(0.0, 0.04, min(room.x, room.y));
            vec3 bent = mix(texelFetch(Scene, ivec2(gl_FragCoord.xy), 0).rgb, texture(Scene, safe).rgb, behind_);
            bent *= 1.0 - 0.30 * pow(reach, 5.0);
            o = vec4(bent, 1.0) * limb;
        }

        // Its light in the air, and where it stands in the ground.
        float before = max(1.0 - touches, 1.0 - smoothstep(0.0, 0.02, wall - near_));
        float outer = abs(beside), halo = exp(-outer * 7.0) * 0.55 + exp(-outer * 1.9) * 0.16;
        // The glow hangs all around the ball, so ground that is a little nearer hides only some of it.
        float air = smoothstep(-1.0, 0.25, wall - middle) * step(0.0, middle) * smoothstep(1.0, 1.12, away);
        o += lit(Ink, halo * air * before * (0.35 + 0.95 * power) * smoothstep(0.0, 0.3, reach) * (1.0 + 1.5 * shut), 0.0);
        vec3 ground = (d * wall * blocks - Centre) / axes;
        float rests = (length(ground) - 1.0) * Axes.x;
        float pool = (exp(-abs(rests) * 4.0) * 0.45 + exp(-abs(rests) * 20.0) * 0.8) * step(-0.02, rests) * before * smoothstep(1.0, 1.15, away);
        o += lit(mix(Ink, pale, exp(-abs(rests) * 20.0)), pool * (0.35 + 0.85 * power), 0.0);

        if (touches > 0.5) {
            float strength = clamp((away - 1.0) / 1.2, 0.0, 1.0);
            strength *= strength * (3.0 - 2.0 * strength);
            vec3 skin = normalize(eye + ray * near_ + 1e-5);
            // Crossings run over the surface as rings.
            float wave = 0.0, crest = 0.0;
            for (int i = 0; i < 4; i++) {
                vec4 one = Ripples[i];
                if (one.w >= 0.0) {
                    float x = acos(clamp(dot(skin, one.xyz), -1.0, 1.0)) - one.w * 2.1, size = exp(-one.w * 1.6);
                    wave += sin(x * 17.0) * exp(-x * x * 16.0) * size;
                    crest += (exp(-x * x * 420.0) + 0.45 * exp(-pow(x + 0.30, 2.0) * 700.0)) * size;
                }
            }
            // The same as OpeningOptics.look.
            float q = min(s * s, 1.0), straight = acos(clamp(dot(d, ahead), -1.0, 1.0)), left = max(Lens.w - straight, 0.001);
            float out_ = straight + strength * left * (1.0 - exp(-(Lens.x * q - Lens.y * log(1.0 - q * Lens.z)) / left));
            float breath = (smoke(vec2(turned(dir * s, time * 0.10) * 1.6 + time * 0.12)) - 0.5) * 0.10 * s * s * strength;
            float bends = out_ + breath + wave * 0.16;
            vec3 way = ahead * cos(bends) + side * sin(bends);
            float spread = max(length(vec2(dFdx(out_), dFdy(out_))), grain * 0.2);
            vec3 base = between(dir * s, s, time);
            float come = smoothstep(0.0, 0.35, Life.w * 1.4 - s);
            if (come > 0.0) base = mix(base, farSide(way, spread), come);
            // The edge of what has come in glows for as long as it moves.
            base += pale * come * (1.0 - come) * 1.6 * step(Life.w, 0.999) * (1.0 - 0.6 * calm);
            float low = pow(s, 7.0) * strength;
            base = base * (1.0 - 0.60 * low) + Ink * (pow(s, 5.0) * (0.10 + 0.32 * power)) * strength;
            base += mix(Ink, vec3(1.0), 0.55) * threads(turn, s, grain, time, calm) * (0.35 + 0.95 * power) * strength;
            base += pale * (crest * 0.75 + max(wave, 0.0) * 0.12);
            base += pale * exp(-Life.y * 6.5) * 1.3 * flash;
            // Where the ground cuts through it, it burns a line into the ground.
            base += mix(Ink, pale, 0.6) * exp(-max(wall - near_, 0.0) * blocks * 9.0) * (0.35 + 0.65 * power) * (1.0 - inside);
            base = mix(base, pale * 1.15, shut * (0.35 + 0.55 * flash));
            // From inside, the way back out is clear, so that nothing jumps when the eye comes through the surface.
            float cover = mix(smoothstep(0.0, 0.02, wall - near_) * (1.0 - smoothstep(1.0 - 1.5 * grain, 1.0, s)), smoothstep(0.05, 0.60, middle + half_), inside);
            o = over(vec4(base, 1.0) * cover, o);
        }

        // The rim is where the light of both sides gathers. The more power holds it, the brighter it is.
        float glint = mix(0.72 + 0.56 * cloud(vec2(turned(dir, time * 0.25) * 1.9)), 1.0, 0.6 * calm);
        float core = hair(s - 0.994, 0.007 + 0.010 * power, grain), soft = exp(-abs(s - 0.994) * 30.0) * 0.55 + exp(-abs(s - 0.994) * 9.0) * 0.12;
        o = over(lit(mix(pale, vec3(1.0), power), core * (0.65 + 0.90 * power) * glint, core * 0.9) * limb, o);
        o += lit(Ink, soft * (0.45 + 1.10 * power) * glint * limb, 0.0);

        float ends = mix(near_, 1e6, 1.0 - touches);
        for (int i = 0; i < 3; i++) {
            if (float(i) < Hoops - 0.5 && s < 1.5) o = over(hoop(float(i), eye, ray, ends, wall, grain / max(middle, 0.05), time, clamp(Life.y, 0.0, 1.0)) * (1.0 - shut) * smoothstep(1.35, 1.8, away), o);
        }
        fragColor = o * Look.z;
    }
}
