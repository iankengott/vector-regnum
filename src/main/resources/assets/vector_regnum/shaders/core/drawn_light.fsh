#version 150

// The light effects throw on what is around them. Where the world is and which way it faces is read from the
// finished picture. All lights share this one pass, so ten casters cost hardly more than one.

uniform sampler2D Prims;
uniform sampler2D Scene;
uniform sampler2D SceneDepth;
uniform vec2 Lamps;

in vec4 ray;
flat in vec4 deep;

out vec4 fragColor;

void main() {
    float depth = texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r;
    vec4 there = ray + deep * (2.0 * depth - 1.0);
    vec3 p = there.xyz / there.w;
    vec3 face = normalize(cross(dFdx(p), dFdy(p)) + vec3(1e-9));
    face *= -sign(dot(face, p));
    vec3 sum = vec3(0.0);
    if (depth < 1.0) {
        for (int i = 0; i < int(Lamps.y + 0.5); i++) {
            int row = int(Lamps.x + 0.5) + i;
            vec4 lamp = texelFetch(Prims, ivec2(3, row), 0);
            vec3 to = lamp.xyz - p;
            float d2 = dot(to, to), share = max(0.0, 1.0 - d2 / (lamp.w * lamp.w));
            if (share > 0.0) {
                float falls = max(0.0, dot(face, to) * inversesqrt(d2 + 1e-6)) * 0.85 + 0.15;
                sum += texelFetch(Prims, ivec2(1, row), 0).rgb * (texelFetch(Prims, ivec2(0, row), 0).w * share * share * falls / (1.0 + 0.5 * d2));
            }
        }
    }
    if (sum.r + sum.g + sum.b < 0.002) discard;
    // Many lights in one place add up more and more slowly, as they do for the eye.
    float most = max(max(sum.r, sum.g), sum.b);
    if (most > 0.8) sum *= (0.8 + 0.8 * log(most / 0.8)) / most;
    vec3 skin = texelFetch(Scene, ivec2(gl_FragCoord.xy), 0).rgb;
    skin = (skin + 0.02) / (max(max(skin.r, skin.g), skin.b) + 0.16);
    fragColor = vec4(skin * sum, 0.0);
}
