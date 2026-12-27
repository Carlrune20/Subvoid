#version 150

// Reflections on the finished picture: what is in the picture itself, or else the sky and the light around
#moj_import <subvoid:sky.glsl>
#moj_import <subvoid:far.glsl>
#moj_import <subvoid:haze.glsl>
#moj_import <subvoid:shadow.glsl>
#moj_import <subvoid:lamps.glsl>
#moj_import <subvoid:surface.glsl>
#moj_import <subvoid:mirror.glsl>

uniform sampler2D Color;         // the finished picture, with smaller copies of itself
uniform sampler2D SurfaceDepth;
uniform mat4 ToScreen;           // from blocks around the camera to the picture
uniform vec4 Air;
uniform float Steps;             // how finely to look for things in the picture
uniform sampler2D Bright;        // what glows, which the picture cannot show as bright as it is
uniform sampler2D LampList;      // the lamps nearby: below where they are and how large, above their color and level
uniform int LampCount;
uniform vec3 LampsFrom;          // where their places are counted from

in vec2 at;

out vec4 fragColor;

const float REACH = 800.0, NEAR = 0.06;

vec3 onScreen(vec3 p) {
    vec4 q = ToScreen * vec4(p, 1.0);
    return q.w <= 0.0 ? vec3(-1.0) : q.xyz / q.w * 0.5 + 0.5;
}

// How far in front of the camera something is
float awayAt(vec2 p, float depth) { return 1.0 / (FromScreen * vec4(vec3(p, depth) * 2.0 - 1.0, 1.0)).w; }

// Where a ray meets something in the picture. It goes in even steps over the picture and not through the world, so that it finds what is far away as well as what is close
bool follow(vec3 from, vec3 way, float jitter, out vec2 where_) {
    vec4 first = ToScreen * vec4(from, 1.0), last = ToScreen * vec4(from + way * REACH, 1.0);
    // Not past the eyes
    if (last.w < NEAR) last = mix(first, last, (first.w - NEAR) / (first.w - last.w));
    vec3 a = first.xyz / first.w * 0.5 + 0.5, line = last.xyz / last.w * 0.5 + 0.5 - a;
    // And not out of the picture
    vec2 room = (step(vec2(0.0), line.xy) - a.xy) / (abs(line.xy) + 1e-7) * sign(line.xy + 1e-9);
    float end = min(min(room.x, room.y), 1.0), size = length(line.xy * end * vec2(textureSize(Depth, 0)));
    if (size < 1.0) return false;
    float count = min(Steps * 1.6, size), before = 0.0, wasAway = first.w;
    for (float i = 0.0; i < count; i++) {
        // Closer together at the start, where things touch what mirrors them
        float part = (i + 0.3 + 0.7 * jitter) / count, t = end * part * mix(part, 1.0, 0.3);
        vec3 p = a + line * t;
        float depth = texture(Depth, p.xy).r, away = awayAt(p.xy, p.z);
        if (depth < p.z && depth < 1.0) {
            float there = awayAt(p.xy, depth);
            if (min(away, wasAway) < there + 0.25 + there * 0.03) {
                float low = before, high = t;
                for (int k = 0; k < 6; k++) {
                    float middle = (low + high) * 0.5;
                    vec3 q = a + line * middle;
                    if (texture(Depth, q.xy).r < q.z) high = middle; else low = middle;
                }
                vec3 q = a + line * high;
                float found = texture(Depth, q.xy).r, seen = awayAt(q.xy, found);
                if (found < 1.0 && awayAt(q.xy, q.z) - seen < 0.2 + 0.04 * seen) {
                    where_ = q.xy;
                    return true;
                }
            }
        }
        before = t;
        wasAway = away;
    }
    return false;
}

// The spots that the lamps nearby leave on a surface
vec3 lampSpots(vec3 here, vec3 side, vec3 dir, float smooth_, float shine) {
    vec2 room;
    vec4 lamp = lampAt(here + side * 0.6, room);
    // Without any light from lamps here all of them are behind something
    float level = room.g < 0.05 ? 15.0 : min(lamp.a / room.g, 1.0) * 15.0;
    if (level < 0.3) return vec3(0.0);
    vec3 sum = vec3(0.0), way = reflect(dir, side);
    float rough = max(roughness(smooth_), 0.03);
    for (int i = 0; i < LampCount; i++) {
        vec4 at = texelFetch(LampList, ivec2(i, 0), 0), color = texelFetch(LampList, ivec2(i, 1), 0);
        vec3 to = at.xyz + LampsFrom - here;
        // Light loses one level for each block, and it cannot go diagonally. With less light than that, something is in between
        float due = color.a - max(abs(to.x) + abs(to.y) + abs(to.z) - 1.0, 0.0);
        if (due <= 0.0 || dot(to, side) <= 0.0) continue;
        float open = smoothstep(-3.5, -1.5, level - due) * smoothstep(0.0, 4.0, due);
        if (open <= 0.0) continue;
        // The part of the lamp that is closest to the way of the light
        float far = length(to);
        vec3 miss = dot(to, way) * way - to;
        vec3 toLamp = normalize(to + miss * min(at.w / max(length(miss), 0.001), 1.0));
        float wide = min(rough + at.w / (3.0 * far + 0.5), 1.0), facing = dot(normalize(toLamp - dir), toLamp);
        sum += color.rgb * open * spot(side, -dir, toLamp, rough) * pow(rough / wide, 0.7) * mirrored(facing, smooth_, max(shine, 0.05)) / (1.0 + 0.05 * far * far);
    }
    return sum;
}

