#version 150

uniform sampler2D Sampler0;

in vec2 at;

out vec4 fragColor;

void main() {
    if (textureLod(Sampler0, at, 0.0).a < 0.5) discard;
    fragColor = vec4(1.0);
}
