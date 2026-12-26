#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>
#include <ruhtles:world_reflection.glsl>

// Slot 5: water, glossy, waves, wet in rain, distance.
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

const int S = 5;

vec3 shadeGround(vec3 scene, vec3 position, vec3 view) {
    if (slot(S, 1) <= 0.0 && W_rain * slot(S, 3) <= 0.0) return scene;
    vec2 px = 1.0 / DepthSize;
    vec3 normal = stableSurfaceNormal(texCoord, position, px);
    if (dot(normal, normal) < 0.5) return scene;
    vec3 c1 = texture(InSampler, texCoord + vec2(px.x, 0.0) * 1.5).rgb;
    vec3 c2 = texture(InSampler, texCoord - vec2(px.x, 0.0) * 1.5).rgb;
    vec3 c3 = texture(InSampler, texCoord + vec2(0.0, px.y) * 1.5).rgb;
    float variance = abs(luma(c1) - luma(scene)) + abs(luma(c2) - luma(scene)) + abs(luma(c3) - luma(scene));
    float smoothness = 1.0 - smoothstep(0.0, 0.06, variance);
    float wet = W_rain * slot(S, 3) * W_skyLight * smoothstep(0.6, 0.95, normal.y);
    float cosine = clamp(dot(normal, -view), 0.0, 1.0);
    float amount = (smoothness * slot(S, 1) * 0.24 + wet * 0.4) * smoothstep(0.08, 0.28, cosine);
    if (amount <= 0.01) return scene;

    vec3 direction = reflect(view, normal);
    vec3 reflected = reflectionSky(direction);
    vec3 hit = traceReflection(position + normal * 0.075, direction, slot(S, 4));
    if (hit.z > 0.0) reflected = mix(reflected, textureLod(InSampler, hit.xy, 0.0).rgb, hit.z);
    float fresnel = 0.02 + 0.98 * pow(1.0 - cosine, 5.0);
    return scene + reflected * (1.0 - scene) * clamp(fresnel * amount, 0.0, 0.40);
}

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    vec3 mask = textureLod(WaterSampler, texCoord, 0.0).rgb;
    float depth = depthAt(texCoord);
    if (mask.b > 0.5 || isSky(depth) || W_underwater > 0.5) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 position = toWorld(texCoord, depth);
    float distanceToScene = length(position);
    if (!(distanceToScene >= 0.7 && distanceToScene <= 128.0)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    fragColor = vec4(shadeGround(scene, position, position / distanceToScene), 1.0);
}
