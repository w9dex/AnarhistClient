#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:texture_sampling.glsl>
#include <minecraft:oit.glsl>
#include <minecraft:terrainglobals.glsl>
#ifndef MULTIDRAW_TERRAIN
    #include <minecraft:chunksection.glsl>
#endif

uniform sampler2D Sampler0;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
layout(location = 4) in float chunkVisibility;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

vec4 calculateFinalColor(vec4 color) {
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
    #else
    vec4 fogColor = FogColor;
    #endif
    return apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
}

#if defined(ALPHA_CUTOUT) && !defined(OIT_ALPHA_ONLY)
#define RUHTLES_FLOWERS
const float PETAL_CODE_FIRST = 240.0;
const float PETAL_LEVELS = 15.0;
const float MASK_CODE_FIRST = 8.0;
const float MASK_LEVELS = 23.0;
const float EMISSION = 0.85;

float petalGlow() {
    float code = round(texelFetch(Sampler0, clamp(ivec2(texCoord0 * vec2(TextureSize)), ivec2(0), TextureSize - 1), 0).a * 255.0);
    return code >= PETAL_CODE_FIRST && code < 255.0 ? (255.0 - code) / PETAL_LEVELS : 0.0;
}

vec3 petalLight(vec3 lit, vec3 albedo, float glow) {
    float luma = dot(albedo, vec3(0.2126, 0.7152, 0.0722));
    vec3 vivid = clamp(mix(vec3(luma), albedo, 1.25), 0.0, 1.0);
    return mix(lit, max(lit, vivid * EMISSION), glow);
}
#endif

void main() {
    vec4 albedo = UseRgss == 1 ? sampleRGSS(Sampler0, texCoord0, 1.0f / TextureSize) : sampleNearest(Sampler0, texCoord0, 1.0f / TextureSize);
    vec4 color = albedo * vertexColor;
    #ifdef RUHTLES_FLOWERS
    float glow = petalGlow();
    color.rgb = petalLight(color.rgb, albedo.rgb, glow);
    #endif
    #ifndef OIT_ALPHA_ONLY
    color = mix(FogColor * vec4(1, 1, 1, color.a), color, chunkVisibility);
    #endif
    #ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
    #endif

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #ifdef RUHTLES_FLOWERS
    if (glow > 0.0) fragColor.a = (MASK_CODE_FIRST + round(glow * MASK_LEVELS)) / 255.0;
    #endif
    #endif
}
