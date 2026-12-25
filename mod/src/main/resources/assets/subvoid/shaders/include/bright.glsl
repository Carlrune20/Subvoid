// What glows by itself, and whether something stands in front of it
uniform sampler2D Bright;
uniform sampler2D BrightDepth;

// Depth is close to 1 minus a distance divided by another, so this allows a few thousandths of the distance
float seen(float bright, float depth) { return step((1.0 - depth) * 0.996, 1.0 - bright); }
