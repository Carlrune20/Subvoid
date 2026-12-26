#version 150

// Puts the far land into the picture of the world before anything else is there
uniform sampler2D Color;
uniform sampler2D Distance;
uniform vec4 Planes;        // what the depth of the far land and that of the world are made with
uniform float End;          // how far the depth of the world reaches

in vec2 at;

out vec4 fragColor;

void main() {
    float depth = texture(Distance, at).r;
    if (depth >= 1.0) discard;
    float far = Planes.y / (depth * 2.0 - 1.0 + Planes.x);
    fragColor = texture(Color, at);
    gl_FragDepth = far >= End ? 1.0 : (Planes.w / far - Planes.z) * 0.5 + 0.5;
}
