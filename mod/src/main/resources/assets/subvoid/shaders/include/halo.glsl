// The glow around what is bright, from four pictures that are blurred more and more
uniform sampler2D Halo0;
uniform sampler2D Halo1;
uniform sampler2D Halo2;
uniform sampler2D Halo3;
uniform float Bloom;  // how strong the player wants it, usually 1

// Rounder than the usual blend between pixels, which shows as squares where a small picture is stretched this far
vec3 smoothly(sampler2D picture, vec2 at) {
    vec2 size = vec2(textureSize(picture, 0)), place = at * size - 0.5, part = fract(place), whole = place - part;
    vec2 a = (1.0 - part) * (1.0 - part) * (1.0 - part) / 6.0, d = part * part * part / 6.0;
    vec2 b = 2.0 / 3.0 - 0.5 * part * part * (2.0 - part), c = 1.0 - a - b - d;
    vec2 low = (whole - 0.5 + b / (a + b)) / size, high = (whole + 1.5 + d / (c + d)) / size;
    vec2 most = a + b;
    return mix(mix(texture(picture, high).rgb, texture(picture, vec2(low.x, high.y)).rgb, most.x),
               mix(texture(picture, vec2(high.x, low.y)).rgb, texture(picture, low).rgb, most.x), most.y);
}

vec3 halo(vec2 at) {
    vec3 sum = texture(Halo0, at).rgb * 0.7 + texture(Halo1, at).rgb * 1.1 + smoothly(Halo2, at) * 1.6 + smoothly(Halo3, at) * 1.8;
    // Small lamps glow visibly, and large ones do not drown everything
    return 0.85 * (1.0 - exp(-2.4 * Bloom * sum));
}
