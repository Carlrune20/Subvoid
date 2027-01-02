#version 150

// Blocks once more, with what a flashlight or a shot adds to them. It does not ask how dark they were before, so it works where there is no light at all
#moj_import <subvoid:surface.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Normals;
uniform sampler2D Shines;
uniform sampler2D Behind;  // the closest thing that is neither water nor glass
uniform sampler2D Shade;   // the world as the light sees it. For a shot these are six pictures, one for each way
uniform mat4 ToShade;
uniform vec3 From;         // where the flashlight is, from the eye
uniform vec3 Ahead;
uniform float Reach;
uniform vec3 Color;
uniform float Strength;
uniform float Kind;        // 0 for a flashlight, 1 for a shot that lights all around it, and 2 for one right at the eye, where nothing seen is in its shadow
uniform float Materials;   // whether blocks have relief and shine
uniform float Through;     // whether to compare with Behind, because water and glass are in the picture already

in vec2 at;
in vec3 here;
in vec4 tint;

out vec4 fragColor;

// Cosines: where the beam ends, where it is full, and where its bright middle begins
const float EDGE = 0.906, FULL = 0.955, MIDDLE = 0.985;

// The same numbers as in Torches.java
const float CLOSE = 0.08;

// A shot has the pictures of all six ways next to each other
float around(vec3 way) {
    vec3 a = abs(way);
    int axis = a.x > a.y && a.x > a.z ? 0 : a.y > a.z ? 1 : 2;
    float sign_ = way[axis] < 0.0 ? 1.0 : 0.0, far = a[axis], end = Reach + 2.0;
    vec3 ahead = vec3(0.0);
    ahead[axis] = 1.0 - 2.0 * sign_;
    vec3 right = cross(ahead, axis == 1 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0)), up = cross(right, ahead);
    vec2 q = clamp(vec2(dot(way, right), dot(way, up)) / far * 0.5 + 0.5, 0.0, 0.9999);
    float depth = ((end + CLOSE) - 2.0 * end * CLOSE / far) / (end - CLOSE) * 0.5 + 0.5;
    ivec2 size = textureSize(Shade, 0) / ivec2(3, 2);
    return step(depth - 0.0001, texelFetch(Shade, ivec2(q * vec2(size)) + ivec2(axis, int(sign_)) * size, 0).r);
}

float shadow(vec3 place) {
    if (Kind > 1.5) return 1.0;
    if (Kind > 0.5) return around(place - From);
    vec4 p = ToShade * vec4(place, 1.0);
    vec3 q = p.xyz / p.w * 0.5 + 0.5;
    if (p.w <= 0.0 || any(lessThan(q.xy, vec2(0.0))) || any(greaterThan(q.xy, vec2(1.0)))) return 1.0;
    vec2 size = vec2(textureSize(Shade, 0)), pixel = q.xy * size - 0.5, part = fract(pixel);
    ivec2 first = ivec2(floor(pixel)), last = ivec2(size) - 1;
    float sum = 0.0;
    for (int x = 0; x < 2; x++) for (int y = 0; y < 2; y++)
        sum += step(q.z - 0.00002, texelFetch(Shade, clamp(first + ivec2(x, y), ivec2(0), last), 0).r) * (x == 0 ? 1.0 - part.x : part.x) * (y == 0 ? 1.0 - part.y : part.y);
    return sum;
}

void main() {
    vec3 way = here - From;
    float far = length(way);
    way /= far;
    float middle = dot(way, Ahead);
    bool all = Kind > 0.5;
    if (!all && middle < EDGE || far > Reach) discard;
    vec4 color = texture(Sampler0, at);
    if (color.a < 0.1) discard;
    if (Through > 0.5 && 1.0 - gl_FragCoord.z < (1.0 - texelFetch(Behind, ivec2(gl_FragCoord.xy), 0).r) * 0.998) discard;

    vec3 px = dFdx(here), py = dFdy(here), side = normalize(cross(px, py));
    if (dot(side, here) > 0.0) side = -side;
    vec3 leaning = side, shine = vec3(0.0);
    if (Materials > 0.5) {
        shine = texture(Shines, at).rgb;
        vec2 tx = dFdx(at), ty = dFdy(at), lean = texture(Normals, at).rg * 2.0 - 1.004;
        float turn = tx.x * ty.y - ty.x * tx.y;
        if (abs(turn) > 1e-14 && dot(lean, lean) > 0.0001) {
            vec3 across = normalize((px * ty.y - py * tx.y) * sign(turn)), down = normalize((py * tx.x - px * ty.x) * sign(turn));
            leaning = normalize(across * lean.x + down * lean.y + side * sqrt(max(1.0 - dot(lean, lean), 0.1)));
        }
    }
    // Relief counts for less in light from the side, or every small bump would be black
    float flatly = dot(side, -way), facing = max(mix(flatly, dot(leaning, -way), 0.6), flatly * 0.35);
    // A shot is so bright that its light comes back from the walls
    if (all) facing = max(facing, 0.0) * 0.75 + 0.25;
    if (facing <= 0.0) discard;
    // The game makes the sides of blocks darker than their tops, which is wrong for light from here
    vec3 flat_ = side * side;
    vec3 albedo = color.rgb * min(tint.rgb / dot(flat_, vec3(0.6, side.y > 0.0 ? 1.0 : 0.5, 0.8)), 1.0);
    float beam = all ? 1.0 : smoothstep(EDGE, FULL, middle) * 0.55 + smoothstep(FULL, MIDDLE, middle) * 0.45;
    float strong = Strength * beam / (1.0 + far * far / 110.0) * (1.0 - smoothstep(0.6, 1.0, far / Reach));
    strong *= shadow(here + side * (0.01 + far * 0.002));
    vec3 light = albedo * (0.25 + 0.75 * facing) * strong;
    if (Materials > 0.5) light += mix(vec3(1.0), albedo / max(max(albedo.r, max(albedo.g, albedo.b)), 0.02), smoothstep(0.15, 0.55, shine.g)) * shine.g * strong * spot(leaning, -normalize(here), -way, max(roughness(shine.r), 0.12)) * 0.35;
    // Much light eases towards white instead of being cut off
    fragColor = vec4(1.0 - exp(-light * Color * 1.25), 0.0);
}
