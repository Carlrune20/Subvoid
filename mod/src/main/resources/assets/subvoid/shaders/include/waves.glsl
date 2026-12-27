// The waves on water, and the light that they gather on the ground below
uniform vec3 Eye64;   // where the camera is, starting over every 64 blocks
uniform float Clock;  // seconds
uniform float Rain;

const float TURN = 6.2832 / 64.0;
// Which way each wave goes, and how often it fits 64 blocks. They are whole numbers, so that all of them meet where the places start over
const vec2 WAVES[16] = vec2[16](vec2(5, 2), vec2(-4, 7), vec2(11, -6), vec2(9, 13), vec2(-19, 9), vec2(23, 15), vec2(-14, -31), vec2(38, -17),
    vec2(-41, 33), vec2(29, 58), vec2(77, -21), vec2(-52, -76), vec2(97, 61), vec2(-134, 46), vec2(84, -151), vec2(163, 128));

// How steep the water is at a place, and how much of its waves is too small to see from here. Crests are sharper than the hollows between them
vec3 waves(vec2 p, float pixel, float wind) {
    vec2 steep = vec2(0.0);
    float lost = 0.0;
    for (int i = 0; i < 16; i++) {
        float often = length(WAVES[i]);
        vec2 way = WAVES[i] / often;
        // Longer waves are quicker, like on real water
        float turn = dot(p, WAVES[i]) * TURN + Clock * sqrt(often * TURN * 9.8) * 0.75 + float(i) * 2.4;
        float strong = 0.085 * pow(0.93, float(i)) * wind;
        if (i > 9) strong += 0.05 * Rain;
        float seen = exp(-pow(often * TURN * pixel, 2.0) * 0.7);
        float lean = exp(sin(turn) - 1.0) * cos(turn) * strong;
        steep += way * lean * seen;
        lost += strong * strong * 0.12 * (1.0 - seen * seen);
        // Small waves are carried along by large ones, which is what makes the pattern uneven
        p -= way * lean * 14.0 / often;
    }
    return vec3(steep, lost);
}

// The net of bright lines on the ground below clear water, about 1 on average. It fits 64 blocks too
float caustics(vec2 p) {
    const mat3 TURNED = mat3(-2.0, -1.0, 2.0, 3.0, -2.0, 1.0, 1.0, 2.0, 2.0);
    vec3 a = vec3(p * 0.25, Clock * 0.12) * TURNED * 0.5, b = a * TURNED * 0.5, c = b * TURNED * 0.25;
    float away = min(min(length(0.5 - fract(a)), length(0.5 - fract(b))), length(0.5 - fract(c)));
    return 0.85 + min(pow(away, 7.0) * 25.0, 1.5) * 0.9;
}
