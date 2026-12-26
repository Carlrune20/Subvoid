#version 150

// What of the glow reaches the eyes: nothing through walls, and some of it through water, glass, or both
#moj_import <subvoid:surface.glsl>

uniform sampler2D Glows;       // everything that glows, as if nothing stood in front of it
uniform sampler2D GlowsDepth;
uniform sampler2D Color;       // the picture of the world, where the glass has colored what is behind it
uniform sampler2D Depth;       // the closest thing, even if it is water or glass
uniform sampler2D SolidDepth;  // the closest thing that is neither
uniform mat4 FromScreen;

in vec2 at;

out vec4 fragColor;

// How fast water takes each color away, for every block
const vec3 WATER = vec3(0.16, 0.055, 0.045);

// Depth is close to 1 minus a distance divided by another, so this allows a few thousandths of the distance
bool behind(float bright, float depth) { return 1.0 - bright < (1.0 - depth) * 0.996; }

float distanceTo(float depth) {
    vec4 p = FromScreen * vec4(vec3(at, depth) * 2.0 - 1.0, 1.0);
    return length(p.xyz / p.w);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 bright = texelFetch(Glows, pixel, 0);
    fragColor = bright;
    if (bright.a == 0.0) return;
    float there = texelFetch(GlowsDepth, pixel, 0).r, front = texelFetch(Depth, pixel, 0).r;
    if (!behind(there, front)) return;
    fragColor = vec4(0.0);
    if (behind(there, texelFetch(SolidDepth, pixel, 0).r)) return;

    // The frame of a window is drawn together with its glass, but nothing shines through it
    float code = texelFetch(Surface, pixel, 0).a;
    if (code > 0.0 && code < 1.0) return;
    vec3 through = vec3(1.0);
    if (code > 0.0 && code < 2.0) through = exp(-WATER * (distanceTo(there) - distanceTo(front)));
    else if (code > 2.0) through = vec3(0.35 + 0.65 * fract(code));
    // The picture already shows the light through all that is in front of it, so it knows the color of the glass
    vec3 color = texelFetch(Color, pixel, 0).rgb;
    float peak = max(bright.r, max(bright.g, bright.b));
    vec3 hue = color / max(max(color.r, max(color.g, color.b)), 0.02);
    bright.rgb = mix(bright.rgb, hue * peak, code > 2.0 ? 0.5 : 0.2) * through;
    fragColor = vec4(bright.rgb, bright.a * max(through.r, max(through.g, through.b)));
}
