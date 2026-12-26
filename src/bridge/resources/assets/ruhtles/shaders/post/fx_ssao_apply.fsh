#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// The shade of the ambient occlusion blurred so the noise of the samples goes away, only across the same surface
// (neighbours at another depth are left out), then laid over the picture. Bright light keeps more of its color.

uniform sampler2D InSampler;
uniform sampler2D AoSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
    vec2 AoSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    float depth = depthAt(texCoord);
    if (isSky(depth)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 position = toWorld(texCoord, depth);
    float far = length(position);
    if (!(far >= 0.7 && far <= 96.0)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec2 px = 1.0 / DepthSize;
    vec3 normal = stableSurfaceNormal(texCoord, position, px);
    if (dot(normal, normal) < 0.5) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    float sum = 0.0;
    float total = 0.0;
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            vec2 uv = texCoord + vec2(float(x), float(y)) * px;
            if (!onScreen(uv)) continue;
            float d = depthAt(uv);
            if (isSky(d)) continue;
            vec3 offset = toWorld(uv, d) - position;
            if (length(offset) > max(0.27, far * 0.025)) continue;
            float gap = abs(dot(normal, offset));
            float limit = clamp(far * 0.004, 0.045, 0.17);
            if (!(gap < limit)) continue;
            float w = (1.0 - smoothstep(0.0, limit, gap)) * exp(-float(x * x + y * y) * 0.15);
            sum += textureLod(AoSampler, uv, 0.0).r * w;
            total += w;
        }
    }
    float ao = total > 1e-4 ? sum / total : 1.0;
    // bright light (torches, the sun on a face) is shaded less than dim ambient light
    ao = mix(ao, 1.0, smoothstep(0.6, 1.0, luma(scene)) * 0.5);
    fragColor = vec4(scene * ao, 1.0);
}
