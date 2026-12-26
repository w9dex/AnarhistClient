#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// Light through the air: from every pixel toward the sun (or the moon at night) the march gathers the open sky it
// passes, so beams fall through the leaves, past the edges of hills and into the mouths of caves, warm at sunset,
// pale under the moon. Dust drifts in the beams.
// Slot 2: strength, length, dust, color tint, tint amount.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 2;
const int STEPS = 40;

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    float depth = depthAt(texCoord);
    if (W_dimension > 0.5 || (W_fixedSky && isSky(depth))) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    bool moonLight = W_sun.y < 0.0;
    vec3 lightDir = normalize(moonLight ? W_moon : W_sun);
    float above = smoothstep(-0.05, 0.08, lightDir.y);
    vec4 light = project(lightDir * 1000.0);
    if (above <= 0.0 || light.w < 0.0) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 dir = viewDir(texCoord);
    float facing = max(dot(dir, lightDir), 0.0);
    vec2 toLight = light.xy - texCoord;
    // the beams are seen only looking somewhere toward the light
    float edge = smoothstep(1.6, 0.4, length(toLight * vec2(OutSize.x / OutSize.y, 1.0)));
    if (edge <= 0.0) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec2 stepUv = toLight * slot(S, 1) / float(STEPS);
    vec2 uv = texCoord + stepUv * pixelNoise(gl_FragCoord.xy);
    float weight = 1.0;
    float sum = 0.0;
    for (int i = 0; i < STEPS; i++) {
        if (onScreen(uv)) {
            float open = isSky(depthAt(uv)) ? 1.0 : 0.0;
            sum += open * weight;
        }
        weight *= 0.965;
        uv += stepUv;
    }
    sum /= float(STEPS) * 0.55;
    // dust caught in the light
    vec3 world = isSky(depth) ? dir * 32.0 : toWorld(texCoord, depth);
    float dust = 1.0 + (noise3((W_camera + world * 0.5) * 0.7 + W_time * 0.2) - 0.5) * slot(S, 2);

    vec3 color = moonLight ? vec3(0.5, 0.6, 0.9) * 0.45 : mix(vec3(1.0, 0.55, 0.25), vec3(1.0, 0.92, 0.78), smoothstep(0.0, 0.5, lightDir.y));
    color = mix(color, slotColor(S, 3), slot(S, 6));
    float strength = slot(S, 0) * above * edge * (0.35 + 0.65 * pow(facing, 3.0)) * (1.0 - W_rain * 0.8);
    if (W_underwater > 0.5) strength *= 1.6;
    fragColor = vec4(scene + color * sum * dust * strength * 0.5, 1.0);
}
