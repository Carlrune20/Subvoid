#version 150

uniform sampler2D Color;
uniform vec2 Step;

in vec2 at;

out vec4 fragColor;

void main() {
    vec4 sum = texture(Color, at) * 0.227;
    sum += (texture(Color, at + Step * 1.385) + texture(Color, at - Step * 1.385)) * 0.316;
    sum += (texture(Color, at + Step * 3.231) + texture(Color, at - Step * 3.231)) * 0.0703;
    fragColor = sum;
}
