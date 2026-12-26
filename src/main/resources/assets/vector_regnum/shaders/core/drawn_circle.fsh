#version 150

// One drawn page. Every line is an exact curve, measured in blocks from its middle, so it stays sharp from any distance.
// The output is premultiplied: light adds to the world, and the little shade under it keeps it readable by day.

uniform sampler2D Prims;
uniform sampler2D Marks;
uniform float Time;
uniform float Load;
uniform float Motion;
uniform float Flash;
uniform vec4 Tint;        // light of what flows in a groove, and how much of it there is
uniform float Flow;       // 0: a groove with nothing in it, which is only dark
uniform float Fade;
uniform vec4 Page;      // light of the page, and the radius of its rim
uniform vec3 PageRight;
uniform vec3 PageUp;

flat in int part;
in vec3 at;
in vec2 corner;
in float life;

out vec4 fragColor;

const float TAU = 6.2831853;
const float LOSSLESS_GAP = 1.5;  // blocks between two crests of mana
const float SPEED = 1.15;        // blocks a second

/** Soft clouds, about one for every unit. Baked, see SigilMarks. */
float smoke(vec2 p) { return texture(Marks, p * 32.0 / vec2(textureSize(Marks, 0))).b; }

/** Mana passing a point this far along the path: a sharp front and a long tail, so it shows which way it runs. */
float flow(float along) {
    float f = fract((along - SPEED * Time * Motion) / LOSSLESS_GAP);
    return pow(f, 4.0) * (1.0 - smoothstep(0.88, 1.0, f));
}

vec4 lit(vec3 color, float light, float shade) { return vec4(color * light, clamp(shade, 0.0, 1.0)); }

/** How much of the page one pixel covers in this direction. Exact, so there is no seam where an angle starts again. */
float pixelAt(vec2 way) { return max(length(vec2(dot(dFdx(at.xy), way), dot(dFdy(at.xy), way))), 1e-5); }

/** A glowing line. far: distance from its middle, half: half its width, reach: how far its glow goes, heat: 0..1 white-hot. */
vec4 ink(float far, float halfWidth, float reach, float pixel, vec3 color, float light, float heat) {
    // A line thinner than a pixel stays a pixel wide and gets fainter instead of breaking up.
    float wide = max(halfWidth, 0.7 * pixel);
    float core = (1.0 - smoothstep(wide - 0.75 * pixel, wide + 0.75 * pixel, far)) * halfWidth / wide;
    float out_ = max(far - halfWidth, 0.0);
    float edge = 1.0 - smoothstep(0.55 * reach, reach, far);
    float glow = (0.62 * exp(-out_ * 11.0 / reach) + 0.2 * exp(-out_ * 3.6 / reach)) * edge;
    float middle = exp(-1.6 * far * far / (wide * wide));
    vec3 hot = mix(color, vec3(1.0), clamp(0.28 + 0.5 * middle * middle + heat, 0.0, 0.96));
    vec4 line = lit(hot, core * min(1.0, light), core * 0.94);
    vec4 halo = lit(color, glow * light * (1.0 + 1.4 * heat), glow * 0.85);
    return line + halo * (1.0 - core * 0.94);
}

