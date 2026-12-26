#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>
#include <ruhtles:world_reflection.glsl>
#include <ruhtles:season_sky.glsl>
#include <ruhtles:season_water_surface.glsl>

uniform sampler2D InSampler;
uniform sampler2D WaterSampler;


layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
    vec2 WaterSize;

};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec3 waterMaterial(vec3 scene, vec3 surface, vec3 view, float distance, int style) {
    vec3 normal = seasonWaterNormal(surface, distance, style);
    vec3 reflectedRay = reflect(view, normal);
    reflectedRay = normalize(vec3(reflectedRay.x, max(reflectedRay.y, 0.004), reflectedRay.z));
    vec3 hit = traceReflection(surface + vec3(0, 0.08, 0), reflectedRay, 52.0);
    if (hit.z <= 0.0) return scene;
    vec3 hitPosition = worldAt(hit.xy);
    float above = smoothstep(0.08, 0.32, hitPosition.y - surface.y);
    float strength = hit.z * above * seasonWaterFresnel(normal, view, style);
    return mix(scene, textureLod(InSampler, hit.xy, 0.0).rgb, strength);
}
void main() {
    worldSetup();
    vec3 scene = textureLod(InSampler, texCoord, 0.0).rgb;
    if (wf(115) <= 0.5 || W_underwater >= 0.5) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    ivec2 size = textureSize(WaterSampler, 0);
    ivec2 pixel = clamp(ivec2(texCoord * vec2(size)), ivec2(0), size - 1);
    float distance = texelFetch(WaterSampler, pixel, 0).r;
    int style = int(wf(126));
    if (distance > 0.0) {
        seasonSetup();
        vec3 nearPoint = toWorld(texCoord, 0.75);
        vec3 farPoint = toWorld(texCoord, 0.25);
        vec3 ray = normalize(farPoint - nearPoint);
        if (dot(ray, farPoint + nearPoint) < 0.0) ray = -ray;
        vec3 rayOffset = nearPoint - ray * dot(nearPoint, ray);
        vec3 surface = rayOffset + ray * sqrt(max(0.0, distance * distance - dot(rayOffset, rayOffset)));
        scene = waterMaterial(scene, surface, ray, distance, style);
    }
    fragColor = vec4(clamp(scene, 0.0, 1.0), 1.0);
}
