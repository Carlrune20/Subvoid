#version 150

// Blocks once more, but instead of their color this says which way each pixel leans and how it mirrors light
#moj_import <subvoid:surface.glsl>

#moj_import <subvoid:waves.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Normals;
uniform sampler2D Shines;    // smooth, shine, and what it is: 0.5 for water, 1 for glass
uniform sampler2D Behind;    // depth of the finished picture
uniform float Materials;     // 0 if the player only wants water and glass
uniform float Clear;         // 1 for what is drawn like glass, with the frames of windows
in vec2 at;
in vec3 here;
in float sky;

out vec4 fragColor;

// Which way water leans, and how much of its waves is too small to see
vec4 water(vec3 side, bool falling) {
    vec3 p = here + Eye64;
    if (abs(side.y) < 0.3) {
        if (!falling) return vec4(side, 0.0);
        // It runs down
        vec3 along = normalize(vec3(-side.z, 0.0, side.x));
        vec2 q = vec2(dot(p, along), p.y + Clock * 3.0);
        vec3 found = waves(q, length(fwidth(q)) * 0.5, 0.8);
        return vec4(normalize(side - along * found.x - vec3(0.0, found.y * 0.4, 0.0)), found.z);
    }
    // Water under a roof is calm
    vec3 found = waves(p.xz, max(length(dFdx(p.xz)), length(dFdy(p.xz))) * 0.5, mix(0.3, 1.0, smoothstep(4.0, 15.0, sky)));
    return vec4(normalize(side - vec3(found.x, 0.0, found.y) * sign(side.y)), found.z);
}

void main() {
    vec3 shine = texture(Shines, at).rgb;
    float kind = textureLod(Shines, at, 0.0).b;
    if (kind < 0.25 && Materials + Clear < 0.5) discard;
    float solid = texture(Sampler0, at).a;
    if (kind < 0.75 && solid < 0.1) discard;
    float behind = texelFetch(Behind, ivec2(gl_FragCoord.xy), 0).r;
    // Something else is in front of it. Depth is close to 1 minus a distance divided by another
    if (1.0 - gl_FragCoord.z < (1.0 - behind) * 0.998) discard;
    bool front = (1.0 - gl_FragCoord.z) * 0.996 > 1.0 - behind;

    vec3 px = dFdx(here), py = dFdy(here);
    vec3 side = normalize(cross(px, py));
    if (dot(side, here) > 0.0) side = -side;
    vec3 leaning = side;
    if (kind > 0.25 && kind < 0.75) {
        vec4 found = water(side, shine.r < 0.95);
        leaning = found.xyz;
        shine.r = 1.0 - clamp(sqrt(found.w) * 1.6, 0.0, 0.4);
    }
    else if (Materials > 0.5) {
        vec2 tx = dFdx(at), ty = dFdy(at);
        float turn = tx.x * ty.y - ty.x * tx.y;
        vec2 lean = texture(Normals, at).rg * 2.0 - 1.004;
        if (abs(turn) > 1e-14 && dot(lean, lean) > 0.0001) {
            vec3 across = normalize((px * ty.y - py * tx.y) * sign(turn)), down = normalize((py * tx.x - px * ty.x) * sign(turn));
            leaning = normalize(across * lean.x + down * lean.y + side * sqrt(max(1.0 - dot(lean, lean), 0.1)));
        }
    }
    // Glass always has the same shine, so this says how clear it is instead
    float code = kind > 0.75 ? 2.02 + 0.96 * (1.0 - solid) : clamp(shine.g, 0.02, 0.9) + (kind > 0.25 ? 1.0 : 0.0);
    if (kind < 0.25 && Materials < 0.5) shine.r = 0.0;
    fragColor = vec4(packSide(leaning), packLight(shine.r, sky), front ? -code : code);
}
