#version 150

// A small picture of everything that glows, averaged so that even the smallest lamps do not flicker
#moj_import <subvoid:bright.glsl>
#moj_import <subvoid:sky.glsl>
#moj_import <subvoid:far.glsl>
#moj_import <subvoid:haze.glsl>

uniform sampler2D Depth;
uniform float Hidden;
uniform float Haze;

in vec2 at;

out vec4 fragColor;

void main() {
    ivec2 size = textureSize(Bright, 0), corner = ivec2(gl_FragCoord.xy) * 4;
    vec3 sum = vec3(0.0);
    for (int x = 0; x < 4; x++)
        for (int y = 0; y < 4; y++) {
            ivec2 pixel = min(corner + ivec2(x, y), size - 1);
            vec4 bright = texelFetch(Bright, pixel, 0);
            if (bright.a == 0.0) continue;
            float depth = texelFetch(BrightDepth, pixel, 0).r;
            if (Hidden > 0.5) bright.rgb *= seen(depth, texelFetch(Depth, pixel, 0).r);
            // The usual near plane gives the distance
            float far = 0.05 / max(1.0 - depth, 0.0001);
            sum += bright.rgb * (1.0 - Hidden * haze(far, Haze));
        }
    fragColor = vec4(sum / 16.0, 1.0);
}
