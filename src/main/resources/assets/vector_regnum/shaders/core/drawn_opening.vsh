#version 150

// One picture close to the eye that covers a mouth and what turns around it, also from inside.

in vec3 Position;
in vec2 UV0; // which corner

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Centre; // from the eye
uniform vec2 Axes;   // half its width and half its height, in blocks

out vec3 at;

void main() {
    vec2 corner = UV0 * 2.0 - 1.0;
    // As far as REACH in the other shader.
    float away = max(length(Centre), 1e-4), tight = 1.9 * max(Axes.x, Axes.y) / away, inside = step(0.80, tight);
    vec3 ahead = normalize(mix(Centre / away, -vec3(ModelViewMat[0][2], ModelViewMat[1][2], ModelViewMat[2][2]), inside));
    vec3 right = normalize(cross(ahead, mix(vec3(0.0, 1.0, 0.0), vec3(1.0, 0.0, 0.0), step(0.94, abs(ahead.y)))));
    vec3 up = cross(right, ahead);
    float wide = mix(tight / sqrt(max(1.0 - tight * tight, 0.05)) * 1.03, 4.0, inside);
    at = (ahead + (right * corner.x + up * corner.y) * wide) * 0.4 + Position;
    gl_Position = ProjMat * ModelViewMat * vec4(at, 1.0);
}
