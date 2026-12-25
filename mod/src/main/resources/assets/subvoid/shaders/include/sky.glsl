// The values of the sky, blended by the game from the skies in data/subvoid/subvoid/sky. Each one is a color and a number, or four numbers
uniform vec4 Top;          // color overhead, how fast it is reached
uniform vec4 Middle;       // color above the horizon, how high it sits
uniform vec4 Horizon;      // color of the haze at the horizon, how high the haze reaches
uniform vec4 Glow;         // color of the glow around the sun, how far it reaches
uniform vec3 SunDirection;

// The sky without clouds and stars. Fog uses it too, so far terrain fades into the sky behind it
vec3 clearSky(vec3 dir) {
    float up = max(dir.y, 0.0);
    vec3 color = mix(Middle.rgb, Top.rgb, 1.0 - exp(-max(up - Middle.a * 0.4, 0.0) * Top.a));
    color = mix(color, Horizon.rgb, exp(-up / max(Middle.a, 0.01)));
    // The glow is wider along the horizon than upwards, like light in dusty air
    vec3 flat_ = normalize(vec3(dir.x, max(dir.y, 0.0) * 1.8, dir.z));
    vec3 sun = normalize(vec3(SunDirection.x, max(SunDirection.y, 0.0) * 1.8, SunDirection.z) + vec3(0.0, 0.0001, 0.0));
    float near = max(dot(flat_, sun), 0.0);
    float strength = pow(near, 2.0 + 30.0 * (1.0 - Glow.a)) * 0.6 + pow(near, 60.0) * 0.25;
    return color + Glow.rgb * strength * smoothstep(-0.25, 0.02, SunDirection.y);
}
