// The color of the light from lamps
uniform sampler3D Lamps;     // for every block around the camera the color of its light, times its level, and the level
uniform sampler3D Room;      // the light from the sky there, and whether light can be there at all
uniform sampler2D LightMap;  // what the game makes of the light from lamps and from the sky
uniform vec3 Eye;            // where the camera is in those

const vec3 FIELD = vec3(192.0, 96.0, 192.0);

vec4 lampAt(vec3 place, out vec2 room) {
    vec3 at = ((place + Eye) / FIELD).xzy;
    room = texture(Room, at).rg;
    return texture(Lamps, at);
}

// The game lights everything as if all lamps were white. This is how much of each color is really there
vec3 lampTint(vec3 here, vec3 normal) {
    vec2 room;
    vec4 lamp = lampAt(here + normal * 0.5, room);
    // Small things may have a wall right in front of them
    if (room.g < 0.05) lamp = lampAt(here + normal * 0.06, room);
    if (room.g < 0.05 || lamp.a < 0.002) return vec3(1.0);
    float level = min(lamp.a / room.g, 1.0) * 15.0, sky = min(room.r / room.g, 1.0) * 15.0;
    vec3 dark = texture(LightMap, vec2(0.5, sky + 0.5) / 16.0).rgb;
    vec3 lit = texture(LightMap, vec2(level + 0.5, sky + 0.5) / 16.0).rgb;
    vec3 tint = (dark + max(lit - dark, 0.0) * lamp.rgb / lamp.a) / max(lit, 0.004);
    vec3 edge = smoothstep(vec3(0.40), vec3(0.46), abs(here) / FIELD);
    return mix(clamp(tint, 0.0, 1.0), vec3(1.0), max(edge.x, max(edge.y, edge.z)));
}
