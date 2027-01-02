#version 150

// A bullet hole makes what is there darker or brighter, whatever light is on it. Half grey changes nothing
uniform sampler2D Sampler0;
uniform sampler2D Behind;  // the closest thing that is neither water nor glass
uniform float Through;     // whether to compare with it

in vec2 at;
in float much;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, at);
    if (color.a < 0.1) discard;
    if (Through > 0.5) {
        // Only on a surface that is really there. Some blocks look smaller than what bullets hit
        float mine = 1.0 - gl_FragCoord.z, there = 1.0 - texelFetch(Behind, ivec2(gl_FragCoord.xy), 0).r;
        if (mine < there * 0.997 || mine > there * 1.04) discard;
    }
    fragColor = vec4(mix(vec3(0.5), color.rgb, much * color.a), 1.0);
}
