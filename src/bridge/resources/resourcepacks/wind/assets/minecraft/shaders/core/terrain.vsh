#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:terrainglobals.glsl>
#ifndef MULTIDRAW_TERRAIN
    #include <minecraft:chunksection.glsl>
#endif

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV2;
#ifdef MULTIDRAW_TERRAIN
layout(location = 4) in ivec3 ChunkPosition;
layout(location = 5) in float ChunkVisibility;
#endif

#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
layout(location = 4) out float chunkVisibility;

#ifdef ALPHA_CUTOUT
// ruhtless GrassWind: grass, leaves and vines (the plants tinted green) sway, gusts run over them as broad waves
vec3 ruhtlesWind(vec3 worldPos, vec4 color) {
    float sway = smoothstep(0.02, 0.1, color.g - max(color.r, color.b));
    if (sway <= 0.0) return vec3(0.0);
    float t = GameTime * 1200.0;
    vec2 windDir = normalize(vec2(1.0, 0.35));
    float along = dot(worldPos.xz, windDir);
    float gust = pow(0.5 + 0.5 * sin(along * 0.09 - t * 1.4), 3.0) * (0.6 + 0.4 * sin(along * 0.023 - t * 0.31));
    float flutter = sin(t * 2.6 + worldPos.x * 0.9 + worldPos.z * 0.7 + worldPos.y * 0.5) * 0.6 + sin(t * 4.3 + worldPos.z * 1.3 - worldPos.x * 0.4) * 0.3;
    vec3 push = vec3(windDir.x, 0.0, windDir.y) * (0.015 + gust * 0.09 + flutter * 0.018 * (0.4 + gust));
    push.y = flutter * 0.006 - gust * 0.01;
    return push * sway;
}
#endif

void main() {
    vec3 pos = Position + (ChunkPosition - CameraBlockPos) + CameraOffset;
#ifdef ALPHA_CUTOUT
    pos += ruhtlesWind(Position + vec3(ChunkPosition), Color);
#endif
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    #ifndef OIT_ALPHA_ONLY
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
    #else
    vertexColor = Color;
    #endif
    texCoord0 = UV0;

    const float chunkFullyVisibleRange = 16.0;
    float dist = length(pos);
    chunkVisibility = mix(1.0, ChunkVisibility, clamp((dist - chunkFullyVisibleRange) / chunkFullyVisibleRange, 0.0, 1.0));
}
