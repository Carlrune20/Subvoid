// Land beyond the chunks that the game has. It has a depth picture of its own, because one depth cannot tell apart what is close and what is thousands of blocks away
uniform sampler2D FarDepth;
uniform mat4 FromFarScreen; // from that picture to blocks around the camera
uniform float FarReach;     // how many blocks away the land ends, 0 without any

vec3 farPlace(vec2 at, float depth) {
    vec4 p = FromFarScreen * vec4(vec3(at, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

// Whether nothing but sky is there. The depth is that of the main picture
bool sky(vec2 at, float depth) { return depth >= 1.0 && (FarReach == 0.0 || texture(FarDepth, at).r >= 1.0); }

// Far water has mirrored the sky already when the light comes to it, and has the number after those of the sides
bool farWater(float alpha) { return int(alpha * 255.0 + 0.5) == 7; }

// The side that far land shows, which far.fsh leaves in the alpha of the picture
vec3 farSide(float alpha) {
    int side = int(alpha * 255.0 + 0.5) - 1;
    return side == 2 ? vec3(0.0, 0.0, -1.0) : side == 3 ? vec3(0.0, 0.0, 1.0) : side == 4 ? vec3(-1.0, 0.0, 0.0) : side == 5 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
}