void main() {
    vec4 head = texelFetch(Prims, ivec2(0, part), 0);   // kind, born, seconds to draw, how far along the path
    vec4 tone = texelFetch(Prims, ivec2(1, part), 0);   // color, light
    vec4 a = texelFetch(Prims, ivec2(2, part), 0);
    vec4 b = texelFetch(Prims, ivec2(3, part), 0);
    int kind = int(head.x + 0.5);
    vec3 color = mix(tone.rgb, Tint.rgb, Tint.a);
    float light = tone.a;
    vec2 p = at.xy;

    float age = Motion > 0.5 ? Time - head.y : 1e3;
    if (age <= 0.0) discard;
    float drawn = clamp(age / max(head.z, 0.001), 0.0, 1.0);
    float settle = smoothstep(0.0, 0.8, age - head.z);
    vec4 result = vec4(0.0);

    if (kind <= 1) {
        // An arc (0) or a straight line (1). b: from, sweep, half width, reach of the glow. The pen may still be on it.
        float s, far, size;
        vec2 away;
        if (kind == 0) {
            vec2 d = p - a.xy;
            float sweep = b.y, turn = mod(atan(d.x, d.y) - b.x, TAU), end = sweep * drawn;
            size = sweep * a.z;
            if (turn <= end) {
                s = turn / sweep;
                far = abs(length(d) - a.z);
                away = d;
            } else {
                s = drawn * step(turn - end, TAU - turn);
                float angle = b.x + s * sweep;
                away = d - a.z * vec2(sin(angle), cos(angle));
                far = length(away);
            }
        } else {
            vec2 way = (a.zw - a.xy);
            size = length(way);
            s = clamp(dot(p - a.xy, way) / (size * size), 0.0, drawn);
            away = vec2(-way.y, way.x);
            far = length(p - a.xy - s * way);
        }
        float fresh = Flash * exp(-3.2 * max(0.0, age - s * head.z)) * step(0.001, head.z);
        // A seal lights up as a whole.
        if (kind == 0 && b.y > 6.28) size = 0.0;
        float mana = 0.0;
        if (head.w >= 0.0) mana = flow(head.w + s * size) * settle;
        if (a.w > 1.5 && kind == 0) {
            // The rim. It fills with gold as the mana it has to carry comes near what it can carry.
            float strain = Load * Load;
            float grain = 0.5 + 0.5 * sin(s * TAU * 3.0 - Time * Motion * 1.7) * sin(s * TAU * 5.0 + Time * Motion * 1.1);
            color = mix(color, vec3(1.0, 0.74, 0.22), smoothstep(0.15, 0.9, Load));
            light *= 1.0 + strain * (0.75 + 0.45 * grain);
            b.z *= 1.0 + 0.5 * strain;
            mana = strain * 0.35 * grain * settle;
        }
        result = ink(far, b.z * (1.0 + 0.7 * mana), b.w, pixelAt(away / max(length(away), 1e-5)), color, light * (1.0 + 1.5 * mana + 1.6 * fresh), 0.75 * mana + 0.8 * fresh);
    } else if (kind == 2) {
        // A sigil's mark, written in the order of its strokes.
        vec2 uv = (p - a.xy) / (2.0 * a.z);
        vec2 mark = texture(Marks, b.xy + vec2(0.5 + uv.x, 0.5 - uv.y) * vec2(a.w, b.z)).rg;
        float unit = 2.0 * a.z / 22.0;
        float written = 1.0 - smoothstep(drawn - 0.02, drawn + 0.02, mark.g * 0.96 + 0.001);
        if (drawn >= 1.0) written = 1.0;
        float fresh = Flash * exp(-3.2 * max(0.0, age - mark.g * head.z));
        float mana = flow(head.w) * settle;
        result = ink(mark.r * 3.0 * unit, 0.52 * unit, 2.9 * unit, max(length(dFdx(p)), length(dFdy(p))), color, light * (1.0 + 0.9 * mana + 1.4 * fresh), 0.35 * mana + 0.8 * fresh) * written;
    } else if (kind == 3) {
        // The seal a mark lies on: dark glass, brighter towards its edge.
        float far = length(p - a.xy) / a.z;
        float pixel = pixelAt((p - a.xy) / max(length(p - a.xy), 1e-5)) / a.z;
        float inside = 1.0 - smoothstep(1.0 - pixel, 1.0 + pixel, far);
        float mana = flow(head.w) * settle;
        result = lit(color, inside * light * (0.05 + 0.26 * pow(far, 5.0) + 0.3 * mana * (1.0 - 0.6 * far)), inside * b.x) * drawn;
    } else if (kind == 4) {
        // A break. Mana leaves the ring there and thins out. a: where, and which way is out. b: length, width.
        vec2 d = p - a.xy;
        float up = dot(d, a.zw) / b.x, side = dot(d, vec2(-a.w, a.z)) / b.y;
        float t = Time * Motion;
        float bend = (smoke(vec2(up * 2.3 - t * 0.9, 4.0)) - 0.5) * 1.5 * up;
        float open = 0.12 + 0.55 * up;
        float body = exp(-pow((side - bend) / open, 2.0) * 2.4) * smoothstep(-0.02, 0.05, up) * pow(max(0.0, 1.0 - up), 1.6);
        float curl = smoke(vec2(side * 3.2 - bend * 2.0, up * 4.2 - t * 1.5));
        float wisp = body * smoothstep(0.28, 0.78, curl + 0.22 * (1.0 - up)) * 1.5;
        float drop = exp(-dot(d, d) / (b.y * b.y * 0.014));
        float spark = 0.0;
        for (int i = 0; i < 3; i++) {
            float f = fract(t * 0.55 + float(i) / 3.0 + a.x);
            vec2 to = vec2(f * 0.95, (smoke(vec2(f * 2.3 - t * 0.9, 4.0 + float(i))) - 0.5) * 1.3 * f);
            spark += (1.0 - f) * smoothstep(0.0, 0.1, f) * exp(-dot((vec2(up, side * b.y / b.x) - to * vec2(1.0, b.y / b.x)) * b.x, (vec2(up, side * b.y / b.x) - to * vec2(1.0, b.y / b.x)) * b.x) / 0.00035);
        }
        float bright = wisp + 0.8 * drop + spark;
        result = lit(mix(color, vec3(1.0), clamp(0.7 * drop + 0.8 * spark + 0.18 * wisp, 0.0, 0.9)), bright * light, 0.42 * wisp + 0.6 * drop + 0.4 * spark) * drawn;
    } else if (kind == 5) {
        float far = length(corner);
        float soft = pow(max(0.0, 1.0 - far), 2.0);
        float seed = exp(-far * far * 34.0);
        result = lit(mix(color, vec3(1.0), 0.85 * seed), (0.55 * soft + seed) * life * light, (0.2 * soft + 0.6 * seed) * life);
    } else if (kind == 6) {
        // Mana that gathers around the rim before the cast. The nearer the rim is to its limit, the thicker it lies.
        vec2 d = p - a.xy;
        float turn = atan(d.x, d.y) / TAU, out_ = (length(d) - a.z) / a.w;
        if (out_ < 0.0 || out_ > 1.0) discard;
        float t = Time * Motion;
        vec2 q = vec2(turn * 26.0 + out_ * 2.6 + t * 0.55, out_ * 3.0 + t * 0.8);
        // The noise repeats after a full turn, so there is no seam.
        float n = mix(smoke(q), smoke(q - vec2(26.0, 0.0)), smoothstep(-0.5, 0.5, turn));
        float band = pow(1.0 - out_, 2.2) * smoothstep(0.0, 0.04, out_);
        float cloud = band * smoothstep(0.62 - 0.42 * Load, 0.95 - 0.25 * Load, n);
        result = lit(mix(color, vec3(1.0, 0.74, 0.22), smoothstep(0.15, 0.9, Load)), cloud * light * (0.2 + 0.9 * Load), 0.3 * cloud * Load) * drawn * settle;
    } else if (kind == 7) {
        // Light on the ground nearby. The rim is a ring of light, and the color of the ground sends part of it back.
        vec3 normal = normalize(cross(PageRight, PageUp));
        vec3 q = vec3(dot(at, PageRight), dot(at, PageUp), dot(at, normal));
        float flat_ = length(q.xy);
        vec2 near = q.xy / max(flat_, 1e-4) * Page.w;
        vec3 to = vec3(near, 0.0) - q;
        float far2 = dot(to, to);
        float rise = (to.x * PageRight.y + to.y * PageUp.y + to.z * normal.y) / sqrt(far2 + 1e-4);
        float ring = max(0.0, rise * 0.8 + 0.2) / (1.0 + 2.6 * far2);
        float middle = 0.35 / (1.0 + 0.9 * dot(q, q));
        vec3 beam = mix(Page.rgb, vec3(1.0, 0.74, 0.22), 0.8 * smoothstep(0.15, 0.9, Load) * Load);
        float edge = 1.0 - smoothstep(3.6, 5.2, length(at.xz));
        result = vec4(color * beam * (ring + middle) * light * (1.0 + 0.7 * Load * Load) * edge * smoothstep(0.0, 1.2, age), 0.0);
    }
    else if (kind == 8) {
        // The gauge around the rim: gold up to the share of its limit that this cast asks of it, counted from the top.
        vec2 d = p - a.xy;
        float at_ = length(d), turn = mod(atan(d.x, d.y), TAU) / TAU * b.x, tooth = floor(turn);
        vec2 out_ = d / at_;
        float side = abs(fract(turn) - 0.5) * TAU * at_ / b.x;
        float end = a.z + a.w * mix(0.55, 1.0, step(mod(tooth, 10.0), 0.5));
        float across = pixelAt(vec2(out_.y, -out_.x)), along_ = pixelAt(out_);
        float wide = max(b.y, 0.7 * across);
        float body = (1.0 - smoothstep(wide - 0.75 * across, wide + 0.75 * across, side)) * b.y / wide;
        body *= smoothstep(a.z - along_, a.z + along_, at_) * (1.0 - smoothstep(end - along_, end + along_, at_));
        float gold = smoothstep(-0.5, 0.5, Load * b.x - tooth - 0.5) * step(0.001, Load);
        float haze = gold * exp(-pow((at_ - a.z - 0.25 * a.w) / (0.7 * a.w), 2.0)) * 0.3;
        vec3 ink_ = mix(color, vec3(1.0, 0.78, 0.3), gold);
        body *= step(tooth, drawn * b.x);
        result = lit(mix(ink_, vec3(1.0), 0.35 * gold), body * light * mix(0.7, 1.3, gold), body * 0.8) + lit(ink_, haze * light * settle, haze * 0.4);
    } else if (kind == 9) {
        // A film of mana between the rings, thickest at the rim. It drifts slowly and is barely there.
        vec2 d = (p - a.xy) / a.z;
        float far = length(d), t = Time * Motion;
        float turn = atan(d.x, d.y) + 0.35 * far - t * 0.05;
        vec2 q = far * vec2(cos(turn), sin(turn));
        float cloud = smoke(q * 3.2 + vec2(t * 0.05, 3.0)) * smoke(q * 7.0 - vec2(2.0, t * 0.08));
        float thick = (0.05 + 0.5 * pow(far, 5.0) + 0.75 * smoothstep(0.18, 0.5, cloud) * (0.25 + 0.75 * far * far)) * (1.0 - smoothstep(0.985, 1.0, far));
        result = lit(color, 0.42 * thick * light, 0.3 * thick) * smoothstep(0.0, 1.0, drawn);
    }
    result.rgb *= Flow;
    result *= Fade;
    if (max(max(result.r, result.g), max(result.b, result.a)) < 0.003) discard;
    fragColor = result;
}
