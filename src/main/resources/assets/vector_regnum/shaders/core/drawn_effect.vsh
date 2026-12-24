#version 150

// Moves every piece of an effect. The processor only names an effect's parts; how each spark or strand
// moves is worked out here from its number, so a hundred sparks cost as much as one.

in vec3 Position;
in vec2 UV0; // which part of the effect, which corner of which piece

uniform sampler2D Prims;
uniform sampler2D Scene;      // the finished picture without effects
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

flat out int part;
flat out vec4 rnd;
out vec2 uv;      // across the piece, -1..1
out float along;  // ribbons: 0..1 from start to end. Others: how much of its life has gone
out float run;    // ribbons: blocks from the start
out vec3 at;      // from the eye
flat out float day; // how bright the surroundings are, for what shows its own surface
flat out vec3 root; // a crystal: where it stands
flat out vec3 lie;  // and which way it points

const float TAU = 6.2831853;

vec4 hash(float n, float seed) {
    vec4 p = fract(vec4(n * 0.1031 + seed * 0.713, n * 0.1130 + seed * 0.317, n * 0.0973 + seed * 0.529, n * 0.1099 + seed * 0.911) + 0.137);
    p += dot(p, p.wzxy + 33.33);
    return fract((p.xxyz + p.yzzw) * p.zywx);
}

vec3 sideOf(vec3 way) { return normalize(cross(way, abs(way.y) < 0.94 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0))); }

vec4 texel(int i) { return texelFetch(Prims, ivec2(i, part), 0); }

/** A point of a ribbon. k: which joint, u: how far along. */
vec3 strand(float u, float k, vec3 a, vec3 b, vec3 bend, vec4 form, float mode, float seed, float time) {
    vec3 p = mix(a, b, u) + bend * 4.0 * u * (1.0 - u);
    vec3 way = b - a + bend * 4.0 * (1.0 - 2.0 * u);
    float size = length(way);
    if (size < 1e-4) return p;
    vec3 s = sideOf(way / size), t = cross(way / size, s);
    float free = smoothstep(0.0, 0.32, u) * smoothstep(0.0, 0.12, 1.0 - u);
    if (mode < 0.5) {
        float q = u * form.y * TAU + form.z - time * form.w;
        p += (s * sin(q) + t * sin(q * 1.37 + 1.3 + seed * 9.0)) * form.x * free;
    } else if (mode < 1.5) {
        float q = u * form.y * TAU + form.z + time * form.w;
        p += (s * cos(q) + t * sin(q)) * form.x * free;
    } else if (mode < 2.5) {
        vec4 h = hash(k, seed + form.z);
        vec4 g = hash(floor(k / 4.0), seed + form.z + 0.37), g2 = hash(floor(k / 4.0) + 1.0, seed + form.z + 0.37);
        vec2 slow = mix(g.xy, g2.xy, fract(k / 4.0)) - 0.5;
        p += (s * ((h.x - 0.5) * 0.62 + slow.x * 1.5) + t * ((h.y - 0.5) * 0.62 + slow.y * 1.5)) * form.x * free;
    } else if (mode < 3.5) {
        // A cone: wide at the start, closed at the end.
        float q = u * form.y * TAU + form.z + time * form.w;
        p += (s * cos(q) + t * sin(q)) * form.x * (1.0 - u) * smoothstep(0.0, 0.08, u);
    } else {
        // A standing wave in one plane.
        p += (s * cos(form.z) + t * sin(form.z)) * sin(u * form.y * TAU * 0.5) * cos(time * form.w) * form.x;
    }
    return p;
}

vec3 cone(vec3 axis, float least, vec4 h) {
    float c = mix(least, 1.0, h.x), r = sqrt(max(0.0, 1.0 - c * c));
    vec3 s = sideOf(axis), t = cross(axis, s);
    return axis * c + (s * cos(h.y * TAU) + t * sin(h.y * TAU)) * r;
}

vec3 rotate(vec3 v, vec3 axis, float angle) {
    return v * cos(angle) + cross(axis, v) * sin(angle) + axis * dot(axis, v) * (1.0 - cos(angle));
}

float rand(float n) { return fract(sin(n * 91.345 + 3.7) * 47453.5453); }

/** One crystal of a group. f: how far apart, how tall, how wide, how many. g: in a ring or not, how far they lean, how big they are by now. size: height and width. */
void crystal(float k, vec3 foot, vec4 f, vec4 g, float seed, out vec3 stands, out vec3 points, out vec2 size, out vec2 own) {
    float h = rand(k * 3.7 + seed * 91.0), h2 = rand(k * 5.3 + seed * 57.0 + 2.0);
    float turn = (k + 0.7 * h) / f.w * TAU + seed * 40.0, first = mix(step(0.5, k), 1.0, g.x);
    vec3 away = vec3(cos(turn), 0.0, sin(turn));
    stands = foot + away * f.x * mix(first * (0.35 + 0.65 * h2), 0.9 + 0.2 * h2, g.x) * mix(1.0, g.z, 1.0 - g.x);
    points = normalize(vec3(0.0, 1.0, 0.0) + away * g.y * (first * (0.4 + 0.9 * h) + 0.12));
    size = vec2(f.y * (0.50 + 0.50 * h) * mix(1.25, 1.0, first), f.z * (0.65 + 0.55 * h2)) * g.z;
    own = vec2(h, h2);
}

