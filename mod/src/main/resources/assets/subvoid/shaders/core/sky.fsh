#version 150

#moj_import <subvoid:sky.glsl>
#moj_import <subvoid:dome.glsl>

uniform sampler2D Sampler0; // noise that repeats: soft, ridges, puffs, wide
uniform sampler2D Sampler1; // the moon

uniform vec4 Sun;          // color of the disk, size
uniform vec4 SunForm;      // how bright the sun is, how much it breaks through, ring, how misty the nebula is
uniform vec4 CloudLight;   // color where light reaches, how much of the sky is covered
uniform vec4 CloudDark;    // color of the shaded side, how little shines through
uniform vec4 CloudShape;   // size, stretch, softness, relief
uniform vec4 CloudForm;    // heaps, fibers, waves, pouches
uniform vec4 HighCloud;    // color of the thin clouds far up, how much
uniform vec4 Storm;        // color of the light inside the clouds, how much
uniform vec4 NebulaCore;   // the bright middle
uniform vec4 NebulaLeft;   // the gas on its left
uniform vec4 NebulaRight;  // the gas on its right
uniform vec4 Aurora;       // color of the curtains, how much
uniform vec4 Lights;       // stars, moon, rays under the sun, which piece of the nebula
uniform vec3 MoonDirection;
uniform float MoonPhase;   // 0 is full, 0.5 is new
uniform float SunOut;      // how far the clouds in front of the sun are open right now
uniform float Clock;       // seconds of wind
uniform float Flash;       // lightning
uniform float DomeSize;    // width of the small picture for reflections, or 0 for the sky itself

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

