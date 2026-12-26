#ifndef RUHTLES_WORLD_SURFACE_GLSL
#define RUHTLES_WORLD_SURFACE_GLSL

bool onScreen(vec2 uv) {
    return all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0)));
}

vec3 surfaceOffset(vec2 uv, vec3 p, float limitSquared) {
    if (!onScreen(uv)) return vec3(0.0);
    float depth = depthAt(uv);
    if (isSky(depth)) return vec3(0.0);
    vec3 offset = toWorld(uv, depth) - p;
    return dot(offset, offset) <= limitSquared ? offset : vec3(0.0);
}

vec3 surfaceTangent(vec2 uv, vec3 p, vec2 stepUv, float limitSquared) {
    vec3 ahead = surfaceOffset(uv + stepUv, p, limitSquared);
    vec3 behind = -surfaceOffset(uv - stepUv, p, limitSquared);
    float a = dot(ahead, ahead);
    float b = dot(behind, behind);
    return b == 0.0 || (a > 0.0 && a < b) ? ahead : behind;
}

// Cross two nearby surface tangents. Sky pixels and disconnected surfaces cannot supply a tangent.
vec3 normalAt(vec2 uv, vec3 p, vec2 px) {
    float span = max(0.18, length(p) * max(px.x, px.y) * 4.0);
    vec3 dx = surfaceTangent(uv, p, vec2(px.x, 0.0), span * span);
    vec3 dy = surfaceTangent(uv, p, vec2(0.0, px.y), span * span);
    vec3 normal = cross(dx, dy);
    float lengthSquared = dot(normal, normal);
    if (!(lengthSquared > 1e-16)) return vec3(0.0);
    normal *= inversesqrt(lengthSquared);
    return dot(normal, p) > 0.0 ? -normal : normal;
}

// Flat block faces should keep their orientation even when a neighbouring pixel crosses an edge.
vec3 stableSurfaceNormal(vec2 uv, vec3 p, vec2 px) {
    vec3 n = normalAt(uv, p, px);
    vec3 axis = abs(n);
    if (axis.x >= 0.95) return vec3(sign(n.x), 0.0, 0.0);
    if (axis.y >= 0.95) return vec3(0.0, sign(n.y), 0.0);
    if (axis.z >= 0.95) return vec3(0.0, 0.0, sign(n.z));
    return n;
}

#endif
