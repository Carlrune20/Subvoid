// The color and the strength of the light from lamps
uniform sampler3D Lamps;     // for every block around the camera the color of its light, times its level, and the level
uniform sampler3D Room;      // the light from the sky there, whether light can be there at all, and how bright all lamps make it
uniform sampler2D LightMap;  // what the game makes of the light from lamps and from the sky
uniform vec3 Eye;            // where the camera is in those

const vec3 FIELD = vec3(192.0, 96.0, 192.0);

vec4 lampAt(vec3 place, out vec2 room) {
    vec3 at = ((place + Eye) / FIELD).xzy;
    room = texture(Room, at).rg;
    return texture(Lamps, at);
}

// How bright all lamps together make a place, as a part of the game's highest level. Above 1 it is brighter than the game can make it
float lampSum(vec3 place, float air) { return texture(Room, ((place + Eye) / FIELD).xzy).b / max(air, 0.05) * 1.3333; }

// How the game shows white light of that strength, with some from the sky from 0 to 15. What is more than its highest level counts less and less
vec3 lampShown(float all, float sky) {
    all = min(all, 1.3);
    float more = all <= 1.0 ? 1.0 : 1.0 + 0.6 * (1.0 - exp(0.5 - 0.5 * all / (4.0 - 3.0 * all)));
    return texture(LightMap, vec2(min(all, 1.0) * 15.0 + 0.5, sky + 0.5) / 16.0).rgb * more;
}

// Whether light from the sky gets into the air between the camera and a place, from 0 to 1. Without it, there is no haze to see
float openAir(vec3 here, vec3 normal) {
    vec2 eye, room;
    lampAt(vec3(0.0), eye);
    lampAt(here + normal * 0.5, room);
    if (room.g < 0.05) lampAt(here + normal * 0.06, room);
    if (max(eye.g, room.g) < 0.05) return 1.0;
    float sky = max(eye.r / max(eye.g, 0.05), room.r / max(room.g, 0.05));
    vec3 edge = smoothstep(vec3(0.40), vec3(0.46), abs(here) / FIELD);
    return max(smoothstep(0.0, 0.6, sky), max(edge.x, max(edge.y, edge.z)));
}

// The game lights everything as if all lamps were white and only the closest one counted. This is how much of each color is really there
vec3 lampTint(vec3 here, vec3 normal) {
    vec2 room;
    vec3 place = here + normal * 0.5;
    vec4 lamp = lampAt(place, room);
    // Small things may have a wall right in front of them
    if (room.g < 0.05) {
        place = here + normal * 0.06;
        lamp = lampAt(place, room);
    }
    if (room.g < 0.05 || lamp.a < 0.002) return vec3(1.0);
    float level = min(lamp.a / room.g, 1.0) * 15.0, sky = min(room.r / room.g, 1.0) * 15.0;
    vec3 dark = texture(LightMap, vec2(0.5, sky + 0.5) / 16.0).rgb;
    vec3 lit = texture(LightMap, vec2(level + 0.5, sky + 0.5) / 16.0).rgb;
    // Where a lamp fades into the dark, its color has less to say than small lights that only the game knows. Without this, they would end in black spots
    vec3 faint = max(0.09 - dark, 0.0);
    vec3 tint = (faint + dark + max(lampShown(lampSum(place, room.g), sky) - dark, 0.0) * lamp.rgb / lamp.a) / max(faint + lit, 0.004);
    vec3 edge = smoothstep(vec3(0.40), vec3(0.46), abs(here) / FIELD);
    return mix(clamp(tint, 0.0, 6.0), vec3(1.0), max(edge.x, max(edge.y, edge.z)));
}
