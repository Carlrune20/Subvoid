#version 150

// Light and air on the finished picture of the world, before the hands are drawn over it
#moj_import <subvoid:sky.glsl>
#moj_import <subvoid:shadow.glsl>
#moj_import <subvoid:haze.glsl>
#moj_import <subvoid:lamps.glsl>
#moj_import <subvoid:bright.glsl>
#moj_import <subvoid:halo.glsl>
#moj_import <subvoid:surface.glsl>
#moj_import <subvoid:waves.glsl>

uniform sampler2D Color;
uniform sampler2D Soft;   // the blurred picture of glow and light shafts
uniform vec4 Ambient;
uniform vec4 Sunlight;
uniform vec4 Air;         // fog, light shafts, glow, saturation
uniform vec2 Pixel;       // size of one pixel
uniform float InFluid;
uniform float Seed;
uniform float Materials;  // whether blocks have relief and shine, and 2 if the mirror comes later and brings the spots of lamps
uniform sampler2D SolidDepth; // the closest thing that is neither water nor glass
uniform float ClearWater; // whether water has no texture, so that the ground below it is lit instead of the water

in vec2 at;

out vec4 fragColor;

// The side of the surface, from the places next to this one. Of two neighbours the closer one is on the same surface
vec3 side(vec3 here, vec2 at, vec2 step_, bool wet) {
    vec3 next = place(at + step_, wet ? texture(SolidDepth, at + step_).r : texture(Depth, at + step_).r) - here;
    vec3 last = here - place(at - step_, wet ? texture(SolidDepth, at - step_).r : texture(Depth, at - step_).r);
    return dot(next, next) < dot(last, last) ? next : last;
}

// How much light passes: an average of nine pixels that slides smoothly from one to the next, so edges are sharp but have no steps
float softShadow(sampler2D map, mat4 to, vec3 place, float bias) {
    vec3 p = (to * vec4(place, 1.0)).xyz * 0.5 + 0.5;
    vec2 pixel = p.xy * vec2(textureSize(map, 0)) - 0.5;
    ivec2 first = ivec2(floor(pixel));
    vec2 part = fract(pixel);
    float sum = 0.0;
    for (int x = -1; x <= 2; x++)
        for (int y = -1; y <= 2; y++) {
            vec2 share = vec2(x < 0 ? 1.0 - part.x : x > 1 ? part.x : 1.0, y < 0 ? 1.0 - part.y : y > 1 ? part.y : 1.0);
            sum += step(p.z - bias, texelFetch(map, first + ivec2(x, y), 0).r) * share.x * share.y;
        }
    return sum / 9.0;
}

// How strong the light from lamps is at a place, from 0 to 1. Inside of walls it is as strong as next to them
float lampLevel(vec3 place, float otherwise) {
    vec2 room;
    vec4 lamp = lampAt(place, room);
    return room.g < 0.3 ? otherwise : min(lamp.a / room.g, 1.0);
}

// Where the light from lamps comes from: it gets stronger that way
vec3 lampSide(vec3 place, float level) {
    vec3 way = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        vec3 step_ = vec3(i == 0, i == 1, i == 2) * 1.2;
        way[i] = lampLevel(place + step_, level) - lampLevel(place - step_, level);
    }
    return way;
}

bool isWater(vec4 surface) { return abs(surface.a) > 1.0 && abs(surface.a) < 2.0; }

// Where in the picture to look for what is seen through the water here. Waves bend the way there
vec2 bent(vec3 leaning, float depth, float far) {
    vec3 flat_ = abs(leaning.y) > 0.5 ? vec3(0.0, sign(leaning.y), 0.0) : normalize(vec3(leaning.x, 0.0, leaning.z));
    vec3 across = place(vec2(1.0, at.y), depth) - place(vec2(0.0, at.y), depth), up = place(vec2(at.x, 1.0), depth) - place(vec2(at.x, 0.0), depth);
    float behind = InFluid > 0.5 ? 3.0 : clamp(length(place(at, texture(SolidDepth, at).r)) - far, 0.0, 4.0);
    vec3 shift = (leaning - flat_) * behind * 0.32;
    vec2 there = at + vec2(dot(shift, across) / dot(across, across), dot(shift, up) / dot(up, up));
    // Only what is really behind the water
    ivec2 pixel = ivec2(there * vec2(textureSize(Surface, 0)));
    if (any(lessThan(there, vec2(0.0))) || any(greaterThanEqual(there, vec2(1.0))) || !isWater(texelFetch(Surface, pixel, 0))) return at;
    return texture(SolidDepth, there).r > depth || InFluid > 0.5 ? there : at;
}

