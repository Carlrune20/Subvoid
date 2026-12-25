#version 150

// Only the glow, to be added to a picture
#moj_import <subvoid:halo.glsl>

in vec2 at;

out vec4 fragColor;

void main() { fragColor = vec4(halo(at), 0.0); }
