// The sky in water, glass and metal
#moj_import <subvoid:dome.glsl>

uniform sampler2D Dome;

// The sky in some direction. A blur of 0 is a mirror, and each step up is twice as blurred
vec3 skyMirror(vec3 dir, float blur) {
    vec2 size = vec2(textureSize(Dome, 0));
    // Beyond the edge is the other side of the sky
    return textureLod(Dome, clamp(domeAt(normalize(dir)), 1.0 / size, 1.0 - 1.0 / size), blur).rgb;
}

// How much of the light a surface mirrors. Seen from the front that is its shine, and along the surface nearly everything if it is smooth
float mirrored(float facing, float smooth_, float shine) { return shine + (max(smooth_, shine) - shine) * pow(1.0 - clamp(facing, 0.0, 1.0), 5.0); }

// The same for water. Facing is the dot product of its side and the way to the eyes
float waterFresnel(float facing) { return mirrored(facing, 1.0, 0.05); }
