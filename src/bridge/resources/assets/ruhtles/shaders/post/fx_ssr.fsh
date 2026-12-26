#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>
#include <ruhtles:world_reflection.glsl>

// Slot 5: water, glossy, waves, wet in rain, distance.
uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 5;

vec2 waveSlope(vec2 pos) {
    const vec2 a = vec2(27.0, 13.0) * (6.2831853 / 512.0);
    const vec2 b = vec2(-18.0, 39.0) * (6.2831853 / 512.0);
    const vec2 c = vec2(69.0, -37.0) * (6.2831853 / 512.0);
    float phase = W_time * (6.2831853 / 60.0);
    return a * (0.025 * cos(dot(a, pos) - phase * 7.0))
        + b * (0.018 * cos(dot(b, pos) + phase * 11.0))
        + c * (0.006 * cos(dot(c, pos) - phase * 17.0));
}

vec3 shadeWater(vec3 scene, vec3 surface, vec3 view, float amount) {
    if (amount <= 0.0) return scene;
    vec3 normal = vec3(0.0, 1.0, 0.0);
    float waves = slot(S, 2) * (1.0 + W_rain);
    if (waves > 0.0) {
        vec2 pos = mod((surface + W_camera).xz, 512.0);
        vec2 slope = waveSlope(pos) * waves;
        normal = normalize(vec3(-slope.x, 1.0, -slope.y));
    }
    vec3 direction = reflect(view, normal);
    direction = normalize(vec3(direction.x, max(direction.y, 0.025), direction.z));
    vec3 reflected = reflectionSky(direction);
    vec3 hit = traceReflection(surface + vec3(0.0, 0.075, 0.0), direction, slot(S, 4));
    if (hit.z > 0.0 && worldAt(hit.xy).y > surface.y + 0.08) {
        reflected = mix(reflected, textureLod(InSampler, hit.xy, 0.0).rgb, hit.z);
    }
    float cosine = clamp(dot(normal, -view), 0.0, 1.0);
    float fresnel = 0.02 + 0.98 * pow(1.0 - cosine, 5.0);
    float weight = mix(0.2, 0.85, fresnel) * smoothstep(0.0002, 0.012, -view.y);
    return mix(scene, reflected, clamp(weight * amount, 0.0, 0.75));
}

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    if (wf(115) > 0.5) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    float depth = depthAt(texCoord);
    bool sky = isSky(depth);
    vec3 position = toWorld(texCoord, sky ? 0.5 : depth);
    float capturedDistance = length(position);
    float water = screenWaterDistance(position, capturedDistance, sky);
    if (water > 0.0) {
        vec3 view = position / capturedDistance;
        scene = shadeWater(scene, view * water, view, slot(S, 0));
    }
    fragColor = vec4(scene, 1.0);
}
