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
uniform float Steps;             // how far to follow light through the picture

in vec2 at;

out vec4 fragColor;

const float FIRST = 0.12, LONGER = 1.22;

vec3 onScreen(vec3 p) {
    vec4 q = ToScreen * vec4(p, 1.0);
    return q.w <= 0.0 ? vec3(-1.0) : q.xyz / q.w * 0.5 + 0.5;
}

// How far along its way a ray meets something in the picture, or -1
float follow(vec3 from, vec3 way, float jitter, out vec2 where_) {
    float before = 0.0, step_ = FIRST, along = FIRST * (0.4 + jitter);
    for (int i = 0; i < int(Steps); i++) {
        vec3 p = onScreen(from + way * along);
        if (any(lessThan(p.xy, vec2(0.0))) || any(greaterThan(p.xy, vec2(1.0)))) return -1.0;
        float depth = texture(Depth, p.xy).r;
        if (depth < p.z && depth < 1.0) {
            // Somewhere since the last step it went behind something
            float low = before, high = along;
            for (int k = 0; k < 6; k++) {
                float middle = (low + high) * 0.5;
                vec3 q = onScreen(from + way * middle);
                if (texture(Depth, q.xy).r < q.z) high = middle; else low = middle;
            }
            where_ = onScreen(from + way * high).xy;
            float there = length(place(where_, texture(Depth, where_).r)), ray = length(from + way * high);
            if (ray - there < 0.15 + 0.04 * high) return high;
        }
        before = along;
        step_ *= LONGER;
        along += step_;
    }
    return -1.0;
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
    if (smooth_ < 0.3) return;

    vec3 here = place(at, texelFetch(SurfaceDepth, ivec2(gl_FragCoord.xy), 0).r);
    float far = length(here), clear = 1.0 - haze(far, Air.x);
    vec3 dir = here / far, side = unpackSide(surface.rg);
    float much = mirrored(dot(side, -dir), smooth_, shine) * clear;
    if (!glass && !water) much *= 0.75 * smoothstep(0.3, 0.9, smooth_);
    if (much < 0.01) return;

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
    float along = follow(from, way, random(gl_FragCoord.xy), where_);
    if (along > 0.0) {
        vec2 border = smoothstep(vec2(0.0), vec2(0.08), where_) * smoothstep(vec2(0.0), vec2(0.08), 1.0 - where_);
        float blur = log2(1.0 + rough * rough * 60.0 * along / (along + 2.0) * float(textureSize(Color, 0).y) / 720.0);
        mirror = mix(mirror, textureLod(Color, where_, blur).rgb, border.x * border.y);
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
    mirror *= mix(vec3(1.0), hue, metal * 0.8);
    fragColor.rgb = mix(color, mirror, min(much, 1.0));
}