// The light in the air at a place, as a plain grey wall would show it, and how much of the sky is seen from there
vec4 around(vec3 there, vec4 otherwise) {
    vec2 room;
    vec4 lamp = lampAt(there, room);
    if (room.g < 0.3) return otherwise;
    float level = min(lamp.a / room.g, 1.0) * 15.0, sky = min(room.r / room.g, 1.0) * 15.0;
    vec3 dark = texture(LightMap, vec2(0.5, sky + 0.5) / 16.0).rgb, lit = texture(LightMap, vec2(level + 0.5, sky + 0.5) / 16.0).rgb;
    vec3 color = dark + max(lit - dark, 0.0) * (lamp.a > 0.002 ? lamp.rgb / lamp.a : vec3(1.0));
    vec3 edge = smoothstep(vec3(0.40), vec3(0.46), abs(there) / FIELD);
    return mix(vec4(color * 0.32, smoothstep(9.0, 14.5, sky)), vec4(color * 0.32, 1.0), max(edge.x, max(edge.y, edge.z)));
}

void main() {
    vec3 color = textureLod(Color, at, 0.0).rgb;
    fragColor = vec4(color, 1.0);
    vec4 surface = texelFetch(Surface, ivec2(gl_FragCoord.xy), 0);
    float code = abs(surface.a);
    if (code < 0.01) return;
    bool glass = code > 2.0, water = code > 1.0 && !glass;
    float smooth_ = smoothOf(surface), shine = glass ? 0.05 : fract(code);
    // Matte things mirror nothing that anyone would see
    if (smooth_ < 0.2) return;

    vec3 here = place(at, texelFetch(SurfaceDepth, ivec2(gl_FragCoord.xy), 0).r);
    float far = length(here), clear = 1.0 - haze(far, Air.x);
    vec3 dir = here / far, side = unpackSide(surface.rg);
    float much = mirrored(dot(side, -dir), smooth_, shine) * clear;
    if (!glass && !water) much *= 0.9 * smoothstep(0.25, 0.80, smooth_);

    vec3 way = reflect(dir, side);
    if (water) way.y = abs(way.y);
    float rough = 1.0 - smooth_, off = 0.01 + far * 0.002;
    vec3 from = here + side * off;

    // What is not in the picture: the light of the place, and the sky where it is open
    float open = skyOf(surface);
    // The lamps may not be known there yet, but the light from the sky is
    vec4 near = around(here + side * 0.6, vec4(texture(LightMap, vec2(0.5, open + 0.5) / 16.0).rgb * 0.32, smoothstep(9.0, 14.5, open)));
    near = around(from + way * 1.5, near);
    vec4 further = around(from + way * 5.0, near);
    near = mix(near, further, 0.5);
    float up = smoothstep(-0.05, 0.10, way.y);
    vec3 mirror = mix(near.rgb, skyMirror(way, rough * 7.0), near.a * up);

    vec2 where_ = vec2(0.0);
    if (much > 0.01 && follow(from, way, random(gl_FragCoord.xy), where_)) {
        vec2 border = smoothstep(vec2(0.0), vec2(0.08), where_) * smoothstep(vec2(0.0), vec2(0.08), 1.0 - where_);
        float along = length(place(where_, texture(Depth, where_).r) - from);
        float blur = log2(1.0 + rough * rough * 60.0 * along / (along + 2.0) * float(textureSize(Color, 0).y) / 720.0);
        vec4 bright = texture(Bright, where_);
        // A lamp is much brighter than white, so it still shows in what mirrors little
        mirror = mix(mirror, textureLod(Color, where_, blur).rgb + bright.rgb * bright.a * 3.0 * smooth_, border.x * border.y);
    }
    else if (FarReach > 0.0) {
        // Far land has another depth, but it is so far away that only the direction counts
        vec2 there = onScreen(from + way * FarReach * 0.5).xy;
        vec2 border = smoothstep(vec2(0.0), vec2(0.08), there) * smoothstep(vec2(0.0), vec2(0.08), 1.0 - there);
        float depth = texture(Depth, there).r;
        if (border.x * border.y > 0.0 && depth >= 1.0 && !sky(there, depth)) mirror = mix(mirror, textureLod(Color, there, rough * 4.0).rgb, border.x * border.y * near.a);
    }
    // Bare metal gives what it mirrors its own color
    float metal = smoothstep(0.15, 0.55, shine) * float(!glass && !water);
    vec3 hue = color / max(max(color.r, max(color.g, color.b)), 0.02);
    vec3 own = mix(vec3(1.0), hue, metal * 0.8), spots = lampSpots(here, side, dir, smooth_, shine) * own * clear * (water ? 1.6 : 0.5);
    color = mix(color, mirror * own, min(much, 1.0)) + spots;
    // Bright spots ease towards white, as in light.fsh
    float peak = max(color.r, max(color.g, color.b));
    if (peak > 0.85) color *= (1.0 - 0.15 * exp((0.85 - peak) / 0.15)) / peak;
    fragColor.rgb = color;
}
