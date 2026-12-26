#version 150

// Bare mana on its way through the open. Each look goes through it step by step and adds up the light that this much mana gives
// there. Lengths are in blocks. The output is premultiplied: light adds to the world, and dense mana covers what is behind it.

uniform sampler2D Prims;      // for every sample along the way: radius, mana in a block, light of a block
uniform sampler2D Marks;
uniform sampler2D SceneDepth;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Unview;          // from the screen back into the world, seen from the eye
uniform vec3 Base;
uniform vec3 Way;
uniform vec4 Size;            // radius of the rim, height, blocks between two samples, how many samples
uniform vec4 Life;            // seconds, blocks a second along, blocks a second around at the rim, how much of all is shown
uniform vec3 Ink;
uniform vec3 Edge;
uniform float Calm;

in vec2 screen;

out vec4 fragColor;

const int STEPS = 56;

float smoke(vec2 p) { return texture(Marks, p * 32.0 / vec2(textureSize(Marks, 0))).b; }

/** Radius, mana and light at this height, blended between the samples. */
vec3 there(float high) {
    float at = clamp(high / Size.z, 0.0, Size.w - 1.001);
    int i = int(at);
    return mix(texelFetch(Prims, ivec2(i, 0), 0).xyz, texelFetch(Prims, ivec2(min(i + 1, int(Size.w) - 1), 0), 0).xyz, fract(at));
}

vec3 back(float depth) {
    vec4 p = Unview * vec4(screen, depth, 1.0);
    return p.xyz / p.w;
}

/** Streaks that run along with it. Seen from two sides, so there is no seam. */
float streaks(vec2 q, float high, float seed) {
    float run = high * 0.055 - Life.x * Life.y * 0.055;
    float a = smoke(vec2(q.x * 1.9 + seed, run)), b = smoke(vec2(q.y * 1.9 + 5.3 - seed, run + 3.7));
    float c = smoke(vec2((q.x + q.y) * 4.1, run * 2.1 + seed));
    return a * b * 2.2 + 0.35 * c;
}

void main() {
    vec3 look = normalize(back(1.0) - back(-1.0));
    float depth = texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r;
    float ends = depth >= 1.0 ? 400.0 : length(back(depth * 2.0 - 1.0));

    // The part of the look inside a cylinder around all of it.
    float reach = Size.x + 5.0;
    float along = dot(look, Way), start = dot(-Base, Way);
    vec3 side = look - Way * along, off = -Base - Way * start;
    float a = dot(side, side), b = dot(side, off), c = dot(off, off) - reach * reach;
    float near = 0.0, far = ends;
    if (a > 1e-6) {
        float root = b * b - a * c;
        if (root <= 0.0) discard;
        root = sqrt(root);
        near = max(near, (-b - root) / a);
        far = min(far, (-b + root) / a);
    } else if (c > 0.0) discard;
    if (abs(along) > 1e-5) {
        float one = -start / along, two = (Size.y - start) / along;
        near = max(near, min(one, two));
        far = min(far, max(one, two));
    } else if (start < 0.0 || start > Size.y) discard;
    if (far <= near) discard;

    // Closest to the axis the steps are short, since that is where it is dense.
    float middle = a > 1e-6 ? clamp(-b / a, near, far) : near;
    float jitter = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    vec3 right = normalize(cross(Way, abs(Way.y) > 0.9 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0))), ahead = cross(Way, right);
    vec4 sum = vec4(0.0);
    float before = near;
    for (int i = 0; i < STEPS && sum.a < 0.985; i++) {
        float s = (float(i) + 1.0) / float(STEPS) * 2.0 - 1.0, bent = s * abs(s) * (0.35 + 0.65 * abs(s));
        float to = s < 0.0 ? middle + bent * (middle - near) : middle + bent * (far - middle);
        float size = to - before;
        if (size <= 0.0) continue;
        vec3 p = look * (before + size * jitter) - Base;
        before = to;
        float high = dot(p, Way);
        vec3 has = there(high);
        if (has.y < 0.01) continue;
        vec2 flat_ = vec2(dot(p, right), dot(p, ahead));
        float r = length(flat_) / has.x;
        // It turns as fast as it does for whoever is caught in it.
        float turn = -Life.x * min(20.0, Life.z * Size.x / has.x) / has.x + 0.9 * log(1.0 + high);
        vec2 q = mat2(cos(turn), sin(turn), -sin(turn), cos(turn)) * flat_ / has.x;
        float grain = mix(streaks(q * (0.8 + 0.12 * has.x), high, 0.0), 0.6, 0.6 * Calm);
        float inside = 1.0 - smoothstep(0.80, 1.06, r + 0.22 * (grain - 0.5));
        float ends_ = smoothstep(0.0, 1.5, high) * (1.0 - smoothstep(Size.y - 10.0, Size.y, high));
        // What burns shines by itself. Thin mana only shows as a faint veil, by the root of how much there is.
        float veil = 0.012 * sqrt(has.y) * smoothstep(0.42, 0.95, grain) * (0.35 + 0.65 * smoothstep(0.35, 1.0, r));
        float burns = has.z * (0.04 + 1.5 * pow(grain, 3.2)) * (0.55 + 0.75 * exp(-3.5 * r * r));
        float light = (veil + burns) * inside;
        // The air around it is lit up by all of it.
        float halo = has.z * has.x * 0.10 * exp(-max(0.0, r - 0.9) * has.x * 0.75) * (1.0 - smoothstep(reach * 0.6, reach, r * has.x));
        float white = clamp(has.z * inside * (0.25 + 1.5 * grain * grain) * (1.3 - r), 0.0, 1.0);
        vec3 color = mix(mix(Edge, Ink, clamp(0.35 + grain, 0.0, 1.0)), vec3(1.0, 0.985, 0.95), white);
        float cover = 1.0 - exp(-size * (light * 0.9 + 0.10 * halo));
        vec3 shine = color * (1.0 - exp(-size * light * 1.1)) + mix(Edge, Ink, 0.7) * (1.0 - exp(-size * halo * 0.5));
        sum += vec4(shine, cover) * (1.0 - sum.a) * ends_;
    }
    sum *= Life.w;
    if (max(max(sum.r, sum.g), max(sum.b, sum.a)) < 0.003) discard;
    fragColor = vec4(sum.rgb, clamp(sum.a, 0.0, 1.0));
}
