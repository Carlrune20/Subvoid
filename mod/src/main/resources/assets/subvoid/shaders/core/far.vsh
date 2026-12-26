#version 150

in vec3 Position;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;

out vec3 here;   // from the camera
out vec4 color;
flat out vec3 side;

void main() {
    here = Position + ChunkOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(here, 1.0);
    color = Color;
    side = Normal;
}
