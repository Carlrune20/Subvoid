// The sky as a small picture, for reflections. Straight up is in its middle, and the horizon runs along its edge
vec3 domeSide(vec2 at) {
    vec2 p = at * 2.0 - 1.0, q = vec2(p.x + p.y, p.x - p.y) * 0.5;
    return normalize(vec3(q.x, max(1.0 - abs(q.x) - abs(q.y), 0.0), q.y));
}

vec2 domeAt(vec3 dir) {
    dir.y = max(dir.y, 0.0);
    vec2 q = dir.xz / max(abs(dir.x) + dir.y + abs(dir.z), 0.0001);
    return vec2(q.x + q.y, q.x - q.y) * 0.5 + 0.5;
}
