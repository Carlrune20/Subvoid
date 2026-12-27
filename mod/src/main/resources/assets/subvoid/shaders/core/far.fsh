#version 150

// Land beyond the chunks that the game has, with the same light on its sides as blocks have
#moj_import <subvoid:sky.glsl>

uniform sampler2D LightMap;
uniform sampler2D Ready;    // one pixel for each chunk around the camera, bright if the game draws it itself
uniform vec2 ReadyFrom;     // where the camera is in it, in blocks
uniform float Lit;          // 0 if the light on the world is off, which brings the haze otherwise
uniform float FarReach;
uniform float Mirrors;      // whether water mirrors the sky
uniform vec4 Air;

#moj_import <subvoid:haze.glsl>
#moj_import <subvoid:mirror.glsl>

in vec3 here;
in vec4 color;
flat in vec3 side;

out vec4 fragColor;

void main() {
    // The side of a block belongs to that block, not to the one in front of it
    ivec2 chunk = ivec2(floor((here.xz - side.xz * 0.05 + ReadyFrom) / 16.0));
    if (all(greaterThanEqual(chunk, ivec2(0))) && all(lessThan(chunk, textureSize(Ready, 0))) && texelFetch(Ready, chunk, 0).r > 0.5) discard;
    float light = side.y > 0.5 ? 1.0 : side.y < -0.5 ? 0.5 : abs(side.z) > 0.5 ? 0.8 : 0.6;
    // The highest bit is for water, the others say how bright lamps make it
    float lamps = mod(floor(color.a * 255.0 + 0.5), 128.0);
    vec3 shown = color.rgb * light * texture(LightMap, vec2(lamps + 0.5, 15.5) / 16.0).rgb;
    bool water = Mirrors > 0.5 && color.a > 0.5 && side.y > 0.5;
    if (water) {
        vec3 dir = normalize(here);
        // Waves too small to see from here lean towards the eyes, so it mirrors less, and more of the sky above the horizon
        shown = mix(shown, skyMirror(vec3(dir.x, 0.18 - dir.y, dir.z), 3.0), waterFresnel(0.16 - dir.y));
    }
    if (Lit < 0.5) shown = mix(shown, hazeColor(normalize(here)), haze(length(here), Air.x));
    // DOWN, UP, NORTH, SOUTH, WEST, EAST and water, as far.glsl reads it
    float number = side.y < -0.5 ? 1.0 : side.y > 0.5 ? 2.0 : side.z < -0.5 ? 3.0 : side.z > 0.5 ? 4.0 : side.x < -0.5 ? 5.0 : 6.0;
    if (water) number = 7.0;
    fragColor = vec4(shown, number / 255.0);
}
