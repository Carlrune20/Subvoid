#version 150

#moj_import <subvoid:sky.glsl>

uniform sampler2D Sampler0; // noise that repeats: soft, ridges, puffs, wide
uniform sampler2D Sampler1; // the moon

uniform vec4 Sun;          // color of the disk, size
uniform vec4 CloudLight;   // color where light reaches, how much of the sky is covered
uniform vec4 CloudDark;    // color of the shaded side, how little shines through
uniform vec4 CloudShape;   // size, stretch, softness, relief
uniform vec4 HighCloud;    // color of the thin clouds far up, how much
uniform vec4 Storm;        // color of the light inside the clouds, how much
uniform vec4 NebulaCore;   // the bright column
uniform vec4 NebulaLeft;   // the threads on its left
uniform vec4 NebulaRight;  // the threads on its right
uniform vec4 Aurora;       // color of the curtains, how much
uniform vec4 Lights;       // stars, moon, rays under the sun, which piece of the nebula
uniform vec3 MoonDirection;
uniform float MoonPhase;   // 0 is full, 0.5 is new
uniform float Clock;       // seconds of wind
uniform float Flash;       // lightning

in vec3 direction;

out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

vec4 noise(vec2 at) { return texture(Sampler0, at); }

float stars(vec3 dir, float cells, float share) {
    vec3 p = dir * cells;
    vec3 cell = floor(p);
    float luck = hash(cell);
    if (luck > share) return 0.0;
    vec3 middle = cell + 0.3 + 0.4 * vec3(hash(cell + 7.1), hash(cell + 3.7), hash(cell + 9.2));
    float size = 0.07 + 0.16 * pow(hash(cell + 1.3), 6.0);
    float off = length(cross(dir, middle)) / size;
    float twinkle = 0.8 + 0.2 * sin(Clock * (1.0 + 3.0 * luck / share) + luck * 9000.0);
    return exp(-off * off) * twinkle * (0.25 + 0.75 * hash(cell + 5.5)) * (1.0 - smoothstep(0.35, 0.6, abs(length(middle) - cells)));
}

// Thin bright lines where the noise passes its middle value, with a soft glow around them
float threads(float value, float width) {
    float off = abs(value - 0.5) / width;
    return exp(-off * 2.0) * 0.8 + exp(-off * off * 20.0) * 0.35;
}

