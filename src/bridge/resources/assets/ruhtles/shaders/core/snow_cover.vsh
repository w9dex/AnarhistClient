#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec2 light;
layout(location = 3) out vec2 surface;
layout(location = 4) out vec3 surfaceNormal;
layout(location = 5) out vec3 toEye;
layout(location = 6) flat out vec3 sun;
layout(location = 7) out float trodden;
layout(location = 8) flat out float snowCoverage;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    light = Color.rg;
    surface = UV0;
    vec2 tilt = vec2(UV1) / 30000.0;
    surfaceNormal = abs(Normal.y) < 0.5 ? Normal : vec3(tilt.x, sqrt(max(0.0, 1.0 - dot(tilt, tilt))), tilt.y);
    toEye = -Position;
    vec2 sunXY = vec2(Color.a, Color.b) * 2.0 - 1.0;
    sun = vec3(sunXY.y, sunXY.x, sqrt(max(0.0, 1.0 - dot(sunXY, sunXY))) * 0.15);
    trodden = float(UV2.x) / 1000.0;
    snowCoverage = float(UV2.y) / 1000.0;
}
