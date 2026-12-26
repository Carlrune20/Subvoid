// Dusty air swallows what is far away, a little more of it low above the ground. Needs sky.glsl and far.glsl

// How much of something this many blocks away is lost in the haze. Fog is the first number of Air
float haze(float far, float fog) {
    float thick = 0.0016 + fog * 0.0085;
    // Clear air lets people see the far land. Real fog stays as thick as it is
    if (FarReach > 0.0) thick = min(thick, 0.0003 + 0.0085 * pow(fog, 4.0));
    float lost = 1.0 - exp(-pow(far * thick, 1.35));
    // Nobody sees where the land ends
    if (FarReach > 0.0) lost = max(lost, smoothstep(0.7, 1.0, far / FarReach));
    return clamp(lost, 0.0, 1.0);
}

// The color of the sky behind it, so that a hill in thick fog has no edge
vec3 hazeColor(vec3 dir) { return clearSky(vec3(dir.x, max(dir.y, 0.0), dir.z)); }
