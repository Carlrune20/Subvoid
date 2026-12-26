#version 150

// Blocks once more, but instead of their color this says which way each pixel leans and how it mirrors light
#moj_import <subvoid:surface.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Normals;
uniform sampler2D Shines;    // smooth, shine, and what it is: 0.5 for water, 1 for glass
uniform sampler2D Behind;    // depth of the finished picture
uniform float Materials;     // 0 if the player only wants water and glass
uniform float Clear;         // 1 for what is drawn like glass, with the frames of windows
uniform vec3 Eye64;          // where the camera is, starting over every 64 blocks
uniform float Clock;         // seconds
uniform float Rain;

in vec2 at;
in vec3 here;
in float sky;

out vec4 fragColor;

const float TURN = 6.2832 / 64.0;

// Slow swell and small ripples. Every wave fits 64 blocks, so that they meet where the numbers start over
vec2 wave(vec2 p, vec2 way, float speed, float height) { return way * (cos(dot(p, way) * TURN + Clock * speed) * height / length(way)); }

vec3 water(vec3 side, float far) {
    vec2 p = here.xz + Eye64.xz;
    vec2 lean = wave(p, vec2(9.0, 5.0), 0.9, 0.012) + wave(p, vec2(-7.0, 12.0), 1.1, 0.010) + wave(p, vec2(23.0, -14.0), 1.7, 0.010);
    lean += (wave(p, vec2(41.0, 37.0), 2.3, 0.009) + wave(p, vec2(-58.0, 33.0), 2.9, 0.008) + wave(p, vec2(17.0, 83.0), 3.4, 0.007)) / (1.0 + far * 0.04);
    lean += (wave(p, vec2(131.0, 90.0), 7.0, 0.03) + wave(p, vec2(-97.0, 141.0), 8.3, 0.03)) * Rain / (1.0 + far * 0.10);
    lean /= 1.0 + far * 0.006;
    return normalize(side + vec3(-lean.x, 0.0, -lean.y) * abs(side.y));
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
    float far = length(here);
    if (kind > 0.25 && kind < 0.75) leaning = water(side, far);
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
