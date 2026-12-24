#version 150

// One rectangle around everything the lights of this frame can reach.

in vec3 Position;
in vec2 UV0; // which corner

uniform sampler2D Prims;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 Lamps; // the first row and how many

out vec4 ray;       // the world at the middle depth of this pixel
flat out vec4 deep; // what one step of depth adds

void main() {
    mat4 all = ProjMat * ModelViewMat;
    vec2 low = vec2(1.0), high = vec2(-1.0);
    for (int i = 0; i < int(Lamps.y + 0.5); i++) {
        vec4 lamp = texelFetch(Prims, ivec2(3, int(Lamps.x + 0.5) + i), 0);
        for (int c = 0; c < 8; c++) {
            vec4 p = all * vec4(lamp.xyz + lamp.w * vec3(float(c & 1) * 2.0 - 1.0, float(c >> 1 & 1) * 2.0 - 1.0, float(c >> 2) * 2.0 - 1.0), 1.0);
            if (p.w < 0.05) {
                low = vec2(-1.0);
                high = vec2(1.0);
            } else {
                low = min(low, p.xy / p.w);
                high = max(high, p.xy / p.w);
            }
        }
    }
    vec2 spot = mix(max(low, vec2(-1.0)), min(high, vec2(1.0)), UV0);
    mat4 back = inverse(all);
    ray = back * vec4(spot, 0.0, 1.0);
    deep = back[2];
    gl_Position = vec4(spot, 0.0, 1.0);
}