// A picture of the nebula, flat around the point of the sky where it stands: soft clouds of gas behind lanes of dust
vec3 nebula(vec3 dir, out float shade) {
    // By day it stands across from the sun
    vec3 ahead = normalize(vec3(-0.28, 0.42, SunDirection.y > 0.0 ? -1.0 : 1.0));
    vec3 right = normalize(cross(ahead, vec3(0.0, 1.0, 0.0)));
    vec3 up = cross(right, ahead);
    float front = 1.0 + dot(dir, ahead);
    vec2 q = vec2(dot(dir, right), dot(dir, up)) / max(front, 0.15);
    float edge = smoothstep(0.35, 1.3, front);
    vec4 bend = noise(q * 0.5 + 0.13 + Lights.w) - 0.5;
    vec2 w = q + bend.wx * 0.22;
    float across = w.x - 0.45 * w.y + 0.10 * sin(w.y * 4.0 + 1.0 + Lights.w * 9.0);
    w += Lights.w * vec2(1.0, 0.61);
    vec4 large = noise(w * 0.9 + 0.42);
    vec4 fine = noise(w * 2.3 + bend.yx * 0.10 + large.xw * 0.06);
    vec4 finer = noise(w * 5.9 + fine.yx * 0.04);
    float gas = large.x * 0.46 + fine.x * 0.30 + finer.x * 0.12 + fine.y * 0.12;
    float dust = smoothstep(0.42, 0.98, large.z * 0.50 + fine.z * 0.30 + finer.z * 0.20);
    float broad = exp(-across * across * 6.0);
    float left = exp(-pow((across + 0.40) * 2.6, 2.0));
    float opposite = exp(-pow((across - 0.42) * 2.4, 2.0));
    float core = (exp(-across * across * 24.0) * 0.8 + broad * 0.45) * smoothstep(0.25, 1.0, gas);
    vec3 color = NebulaCore.rgb * NebulaCore.a * core;
    color += NebulaLeft.rgb * NebulaLeft.a * left * smoothstep(0.35, 1.05, large.w * 0.55 + fine.x * 0.45) * 0.55;
    color += NebulaRight.rgb * NebulaRight.a * opposite * smoothstep(0.35, 1.05, large.y * 0.45 + fine.x * 0.55) * 0.55;
    color *= 1.0 - 0.8 * dust;
    // Few thin threads, only where there is gas
    color *= 0.85 + 0.45 * pow(fine.y * 0.6 + finer.y * 0.4, 3.0);
    // Mist spreads the light and takes the edge off the colors
    float all = dot(color, vec3(0.3, 0.45, 0.25));
    color = mix(color, vec3(all) * vec3(0.92, 1.0, 1.12), 0.22);
    vec3 glow = (NebulaCore.rgb * NebulaCore.a + NebulaLeft.rgb * NebulaLeft.a * 0.4 + NebulaRight.rgb * NebulaRight.a * 0.4) * exp(-across * across * 1.8);
    color = mix(color, glow * (0.10 + 0.22 * smoothstep(0.2, 0.9, bend.x + 0.5) * large.x), SunForm.w * (0.35 + 0.65 * smoothstep(0.35, 0.75, large.w * 0.6 + fine.w * 0.4)));
    shade = dust * broad * edge * min(NebulaCore.a, 1.0) * 0.7;
    return color * edge * 1.1;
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

// How much cloud there is at a place. The form decides what it looks like, and open lets the sun out
float cover(vec2 p, vec4 wide, float open) {
    vec4 a = noise(p + wide.xy * 0.05);
    vec4 b = noise(p * 3.3 + 0.37 + wide.yx * 0.03);
    vec4 c = noise(p * 9.1 + 0.61 + b.xy * 0.03);
    float shape = wide.w * 0.34 + a.x * 0.32 + a.z * 0.12 + b.z * 0.10 + b.x * 0.05 + c.z * 0.05 + c.x * 0.02;
    if (CloudForm.x > 0.0) {
        vec4 heap = noise(p * 1.9 + wide.yx * 0.04 + 0.17);
        shape = mix(shape, wide.w * 0.26 + heap.z * 0.36 + b.z * 0.18 + c.z * 0.12 + a.x * 0.08, CloudForm.x);
    }
    if (CloudForm.y > 0.0) {
        vec2 blown = vec2(p.x * 0.35 + p.y * 0.10, p.y * 2.6 - p.x * 0.25) + wide.xw * 0.16;
        vec4 fiber = noise(blown);
        vec4 thin = noise(blown * vec2(1.7, 3.7) + fiber.xy * 0.06);
        shape = mix(shape, wide.w * 0.34 + fiber.x * 0.26 + fiber.y * 0.16 + thin.y * 0.12 + thin.x * 0.12, CloudForm.y);
    }
    if (CloudForm.z > 0.0) {
        float bent = wide.x * 5.0 + a.x * 3.0;
        float wave = 0.5 + 0.5 * sin(p.y * 96.0 + p.x * 17.0 + bent * 2.2);
        float cut = 0.5 + 0.5 * sin(p.x * 52.0 - p.y * 9.0 + bent * 1.7 + a.w * 5.0);
        shape = mix(shape, wide.w * 0.36 + a.x * 0.10 + (wave * 0.62 + cut * 0.38) * 0.42 + b.x * 0.12, CloudForm.z);
    }
    float from = 1.0 - CloudLight.a - CloudShape.z * 0.5 + open;
    return smoothstep(from, from + CloudShape.z, mix(shape, 0.5, -0.45));
}

void main() {
    vec3 dir = DomeSize > 0.0 ? domeSide(gl_FragCoord.xy / DomeSize) : normalize(direction);
    float up = max(dir.y, 0.0);
    vec3 color = clearSky(dir);
    float haze = exp(-pow(up / max(Horizon.a, 0.005), 1.4));
    float open = 1.0 - haze;

    float shade = 0.0;
    vec3 space = vec3(0.0);
    if (NebulaCore.a + NebulaLeft.a + NebulaRight.a > 0.0) space = nebula(dir, shade);
    // The nebula pales as the sun climbs, more so under a strong one. It changes its side while it is gone
    float day = smoothstep(-0.02, 0.06, SunDirection.y);
    float bright = dot(color, vec3(0.3, 0.45, 0.25));
    float seen = mix(1.0, (1.0 - 0.7 * bright) / (1.0 + 0.7 * SunForm.x * smoothstep(0.0, 0.5, SunDirection.y)), day) * smoothstep(0.0, 0.05, abs(SunDirection.y));
    space *= seen;
    shade *= seen;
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
    float power = SunForm.x;
    halo += (exp(-away * 5.0) * 0.16 + exp(-away * 2.2) * 0.07) * max(power - 0.6, 0.0);
    color += Sun.rgb * (disc * 0.9 * min(power, 1.6) + halo * power) * risen;
    // A ring of light in ice far up, 22 degrees around the sun
    if (SunForm.z > 0.0) {
        float off = (away - 0.384) / 0.022;
        color += mix(Sun.rgb, vec3(1.0, 0.75, 0.55), 0.4 * exp(-pow(off + 1.0, 2.0))) * exp(-abs(off) * (off < 0.0 ? 2.2 : 0.7)) * SunForm.z * 0.28 * risen * open;
    }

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
    float hole = SunForm.y * SunOut * risen * (exp(-away * away * 14.0) * 0.55 + exp(-away * 2.0) * 0.12);
    float density = cover(p, wide, hole);
    vec3 source = SunDirection.y > -0.08 ? SunDirection : MoonDirection;
    vec2 aim = source.xz * 0.022;
    float ahead = cover(p + vec2(dot(aim, turn), dot(aim, vec2(-turn.y, turn.x))), wide, hole);
    vec4 relief = noise(p * 2.3 + wide.xw * 0.06);
    vec4 grain = noise(p * 7.9 + relief.xw * 0.04);
    float bumps = (relief.z * 0.42 + relief.x * 0.30 + grain.z * 0.28 - 0.5) * CloudShape.w;
    if (CloudForm.x > 0.0) bumps = mix(bumps, (noise(p * 5.7 + wide.xw * 0.05 + 0.17).z * 0.6 + grain.z * 0.4 - 0.5) * CloudShape.w * 1.1, CloudForm.x * 0.7);
    if (CloudForm.w > 0.0) {
        vec4 pouch = noise(p * 4.2 + wide.xw * 0.10 + 0.3);
        bumps = mix(bumps, (pouch.z * 0.75 + relief.z * 0.25 - 0.5) * CloudShape.w * 0.9, CloudForm.w);
    }
    float thick = density * (0.35 + 0.65 * smoothstep(0.25, 0.85, wide.w * 0.5 + relief.x * 0.5));
    float lit = clamp(exp(-thick * 1.9) * 0.9 + (density - ahead) * 1.5 * CloudShape.w + bumps * 0.8, 0.0, 1.2);
    vec3 cloud = mix(CloudDark.rgb, CloudLight.rgb, lit);
    float rim = density * (1.0 - density) * 4.0;
    cloud += Glow.rgb * (pow(toSun, 6.0) * (0.04 + 0.32 * lit * lit) + pow(toSun, 60.0) * (0.15 + rim * 0.9) * (1.0 - 0.6 * thick)) * (0.5 + 0.5 * power + hole * 1.5) * risen;
    cloud += Sun.rgb * (exp(-away * 11.0) * 0.45 + (1.0 - smoothstep(size * 0.5, size * 1.3, away)) * 0.6 * exp(-thick * 1.5)) * exp(-thick * 2.6) * power * risen;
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
        color += Glow.rgb * smoothstep(-1.6, 2.0, ray) * reach * 0.7 * Lights.z * (0.6 + 0.8 * SunForm.y * SunOut) * risen * step(0.0, toSun);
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
