layout(location = 0) in vec3 skyRay;

vec3 skyDirection() {
    return normalize(skyRay);
}

vec2 skyPatternCoord() {
    vec3 direction = skyDirection();
    // The planar artwork follows a fixed azimuth and the world horizon without an angular wrap seam.
    return vec2(dot(direction.xz, vec2(0.94, 0.342)), direction.y) * vec2(2.4, 2.0);
}
