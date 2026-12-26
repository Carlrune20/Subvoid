// Dusty air swallows what is far away, a little more of it low above the ground. Needs sky.glsl

// How much of something this many blocks away is lost in the haze. Fog is the first number of Air
float haze(float far, float fog) { return clamp(1.0 - exp(-pow(far * (0.0016 + fog * 0.0085), 1.35)), 0.0, 1.0); }

vec3 hazeColor(vec3 dir) { return clearSky(vec3(dir.x, max(dir.y, 0.0) * 0.5, dir.z)); }
