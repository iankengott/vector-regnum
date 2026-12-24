#version 150

in vec3 Position;
in vec2 UV0; // which part of the drawing, which corner

uniform sampler2D Prims;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Time;
uniform float Motion;

flat out int part;
out vec3 at;
out vec2 corner;
out float life;

void main() {
    part = int(UV0.x + 0.5);
    int c = int(UV0.y + 0.5);
    corner = vec2((c == 1 || c == 2) ? 1.0 : -1.0, c >= 2 ? 1.0 : -1.0);
    at = Position;
    life = 1.0;
    vec4 head = texelFetch(Prims, ivec2(0, part), 0);
    vec4 view;
    if (int(head.x + 0.5) == 5) {
        // A mote rises off the ring, turns with it a little and goes out. It always faces the eye.
        vec4 seed = texelFetch(Prims, ivec2(3, part), 0);
        float t = fract(Time * seed.z * Motion + seed.x);
        float turn = (seed.y - 0.5) * 0.5 * t;
        vec2 from = texelFetch(Prims, ivec2(2, part), 0).xy * (1.0 + 0.16 * t * (seed.y + 0.3));
        vec2 to = mat2(cos(turn), sin(turn), -sin(turn), cos(turn)) * from;
        float sway = sin(t * 5.0 + seed.x * 40.0) * 0.05;
        view = ModelViewMat * vec4(to + sway, (seed.w - 0.5) * 0.9 * t, 1.0);
        view.xy += corner * texelFetch(Prims, ivec2(2, part), 0).z;
        life = sin(3.14159 * t);
    } else {
        view = ModelViewMat * vec4(Position, 1.0);
    }
    gl_Position = ProjMat * view;
}
