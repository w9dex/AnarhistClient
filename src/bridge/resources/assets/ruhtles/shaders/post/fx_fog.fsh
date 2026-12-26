#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// Height fog: thick in the valleys and over the water, thin up on the hills, worked out along each view ray in closed
// form. It lights up warm toward the sun and cold under the moon, and slow mist drifts along the ground.
// Slot 1: density, base height (world y), falloff, sun glow, ground mist, tint color, tint amount.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 1;

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    if (W_dimension > 0.5 || W_underwater > 0.5) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    float depth = depthAt(texCoord);
    bool sky = isSky(depth);
    if (sky && W_fixedSky) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 dir = viewDir(texCoord);
    float far = sky ? W_distance : min(length(worldAt(texCoord)), W_distance);

    float density = slot(S, 0) * 0.02 * (1.0 + W_rain * 1.5);
    float base = slot(S, 1);
    float falloff = max(slot(S, 2), 0.01);
    float k = 1.0 / falloff;
    float cameraY = W_camera.y;
    // the fog over a ray through density that falls off with height: d * e^(-(y - base) k)
    float start = density * exp(-(cameraY - base) * k);
    float dy = dir.y * k;
    float amount = abs(dy) > 1e-4 ? start * (1.0 - exp(-far * dy)) / dy : start * far;
    // mist that drifts low along the ground
    if (!sky && slot(S, 4) > 0.0) {
        vec3 p = worldAt(texCoord);
        vec3 worldPos = p + W_camera;
        float low = exp(-max(worldPos.y - base, 0.0) * 0.5);
        float drift = fbm3(vec3(worldPos.xz * 0.06, W_time * 0.05).xzy + vec3(W_time * 0.03, 0.0, 0.0));
        amount += low * smoothstep(0.35, 0.8, drift) * slot(S, 4) * min(far / 24.0, 1.0) * 0.35;
    }
    // closed in, in caves, there is little of it
    amount *= mix(0.25, 1.0, W_skyLight);
    float fog = 1.0 - exp(-max(amount, 0.0));
    if (sky) fog *= smoothstep(0.35, 0.0, dir.y) * 0.6;

    // light scattered toward the sun, or the moon at night
    vec3 light = normalize(mix(W_sun, W_moon, W_night));
    float toward = max(dot(dir, light), 0.0);
    vec3 glowColor = mix(vec3(1.0, 0.72, 0.45), vec3(0.45, 0.55, 0.85), W_night);
    vec3 color = mix(W_fog, slotColor(S, 5), slot(S, 8));
    color += glowColor * (pow(toward, 8.0) * 0.6 + pow(toward, 2.0) * 0.15) * slot(S, 3) * (1.0 - W_rain * 0.7);
    color *= mix(1.0, 0.35, W_night * 0.6);
    fragColor = vec4(mix(scene, color, clamp(fog, 0.0, 0.92)), 1.0);
}
