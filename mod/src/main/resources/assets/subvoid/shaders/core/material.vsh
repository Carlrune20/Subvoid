#version 150

in vec3 Position;
in vec2 UV0;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;

out vec2 at;
out vec3 here;
out float sky;

void main() {
    // The same sum as in the game's own shaders, so that the depth is the same too
    vec3 pos = Position + ChunkOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    here = pos;
    at = UV0;
    sky = float(UV2.y) / 16.0;
}
