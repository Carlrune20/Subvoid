// Where things are, from the depth of the picture, and whether the sun or the moon reaches them
#moj_import <subvoid:far.glsl>

uniform sampler2D Depth;
uniform sampler2D Shadow;     // the world as the light sees it
uniform sampler2D NearShadow; // the same, sharper and only close to the camera
uniform mat4 FromScreen;     // from the picture to blocks around the camera
uniform mat4 ToShadow;       // from blocks around the camera to the picture the light sees
uniform mat4 ToNearShadow;
uniform vec3 LightDirection; // towards the sun, or the moon at night
uniform float LightAmount;   // 0 while neither is up
uniform float Reach;         // how many blocks around the camera have shadows, 0 without any
uniform float NearReach;

vec3 place(vec2 at, float depth) {
    if (depth >= 1.0 && FarReach > 0.0) {
        float far = texture(FarDepth, at).r;
        if (far < 1.0) return farPlace(at, far);
    }
    vec4 p = FromScreen * vec4(vec3(at, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

// 1 in the light, 0 in the shadow
float lightAt(vec3 place, float bias) {
    vec3 p = (ToShadow * vec4(place, 1.0)).xyz * 0.5 + 0.5;
    if (any(lessThan(p, vec3(0.0))) || any(greaterThan(p, vec3(1.0)))) return 1.0;
    return step(p.z - bias, texture(Shadow, p.xy).r);
}

float random(vec2 pixel) { return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))); }