// A picture of the nebula, flat around the point of the sky where it stands
vec3 nebula(vec3 dir, out float shade) {
    vec3 ahead = normalize(vec3(-0.28, 0.42, 1.0));
    vec3 right = normalize(cross(ahead, vec3(0.0, 1.0, 0.0)));
    vec3 up = cross(right, ahead);
    float front = 1.0 + dot(dir, ahead);
    vec2 q = vec2(dot(dir, right), dot(dir, up)) / max(front, 0.15);
    float edge = smoothstep(0.35, 1.3, front);
    vec4 bend = noise(q * 0.6 + 0.13 + Lights.w) - 0.5;
    vec2 w = q + bend.wx * 0.13;
    float across = w.x - 0.45 * w.y + 0.07 * sin(w.y * 6.0 + 1.0);
    w += Lights.w * vec2(1.0, 0.61);
    vec4 large = noise(w * 1.3 + 0.42);
    vec4 fine = noise(w * 3.1 + bend.yx * 0.10 + large.xw * 0.05);
    vec4 finer = noise(w * 7.3 + fine.yx * 0.03);
    float wisps = large.x * 0.42 + fine.x * 0.22 + fine.y * 0.20 + finer.y * 0.16;
    float dust = smoothstep(0.50, 0.85, large.z * 0.55 + fine.z * 0.30 + finer.z * 0.15);
    float narrow = exp(-across * across * 42.0);
    float broad = exp(-across * across * 7.0);
    float body = (narrow * 0.95 + broad * 0.22) * pow(wisps, 2.6) * 2.5 * (1.0 - 0.85 * dust);
    vec3 deep = NebulaCore.rgb * vec3(0.45, 0.5, 0.8);
    vec3 pale = mix(NebulaCore.rgb, NebulaCore.rbg, 0.18 + 0.3 * large.x) * 1.25 + vec3(0.02, 0.10, 0.06);
    vec3 color = mix(deep, pale, clamp(body * 1.1, 0.0, 1.0)) * body;
    color += vec3(0.75, 0.9, 1.0) * pow(body, 3.0) * 0.30;
    color += deep * exp(-across * across * 2.6) * 0.34 * (0.25 + large.w * fine.x * 1.5);
    // A second hue where the column thins out
    color += NebulaCore.brg * vec3(0.55, 0.3, 0.95) * broad * pow(large.w, 3.0) * pow(fine.x, 1.5) * 0.5;
    color *= NebulaCore.a;
    float path = noise(w * 0.62 + vec2(0.07, 0.63) + bend.xy * 0.08).x + (fine.x - 0.5) * 0.16;
    float branch = noise(w * 1.4 + vec2(0.41, 0.18)).w + (fine.w - 0.5) * 0.2;
    float gauze = 0.15 + 0.85 * pow(fine.y * 0.55 + finer.y * 0.45, 1.6);
    float veins = (threads(path, 0.17) + threads(branch, 0.12) * 0.6 * large.y) * gauze * (0.35 + 0.65 * large.x);
    float mist = pow(large.y, 1.5) * pow(fine.x, 1.3) * 0.8;
    float left = exp(-pow((across + 0.42) * 4.0, 2.0));
    float opposite = exp(-pow((across - 0.44) * 3.0, 2.0));
    color += NebulaLeft.rgb * NebulaLeft.a * left * (veins * 4.2 + mist * 0.55);
    color += NebulaRight.rgb * NebulaRight.a * opposite * (veins * 5.0 + mist * 0.55);
    shade = dust * broad * edge;
    return color * edge;
}

vec3 aurora(vec3 dir) {
    if (Aurora.a <= 0.0 || dir.y < 0.02) return vec3(0.0);
    vec3 sum = vec3(0.0);
    float start = hash(vec3(gl_FragCoord.xy, 3.0));
    for (int i = 0; i < 12; i++) {
        float height = 1.0 + (float(i) + start) * 0.04;
        vec2 p = dir.xz / (dir.y + 0.22) * height;
        vec4 n = noise(p * vec2(0.045, 0.10) + vec2(Clock * 0.0009, 0.3));
        float band = 1.0 - abs(noise(p * 0.07 + n.xw * 0.25 + Clock * 0.0006).w * 2.0 - 1.0);
        float curtain = pow(band, 9.0) * (0.35 + 0.65 * n.y);
        sum += mix(Aurora.rgb, Aurora.brg, float(i) / 13.0) * curtain * (1.0 - float(i) / 13.0);
    }
    return sum * Aurora.a * 0.28 * smoothstep(0.02, 0.25, dir.y);
}

vec4 moon(vec3 dir) {
    vec3 right = normalize(cross(MoonDirection, vec3(0.0, 1.0, 0.001)));
    vec3 up = cross(right, MoonDirection);
    vec2 at = vec2(dot(dir, right), dot(dir, up)) / 0.062;
    if (dot(dir, MoonDirection) < 0.0 || dot(at, at) > 1.0) return vec4(0.0);
    vec4 face = texture(Sampler1, vec2(at.x, -at.y) * 0.5 + 0.5);
    vec3 round = vec3(at, sqrt(max(1.0 - dot(at, at), 0.0)));
    float turn = MoonPhase * 6.2832;
    float lit = smoothstep(-0.12, 0.25, dot(round, vec3(sin(turn), 0.0, cos(turn))));
    return vec4(face.rgb * mix(0.03, 1.0, lit), face.a);
}

// Where a line of sight meets a layer of clouds that bends down towards the horizon
vec2 layer(vec3 dir, float bend) {
    float y = max(dir.y, 0.0);
    return dir.xz * (sqrt(bend * bend * y * y + 2.0 * bend + 1.0) - bend * y);
}

