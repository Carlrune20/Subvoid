#version 150

// The game's own way to draw water and glass, but water has no texture. How much it hides depends on how deep it is
#moj_import <fog.glsl>
#moj_import <subvoid:waves.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Shines;      // what each texture is, from Surfaces.java
uniform sampler2D SolidDepth;  // the closest thing that is neither water nor glass
uniform mat4 FromScreen;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform float InFluid;

in vec3 here;
in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 shine = textureLod(Shines, texCoord0, 0.0);
    vec4 color;
    if (shine.b > 0.25 && shine.b < 0.75) {
        vec4 p = FromScreen * vec4(vec3(gl_FragCoord.xy / vec2(textureSize(SolidDepth, 0)), texelFetch(SolidDepth, ivec2(gl_FragCoord.xy), 0).r) * 2.0 - 1.0, 1.0);
        float deep = max(length(p.xyz / p.w) - length(here), 0.0);
        // From below there is no water behind it
        color = vec4(vertexColor.rgb * vec3(0.50, 0.62, 0.50), InFluid > 0.5 ? 0.0 : 0.97 * (1.0 - exp(-0.10 - 0.17 * deep)));
        vec3 side = normalize(cross(dFdx(here), dFdy(here)));
        if (shine.r < 0.95 && abs(side.y) < 0.3) {
            // Falling water is white with air
            vec3 at = here + Eye64;
            float along = dot(at, normalize(vec3(-side.z, 0.0, side.x))), high = at.y + Clock * 5.0;
            float white = 0.5 + 0.2 * sin(along * TURN * 61.0 + sin(high * TURN * 9.0) * 1.5) + 0.2 * sin(along * TURN * 143.0 + sin(high * TURN * 17.0) * 2.0) + 0.1 * sin(high * TURN * 37.0 + along * 5.0);
            color = mix(color, vec4(vec3(dot(vertexColor.rgb, vec3(0.45))) + vertexColor.rgb * 0.5, 0.8), 0.25 + 0.6 * smoothstep(0.35, 0.9, white));
        }
        color *= ColorModulator;
    } else color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
