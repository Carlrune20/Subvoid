#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;

out vec2 at;
out vec4 tint;

void main() {
    // Only what has full light of its own glows. Everything else goes where nobody sees it
    gl_Position = UV2.x < 240 || UV2.y < 240 ? vec4(2.0, 2.0, 2.0, 1.0) : ProjMat * ModelViewMat * vec4(Position + ChunkOffset, 1.0);
    at = UV0;
    tint = Color;
}
