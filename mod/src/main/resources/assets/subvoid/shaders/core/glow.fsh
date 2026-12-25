#version 150

uniform sampler2D Sampler0;

in vec2 at;
in vec4 tint;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, at);
    if (color.a < 0.5) discard;
    fragColor = vec4(color.rgb * tint.rgb, 1.0);
}
