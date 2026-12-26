// What things in the picture are made of, from material.fsh
uniform sampler2D Surface;  // which way it leans, how smooth it is and how much light from the sky is there, and its shine, with 1 added for water. For glass it is 2 and how clear it is. Below 0 it is in front of what the picture shows

vec2 folded(vec2 p) { return (1.0 - abs(p.yx)) * vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0); }

vec2 packSide(vec3 side) {
    vec2 p = side.xy / (abs(side.x) + abs(side.y) + abs(side.z));
    return side.z < 0.0 ? folded(p) : p;
}

vec3 unpackSide(vec2 p) {
    float z = 1.0 - abs(p.x) - abs(p.y);
    return normalize(vec3(z < 0.0 ? folded(p) : p, z));
}

// The light from the sky in whole numbers from 0 to 15, and how smooth it is after the point
float packLight(float smooth_, float sky) { return floor(clamp(sky, 0.0, 15.0) + 0.5) + clamp(smooth_, 0.0, 1.0) * 0.98; }

float smoothOf(vec4 surface) { return fract(surface.b) / 0.98; }

float skyOf(vec4 surface) { return floor(surface.b); }

float roughness(float smooth_) { return max((1.0 - smooth_) * (1.0 - smooth_), 0.02); }

// The bright spot that a light leaves on a surface
float spot(vec3 side, vec3 toEye, vec3 toLight, float rough) {
    vec3 between = normalize(toEye + toLight);
    float a = rough * rough, n = max(dot(side, between), 0.0), d = n * n * (a - 1.0) + 1.0;
    float facing = max(dot(side, toLight), 0.0), k = rough * 0.5 + 0.01;
    float seen = facing / ((facing * (1.0 - k) + k) * (max(dot(side, toEye), 0.0) * (1.0 - k) + k) * 4.0);
    return min(a / (3.1416 * d * d) * seen, 6.0);
}