void main() {
    vec4 surface = texelFetch(Surface, ivec2(gl_FragCoord.xy), 0);
    float depth = texture(Depth, at).r, skin = length(place(at, depth));
    bool wet = ClearWater > 0.5 && isWater(surface), below = false;
    vec2 at = at;
    if (wet) {
        at = bent(unpackSide(surface.rg), depth, skin);
        float ground = texture(SolidDepth, at).r;
        below = InFluid < 0.5 && ground < 1.0;
        if (below) depth = ground;
    }
    vec4 found = texture(Color, at);
    vec3 color = found.rgb;
    vec3 here = place(at, depth);
    float far = length(here);
    vec3 dir = here / far;
    vec4 soft = texture(Soft, at);

    vec4 bright = texture(Bright, at);
    float glows = bright.a;

    // Far land has the wrong depth in the main picture or none at all, and says itself which way it looks
    float farDepth = FarReach > 0.0 ? texture(FarDepth, at).r : 1.0;
    bool distant = false;
    if (farDepth < 1.0 && !wet) {
        vec3 there = farPlace(at, farDepth);
        distant = depth >= 1.0 || abs(length(there) - far) < 0.5 + far * 0.02;
        if (distant) {
            here = there;
            far = length(here);
        }
    }

    if (depth < 1.0 || distant) {
        vec3 normal = normalize(cross(side(here, at, vec2(Pixel.x, 0.0), below), side(here, at, vec2(0.0, Pixel.y), below)));
        // Nearly everything is made of blocks, so small errors of the depth are corrected to a straight side
        vec3 straight = step(0.96, abs(normal)) * sign(normal);
        if (dot(straight, straight) > 0.5) normal = straight;
        if (distant) normal = farSide(found.a);
        // The light of a green lamp is green, but a white lamp stays white in it
        color *= mix(lampTint(here, normal), vec3(1.0), glows);
        bool made = Materials > 0.5 && surface.a > 0.0 && surface.a < 1.0;
        // The side with its grooves, for light, while shadows go by the flat one
        vec3 leaning = made ? unpackSide(surface.rg) : normal;
        vec3 shiny = vec3(0.0);
        float rough = roughness(smoothOf(surface));
        if (made && glows < 0.5) {
            vec3 hue = color / max(max(color.r, max(color.g, color.b)), 0.02);
            shiny = mix(vec3(1.0), hue, smoothstep(0.15, 0.55, surface.a)) * surface.a;
            vec3 beside = here + normal * 0.6;
            vec2 room;
            vec4 lamp = lampAt(beside, room);
            float level = room.g < 0.05 ? 0.0 : min(lamp.a / room.g, 1.0), sky = room.g < 0.05 ? 1.0 : min(room.r / room.g, 1.0);
            // Light from above under the open sky
            color *= 1.0 + 0.45 * (leaning.y - normal.y) * sky * sky;
            if (level > 0.02) {
                vec3 way = lampSide(beside, level) + normal * 0.03;
                way = normalize(way);
                float strong = level * level;
                color *= max(1.0 + 0.9 * (dot(leaning, way) - dot(normal, way)) * smoothstep(0.1, 0.5, level) * (1.0 - 0.6 * sky), 0.25);
                // Nobody knows exactly where the lamp is, so its spot is never small
                if (Materials < 1.5) color += shiny * lamp.rgb / max(lamp.a, 0.002) * strong * spot(leaning, -dir, way, max(rough, 0.22)) * 0.5;
            }
        }
        // The middle of a lamp is so bright that it looks nearly white
        color += glows * (bright.rgb * 0.25 + pow(max(bright.r, max(bright.g, bright.b)), 4.0) * 0.18);
        if (InFluid < 0.5) {
            float facing = max(dot(normal, LightDirection), 0.0);
            if (LightAmount > 0.0 && facing > 0.0) {
                float light = 1.0;
                // The shapes of far land and of its shadows would not fit
                if (!distant && Reach > 0.0 && far < Reach) {
                    float close = 1.0 - smoothstep(0.8, 1.0, far / max(NearReach, 0.1));
                    if (close < 1.0) light = mix(softShadow(Shadow, ToShadow, here + normal * (0.04 + far * 0.0015), 0.0002), 1.0, smoothstep(0.8, 1.0, far / Reach));
                    if (close > 0.0) light = mix(light, softShadow(NearShadow, ToNearShadow, here + normal * (0.012 + far * 0.0015), 0.00005), close);
                }
                vec3 sun = Sunlight.rgb * Sunlight.a * LightAmount * light;
                // What far water mirrors is not lit by the sun
                if (distant && farWater(found.a)) sun *= 1.0 - pow(1.0 - clamp(-dir.y, 0.0, 1.0), 5.0);
                if (below && normal.y > 0.5) sun *= mix(1.0, caustics((here + Eye64).xz), min(dot(Sunlight.rgb, vec3(0.8)) * Sunlight.a, 1.0) * clamp((far - skin) * 0.7, 0.0, 1.0) / (1.0 + far * 0.03));
                color *= 1.0 + sun * (0.25 + 0.75 * (made ? max(dot(leaning, LightDirection), 0.0) : facing));
                if (made) color += shiny * sun * spot(leaning, -dir, LightDirection, max(rough, 0.05)) * 0.6;
            }
            color = mix(color, hazeColor(dir), haze(wet ? skin : far, Air.x) * (distant ? 1.0 : openAir(here, normal)));
        }
    }

    // From below, water is a mirror except for what is nearly straight above
    if (wet && InFluid > 0.5) color = mix(color * vec3(0.40, 0.60, 0.65), color, smoothstep(0.60, 0.74, abs(dot(dir, unpackSide(surface.rg)))));

    if (InFluid < 0.5) color += Sunlight.rgb * Sunlight.a * soft.a * Air.y * LightAmount;
    color += soft.rgb * Air.z + halo(at);
    float grey = dot(color, vec3(0.299, 0.587, 0.114));
    color = max(mix(vec3(grey), color, Air.w), 0.0);
    // Bright spots ease towards white instead of being cut off
    float peak = max(color.r, max(color.g, color.b));
    float eased = peak < 0.75 ? peak : 1.0 - 0.25 * exp((0.75 - peak) / 0.25);
    color *= eased / max(peak, 0.001);
    color += (random(gl_FragCoord.xy + Seed) - 0.5) / 200.0;
    fragColor = vec4(color, 1.0);
}
