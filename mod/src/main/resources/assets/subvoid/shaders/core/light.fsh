#version 150

// Light and air on the finished picture of the world, before the hands are drawn over it
#moj_import <subvoid:sky.glsl>
#moj_import <subvoid:shadow.glsl>
#moj_import <subvoid:haze.glsl>
#moj_import <subvoid:lamps.glsl>
#moj_import <subvoid:bright.glsl>
#moj_import <subvoid:halo.glsl>

uniform sampler2D Color;
uniform sampler2D Soft;   // the blurred picture of glow and light shafts
uniform vec4 Ambient;
uniform vec4 Sunlight;
uniform vec4 Air;         // fog, light shafts, glow, saturation
uniform vec2 Pixel;       // size of one pixel
uniform float InFluid;
uniform float Seed;

in vec2 at;

out vec4 fragColor;

// The side of the surface, from the places next to this one. Of two neighbours the closer one is on the same surface
vec3 side(vec3 here, vec2 step_) {
    vec3 next = place(at + step_, texture(Depth, at + step_).r) - here;
    vec3 last = here - place(at - step_, texture(Depth, at - step_).r);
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

void main() {
    vec4 found = texture(Color, at);
    vec3 color = found.rgb;
    float depth = texture(Depth, at).r;
    vec3 here = place(at, depth);
    float far = length(here);
    vec3 dir = here / far;
    vec4 soft = texture(Soft, at);

    vec4 bright = texture(Bright, at);
    float glows = bright.a * seen(texture(BrightDepth, at).r, depth);

    // Far land has the wrong depth in the main picture or none at all, and says itself which way it looks
    float farDepth = FarReach > 0.0 ? texture(FarDepth, at).r : 1.0;
    bool distant = false;
    if (farDepth < 1.0) {
        vec3 there = farPlace(at, farDepth);
        distant = depth >= 1.0 || abs(length(there) - far) < 0.5 + far * 0.02;
        if (distant) {
            here = there;
            far = length(here);
        }
    }

    if (depth < 1.0 || distant) {
        vec3 normal = normalize(cross(side(here, vec2(Pixel.x, 0.0)), side(here, vec2(0.0, Pixel.y))));
        // Nearly everything is made of blocks, so small errors of the depth are corrected to a straight side
        vec3 straight = step(0.96, abs(normal)) * sign(normal);
        if (dot(straight, straight) > 0.5) normal = straight;
        if (distant) normal = farSide(found.a);
        // The light of a green lamp is green, but a white lamp stays white in it
        color *= mix(lampTint(here, normal), vec3(1.0), glows);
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
                color *= 1.0 + Sunlight.rgb * Sunlight.a * LightAmount * light * (0.25 + 0.75 * facing);
            }
            color = mix(color, hazeColor(dir), haze(far, Air.x));
        }
    }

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