float daylight() {
    float sum = 0.0;
    for (int i = 0; i < 6; i++) sum += dot(textureLod(Scene, vec2(0.2 + 0.3 * float(i % 3), 0.22 + 0.30 * float(i / 3)), 0.0).rgb, vec3(0.33));
    return clamp(sum / 6.0 * 1.7 + 0.13, 0.0, 1.0);
}

void main() {
    part = int(UV0.x + 0.5);
    int code = int(UV0.y + 0.5), c = code & 3;
    float index = float(code >> 2);
    vec2 corner = vec2((c == 1 || c == 2) ? 1.0 : -1.0, c >= 2 ? 1.0 : -1.0);
    vec4 head = texel(0), a = texel(3), b = texel(4), f = texel(5), g = texel(6), w = texel(7);
    int kind = int(head.x + 0.5);
    day = kind > 1 ? daylight() : 0.0;
    float seed = head.z;
    rnd = hash(index, seed);
    uv = corner;
    along = 0.0;
    run = 0.0;
    root = lie = vec3(0.0);
    vec3 p;
    bool gone = false;
    if (kind == 0) {
        // A ribbon that turns its flat side to the eye. w: where it starts and ends, time, how many pieces.
        float k = index + step(0.0, corner.x);
        float u = mix(w.x, w.y, k / w.w), step_ = (w.y - w.x) / w.w;
        p = strand(u, k, a.xyz, b.xyz, f.xyz, g, f.w, seed, w.z);
        // A wide ribbon can't turn tighter than it is wide, or it folds over itself.
        float wide = mix(a.w, b.w, u), span = clamp(1.5 * wide / max(step_ * length(b.xyz - a.xyz), 1e-4), 1.0, 8.0);
        // One that jumps from joint to joint keeps to its joints.
        if (f.w > 1.5 && f.w < 2.5) span = 1.0;
        vec3 way = strand(u + step_ * span, k + span, a.xyz, b.xyz, f.xyz, g, f.w, seed, w.z) - strand(u - step_ * span, k - span, a.xyz, b.xyz, f.xyz, g, f.w, seed, w.z);
        vec3 side = cross(way, p);
        float size = length(side);
        float level = smoothstep(0.0, 0.7, size / max(length(way) * length(p), 1e-6));
        p += side / max(size, 1e-6) * corner.y * wide * mix(1.0, 0.15 + 0.85 * level, smoothstep(1.0, 3.0, span));
        along = u;
        run = u * length(b.xyz - a.xyz);
        gone = w.y - w.x < 1e-4;
        uv = vec2(mix(-1.0, 1.0, k / w.w), corner.y);
    } else if (kind == 1) {
        // Many small pieces. f: speed, drag, gravity, how they move. g: life, how long until the last one starts, orbit, ease.
        float mode = f.w, life = g.x * (0.55 + 0.45 * rnd.x), t = w.x - g.y * rnd.w;
        vec4 h = hash(index + 91.0, seed + 0.23);
        if (w.y > 0.5) t = fract(w.x / life + rnd.w) * life;
        gone = t < 0.0 || t >= life;
        t = clamp(t, 0.0, life);
        along = t / life;
        vec3 move = vec3(0.0);
        float size = a.w * mix(0.45, 1.0, rnd.y);
        if (mode < 1.5) {
            vec3 way = mode < 0.5 ? cone(normalize(b.xyz), b.w, h) : cone(vec3(0.0, 1.0, 0.0), -1.0, h);
            float speed = f.x * mix(0.35, 1.0, rnd.z), drag = max(f.y, 0.01);
            float went = speed * (1.0 - exp(-drag * t)) / drag;
            p = a.xyz + way * went - vec3(0.0, 0.5 * f.z * t * t, 0.0);
            if (mode > 0.5) p += b.xyz * rnd.w;
            p += vec3(sin(t * 5.0 + rnd.x * 40.0), 0.0, cos(t * 4.3 + rnd.y * 40.0)) * g.z * t;
            move = way * speed * exp(-drag * t) - vec3(0.0, f.z * t, 0.0);
        } else if (mode < 2.5) {
            // Drawn in to the middle.
            vec3 from = cone(vec3(0.0, 1.0, 0.0), -1.0, h) * b.w * mix(0.5, 1.0, rnd.z);
            float left = pow(1.0 - along, g.w);
            p = rotate(from, normalize(b.xyz), g.z * along) * left;
            move = -p;
            p += a.xyz;
        } else if (mode < 3.5) {
            // Held around the middle.
            vec3 from = cone(vec3(0.0, 1.0, 0.0), -1.0, h);
            p = rotate(from, normalize(b.xyz), g.z * w.x * mix(0.7, 1.3, rnd.z)) * b.w;
            move = p;
            p += a.xyz;
            along = 0.3;
            gone = false;
        } else {
            // Lifted off the ground below, then drawn in.
            float s = along * along * (3.0 - 2.0 * along);
            vec3 from = vec3(cos(h.x * TAU), 0.0, sin(h.x * TAU)) * b.w * (0.35 + 0.65 * h.y) - vec3(0.0, g.w, 0.0);
            p = a.xyz + mix(from, vec3(0.0), s) + vec3(cos(h.x * TAU + s * g.z), 0.0, sin(h.x * TAU + s * g.z)) * 0.5 * b.w * s * (1.0 - s) * 4.0;
            move = vec3(0.0, 1.0, 0.0);
        }
        size *= mix(1.0, w.z, along);
        vec3 eye = -normalize(p), up = vec3(0.0, 1.0, 0.0);
        vec3 right = normalize(cross(up, eye) + vec3(1e-5, 0.0, 0.0));
        up = cross(eye, right);
        vec2 q;
        if (w.w > 1.0) {
            // Drawn out along its way.
            vec2 flat_ = vec2(dot(move, right), dot(move, up));
            float fast = length(flat_);
            vec2 dir = fast > 1e-5 ? flat_ / fast : vec2(0.0, 1.0);
            q = dir * corner.y * w.w + vec2(dir.y, -dir.x) * corner.x;
        } else {
            float turn = rnd.x * TAU + (rnd.y - 0.5) * abs(w.w) * 12.0 * t;
            q = mat2(cos(turn), sin(turn), -sin(turn), cos(turn)) * corner;
        }
        p += (right * q.x + up * q.y) * size;
    } else if (kind == 2 && int(head.y + 0.5) == 46) {
        // The reach of a blast. One picture close to the eye that covers the whole ball, also from inside it.
        float away = max(length(a.xyz), 1e-4), tight = a.w / away, inside = step(0.80, tight);
        vec3 ahead = normalize(mix(a.xyz / away, -vec3(ModelViewMat[0][2], ModelViewMat[1][2], ModelViewMat[2][2]), inside));
        vec3 right = sideOf(ahead), up = cross(right, ahead);
        float wide = mix(tight / sqrt(max(1.0 - tight * tight, 0.05)) * 1.03, 4.0, inside);
        p = (ahead + (right * corner.x + up * corner.y) * wide) * 0.4;
    } else if (kind == 2 && int(head.y + 0.5) == 48) {
        // One crystal for each piece, the far ones first, so that the near ones cover them.
        vec3 foot = a.xyz - vec3(0.0, f.y * 0.45, 0.0);
        int many = int(f.w + 0.5), mine = 0;
        vec2 size, own;
        for (int i = 0; i < many; i++) {
            crystal(float(i), foot, f, g, seed, root, lie, size, own);
            float away = length(root + lie * size.x * 0.5);
            int before = 0;
            for (int j = 0; j < many; j++) {
                vec3 r2, l2;
                vec2 s2, o2;
                crystal(float(j), foot, f, g, seed, r2, l2, s2, o2);
                float other = length(r2 + l2 * s2.x * 0.5);
                if (other > away || other == away && j < i) before = before + 1;
            }
            if (before == int(index + 0.5)) mine = i;
        }
        crystal(float(mine), foot, f, g, seed, root, lie, size, own);
        rnd = vec4(own, size);
        // Just as large as the crystal looks. Its near end looks larger than its middle.
        vec3 middle = root + lie * size.x * 0.5;
        float far_ = max(length(middle), 1e-4), thick = size.y * 1.25;
        vec3 eye = -middle / far_, seen = lie - eye * dot(lie, eye);
        float flat_ = length(seen), nearer = far_ / max(far_ - 0.5 * size.x * abs(dot(lie, eye)) - thick, far_ * 0.15);
        vec3 up = flat_ > 0.02 ? seen / flat_ : sideOf(eye), right = cross(up, eye);
        p = middle + (right * corner.x * thick + up * corner.y * (0.5 * size.x * flat_ + thick)) * nearer;
        gone = size.y <= 0.0;
    } else if (kind == 2) {
        // One picture that faces the eye. b: the way it lies, and how much longer than wide.
        p = a.xyz;
        vec3 eye = -normalize(p);
        vec3 lie = b.xyz - eye * dot(b.xyz, eye);
        float flat_ = length(lie);
        vec3 up = flat_ > 0.02 ? lie / flat_ : sideOf(eye);
        vec3 right = cross(up, eye);
        float stretch = 1.0 + (b.w - 1.0) * min(1.0, flat_);
        p += (right * corner.x + up * corner.y * stretch) * a.w;
        uv.y *= 1.0;
        along = stretch;
    } else {
        // One picture that lies across b.
        vec3 normal = normalize(b.xyz), s = sideOf(normal), t = cross(normal, s);
        p = a.xyz + (s * corner.x + t * corner.y) * a.w;
    }
    at = p;
    gl_Position = gone ? vec4(0.0, 0.0, 2.0, 1.0) : ProjMat * ModelViewMat * vec4(p, 1.0);
}
