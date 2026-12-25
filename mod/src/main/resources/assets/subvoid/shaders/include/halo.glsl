// The glow around what is bright, from three pictures that are blurred more and more
uniform sampler2D Halo0;
uniform sampler2D Halo1;
uniform sampler2D Halo2;

vec3 halo(vec2 at) {
    vec3 sum = texture(Halo0, at).rgb * 0.5 + texture(Halo1, at).rgb * 0.7 + texture(Halo2, at).rgb * 0.9;
    // Small lamps glow visibly, and large ones do not drown everything
    return 0.6 * (1.0 - exp(-2.2 * sum));
}
