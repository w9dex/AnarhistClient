#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// Two intersecting faces per flake, rotated in world space.
// UV0.x carries time, UV1.y encodes size, UV2 carries the face corner and seed.
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 uv;
layout(location = 2) flat out vec4 seed;
layout(location = 3) flat out vec2 light;
layout(location = 4) flat out float seconds;

vec4 hash4(float n) {
    vec4 p = fract(vec4(n) * vec4(0.1031, 0.1030, 0.0973, 0.1099));
    p += dot(p, p.wzxy + 33.33);
    return fract((p.xxyz + p.yzzw) * p.zywx);
}

mat3 rotation(vec3 a, float angle) {
    float s = sin(angle);
    float c = cos(angle);
    float o = 1.0 - c;
    return mat3(o * a.x * a.x + c, o * a.x * a.y + a.z * s, o * a.z * a.x - a.y * s,
                o * a.x * a.y - a.z * s, o * a.y * a.y + c, o * a.y * a.z + a.x * s,
                o * a.z * a.x + a.y * s, o * a.y * a.z - a.x * s, o * a.z * a.z + c);
}

void main() {
    float size = float(UV1.y) / 100.0;
    int corner = UV2.x & 3;
    bool secondFace = UV2.x >= 4;
    float id = float(UV2.y);
    vec4 h = hash4(id + 0.5);
    vec4 g = hash4(id * 1.618 + 71.3);
    float time = UV0.x;
    vec3 p = Position;
    float dist = length(p);
    float fade = smoothstep(0.25, 1.1, dist);
    vec3 axis = normalize(g.xyz - 0.5 + vec3(0.0, 0.001, 0.0));
    mat3 spin = rotation(axis, time * (0.6 + 1.6 * g.w) * (g.z > 0.5 ? 1.0 : -1.0) + h.y * 6.2832);
    vec3 right = secondFace ? spin[2] : spin[0];
    vec3 up = spin[1];
    vec3 normal = normalize(cross(right, up));
    // big flakes are rare, most are small
    float radius = size * (0.045 + 0.12 * h.w * h.w + 0.03 * g.x);
    // A corner can get closer to the near plane than the flake's centre.
    float nearest = -(ModelViewMat * vec4(p, 1.0)).z - radius * 1.41421356;
    fade *= smoothstep(0.25, 1.1, nearest);
    vec2 c = vec2(corner == 1 || corner == 2 ? 1.0 : -1.0, corner >= 2 ? 1.0 : -1.0);
    vec3 world = p + (right * c.x + up * c.y) * radius;

    gl_Position = ProjMat * ModelViewMat * vec4(world, 1.0);

    // how much the face looks at the camera: full faces glint, side views are fainter
    float facing = abs(dot(normal, -p / max(dist, 1.0e-3)));
    light = vec2(facing, abs(normal.y));
    vertexColor = vec4(Color.rgb, Color.a * fade);
    uv = c;
    seed = vec4(h.zw, g.zw);
    seconds = time;
}
