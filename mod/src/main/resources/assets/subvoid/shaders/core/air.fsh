#version 150

// In a small picture: light in dusty air, and everything bright enough to glow. Both are blurred afterwards
#moj_import <subvoid:sky.glsl>
#moj_import <subvoid:shadow.glsl>

uniform sampler2D Color;
uniform vec4 Sunlight;
uniform vec4 Air;
uniform float Seed;

in vec2 at;

out vec4 fragColor;

const int STEPS = 28;

void main() {
    vec3 color = texture(Color, at).rgb;
    float peak = max(color.r, max(color.g, color.b));
    vec3 glow = color * smoothstep(0.80, 1.0, peak);

    float shaft = 0.0;
    if (Reach > 0.0 && LightAmount * Air.y > 0.0) {
        vec3 end = place(at, texture(Depth, at).r);
        float far = length(end);
        vec3 dir = end / far;
        float length_ = min(far, Reach);
        float start = random(gl_FragCoord.xy + Seed);
        for (int i = 0; i < STEPS; i++) {
            float along = (float(i) + start) / float(STEPS);
            shaft += lightAt(dir * length_ * along, 0.0008);
        }
        float towards = max(dot(dir, LightDirection), 0.0);
        shaft /= float(STEPS);
        // Rays show between shadows. In the open the light is part of the haze already
        shaft *= (1.0 - 0.85 * shaft) * length_ / Reach * (0.10 + 0.45 * pow(towards, 4.0) + 0.6 * pow(towards, 24.0));
    }
    fragColor = vec4(glow, shaft);
}
