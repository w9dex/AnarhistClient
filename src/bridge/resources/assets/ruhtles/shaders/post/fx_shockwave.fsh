#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// A shockwave from a hit: a sphere grows out of the target and every block and mob it passes lights up along the
// shell, with the edges of the blocks burning brighter, then dies away. Up to four at once.
// Slot 6: four waves of center (relative to the camera), radius, strength and color.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 6;

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    float depth = depthAt(texCoord);
    if (isSky(depth)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 p = toWorld(texCoord, depth);
    vec3 worldPos = p + W_camera;
    // how close the pixel is to the edge of its block
    vec3 f = abs(fract(worldPos + 0.5) - 0.5);
    float mid = f.x + f.y + f.z - min(f.x, min(f.y, f.z)) - max(f.x, max(f.y, f.z));
    float grid = 1.0 - smoothstep(0.0, 0.04, mid);
    vec3 add = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        float strength = slot(S, i * 8 + 4);
        if (strength <= 0.001) continue;
        vec3 center = vec3(slot(S, i * 8), slot(S, i * 8 + 1), slot(S, i * 8 + 2));
        float radius = slot(S, i * 8 + 3);
        vec3 color = vec3(slot(S, i * 8 + 5), slot(S, i * 8 + 6), slot(S, i * 8 + 7));
        float d = length(p - center);
        float width = 0.35 + radius * 0.08;
        float x = (d - radius) / width;
        float shell = exp(-x * x);
        // a faint fill inside the sphere, the bright shell, the block edges on fire along it
        float inside = smoothstep(radius, radius * 0.4, d) * 0.12;
        add += color * strength * (shell * (0.55 + grid * 1.6) + inside);
    }
    fragColor = vec4(scene + add * (0.4 + luma(scene) * 0.8), 1.0);
}
