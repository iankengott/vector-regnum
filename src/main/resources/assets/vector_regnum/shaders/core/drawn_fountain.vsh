#version 150

// The whole picture. The other shader leaves out all that is beside the flow.

in vec3 Position;
in vec2 UV0; // which corner

out vec2 screen;

void main() {
    screen = UV0 * 2.0 - 1.0 + Position.xy;
    gl_Position = vec4(screen, 0.0, 1.0);
}