float cover(vec2 p, vec4 wide) {
    vec4 a = noise(p + wide.xy * 0.05);
    vec4 b = noise(p * 3.3 + 0.37 + wide.yx * 0.03);
    vec4 c = noise(p * 9.1 + 0.61 + b.xy * 0.03);
    float shape = wide.w * 0.34 + a.x * 0.32 + a.z * 0.12 + b.z * 0.10 + b.x * 0.05 + c.z * 0.05 + c.x * 0.02;
    float from = 1.0 - CloudLight.a - CloudShape.z * 0.5;
    return smoothstep(from, from + CloudShape.z, mix(shape, 0.5, -0.45));
}

void main() {
    vec3 dir = normalize(direction);
    float up = max(dir.y, 0.0);
    vec3 color = clearSky(dir);
    float haze = exp(-pow(up / max(Horizon.a, 0.005), 1.4));
    float open = 1.0 - haze;

    float shade = 0.0;
    vec3 space = vec3(0.0);
    if (NebulaCore.a + NebulaLeft.a + NebulaRight.a > 0.0) space = nebula(dir, shade);
    float light = stars(dir, 90.0, 0.10) + stars(dir, 190.0, 0.07) * 0.6;
    space += vec3(0.86, 0.92, 1.0) * light * Lights.x * (1.0 - 0.8 * shade);
    space += aurora(dir);
    vec4 disk = moon(dir) * vec4(vec3(1.0), min(Lights.y * 2.0, 1.0));
    float toMoon = max(dot(dir, MoonDirection), 0.0);
    space += vec3(0.55, 0.62, 0.72) * Lights.y * (pow(toMoon, 600.0) * 0.22 + pow(toMoon, 30.0) * 0.07);
    color = mix(color * (1.0 - 0.6 * shade * open), color, haze) + space * open;
    color = mix(color, color * 0.25 + disk.rgb * (0.35 + 0.65 * Lights.y), disk.a * open);

    float toSun = max(dot(dir, SunDirection), 0.0);
    float away = acos(min(toSun, 1.0));
    float size = Sun.a * 0.05;
    float disc = 1.0 - smoothstep(size * 0.72, size, away);
    float halo = exp(-away / (size * 0.9 + 0.001)) * 0.45 + exp(-away * 9.0) * 0.12;
    float risen = smoothstep(-0.08, 0.02, SunDirection.y);
    color += Sun.rgb * (disc * 0.9 + halo) * risen;

    // Thin clouds far up
    vec2 wind = vec2(0.0011, 0.0004) * Clock;
    if (HighCloud.a > 0.0) {
        vec2 p = layer(dir, 30.0) * vec2(0.05, 0.16) + wind * 0.4;
        vec4 bend = noise(p * 0.5);
        float thin = noise(p + bend.wx * 0.18).y * 0.6 + noise(p * vec2(2.1, 3.9) + bend.xw * 0.1).x * 0.4;
        thin = smoothstep(0.45, 1.0, thin * (0.6 + 0.6 * bend.w)) * HighCloud.a * open;
        color = mix(color, HighCloud.rgb + Glow.rgb * pow(toSun, 5.0) * 0.8, thin);
    }

    // The main layer: how dense it is here, and how dense a step towards the light, which tells how much light arrives
    vec2 turn = vec2(0.94, 0.34);
    vec2 flat_ = layer(dir, 14.0);
    vec2 p = vec2(dot(flat_, turn) / CloudShape.y, dot(flat_, vec2(-turn.y, turn.x))) * 0.11 / CloudShape.x + wind;
    vec4 wide = noise(p * 0.37 + 0.21);
    float density = cover(p, wide);
    vec3 source = SunDirection.y > -0.08 ? SunDirection : MoonDirection;
    vec2 aim = source.xz * 0.022;
    float ahead = cover(p + vec2(dot(aim, turn), dot(aim, vec2(-turn.y, turn.x))), wide);
    vec4 relief = noise(p * 2.3 + wide.xw * 0.06);
    vec4 grain = noise(p * 7.9 + relief.xw * 0.04);
    float bumps = (relief.z * 0.42 + relief.x * 0.30 + grain.z * 0.28 - 0.5) * CloudShape.w;
    float thick = density * (0.35 + 0.65 * smoothstep(0.25, 0.85, wide.w * 0.5 + relief.x * 0.5));
    float lit = clamp(exp(-thick * 1.9) * 0.9 + (density - ahead) * 1.5 * CloudShape.w + bumps * 0.8, 0.0, 1.2);
    vec3 cloud = mix(CloudDark.rgb, CloudLight.rgb, lit);
    float rim = density * (1.0 - density) * 4.0;
    cloud += Glow.rgb * (pow(toSun, 6.0) * (0.04 + 0.32 * lit * lit) + pow(toSun, 60.0) * (0.15 + rim * 0.9) * (1.0 - 0.6 * thick)) * risen;
    cloud += Sun.rgb * (exp(-away * 11.0) * 0.45 + (1.0 - smoothstep(size * 0.5, size * 1.3, away)) * 0.6 * exp(-thick * 1.5)) * exp(-thick * 2.6) * risen;
    if (Storm.a > 0.0 || Flash > 0.0) {
        float spot = noise(flat_ * 0.045 + vec2(floor(Clock * 0.25) * 0.37, 0.6)).w;
        float beat = fract(Clock * 0.25);
        float pulse = exp(-beat * 5.0) * (0.6 + 0.4 * sin(beat * 70.0));
        float still = smoothstep(0.62, 0.95, noise(p * 0.8 + 0.55).x);
        float glow = still * 0.55 + smoothstep(0.72, 0.95, spot) * pulse * 1.3 + Flash * 0.5;
        cloud += Storm.rgb * (Storm.a * glow + Flash * 0.4) * (0.15 + 1.1 * pow(relief.y, 2.0) + 0.5 * bumps) * (0.3 + 0.7 * lit);
    }
    float solid = density * mix(1.0 - exp(-(0.4 + thick) * 3.0), 1.0, CloudDark.a) * mix(CloudDark.a, 1.0, thick);
    color = mix(color, cloud, clamp(solid, 0.0, 1.0) * open);

    // Rays that fall from the sun through gaps
    if (Lights.z > 0.0) {
        vec3 side = normalize(cross(SunDirection, vec3(0.0, 1.0, 0.0)));
        vec2 off = vec2(dot(dir, side), dir.y - SunDirection.y);
        float angle = atan(off.x, -off.y);
        float ray = sin(angle * 5.0 + 0.9) + sin(angle * 11.3 + 2.0 + Clock * 0.013) * 0.6 + sin(angle * 19.0 + 4.0 - Clock * 0.021) * 0.3;
        float reach = (1.0 - smoothstep(0.3, 1.4, abs(angle))) * exp(-length(off) * 2.4) * smoothstep(0.03, 0.16, length(off));
        color += Glow.rgb * smoothstep(-1.6, 2.0, ray) * reach * 0.7 * Lights.z * risen * step(0.0, toSun);
    }

    // Below the horizon there is only haze
    color = mix(color, clearSky(vec3(dir.x, 0.0, dir.z)) * 0.8, smoothstep(0.0, -0.12, dir.y));
    // Bright spots ease towards white instead of being cut off
    float peak = max(color.r, max(color.g, color.b));
    float eased = peak < 0.6 ? peak : 1.0 - 0.4 * exp((0.6 - peak) / 0.4);
    color = mix(color * eased / max(peak, 0.001), vec3(eased), 0.35 * smoothstep(0.9, 2.2, peak));
    color += (hash(vec3(gl_FragCoord.xy, fract(Clock) * 61.0)) - 0.5) / 160.0;
    fragColor = vec4(color, 1.0);
}
