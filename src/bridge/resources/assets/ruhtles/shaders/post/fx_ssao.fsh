#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// Ambient occlusion: around every pixel points in the half sphere over its surface are checked against the depth
// buffer, the more of them are inside something, the less ambient light reaches the pixel. Corners, the joints of
// blocks, the ground under mobs and narrow gaps get soft shade. Written as a gray value, blurred and applied after.
// Slot 4: strength, radius.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 4;
const int SAMPLES = 14;

void main() {
    worldSetup();
    float depth = depthAt(texCoord);
    if (isSky(depth)) {
        fragColor = vec4(1.0);
        return;
    }
    vec3 p = toWorld(texCoord, depth);
    float far = length(p);
    // the hand is not shaded, far away it does not matter
    if (!(far >= 0.7 && far <= 96.0)) {
        fragColor = vec4(1.0);
        return;
    }
    vec2 px = 1.0 / DepthSize;
    vec3 n = stableSurfaceNormal(texCoord, p, px);
    if (dot(n, n) < 0.5) {
        fragColor = vec4(1.0);
        return;
    }
    float radius = slot(S, 1);
    // A stable hemisphere on each block face. Rotating at sub-block grid boundaries leaves lines.
    float side = n.z >= 0.0 ? 1.0 : -1.0;
    float a = -1.0 / (side + n.z);
    float b = n.x * n.y * a;
    vec3 tr = vec3(1.0 + side * n.x * n.x * a, side * b, -side * n.x);
    vec3 br = vec3(b, side + n.y * n.y * a, -n.y);
    float facing = dot(n, -p / far);
    float occlusion = 0.0;
    for (int i = 0; i < SAMPLES; i++) {
        float fi = float(i);
        // a spiral over the half sphere, more points close to the surface
        float h = (fi + 0.5) / float(SAMPLES);
        float angle = fi * 2.39996;
        float r = sqrt(1.0 - h * h);
        vec3 dir = tr * cos(angle) * r + br * sin(angle) * r + n * h;
        float scale = mix(0.2, 1.0, pow((fi + 1.0) / float(SAMPLES), 1.5));
        vec3 s = p + n * 0.03 + dir * radius * scale;
        vec4 q = project(s);
        if (q.w < 0.0 || !onScreen(q.xy)) continue;
        float d = depthAt(q.xy);
        if (isSky(d)) continue;
        vec3 hit = toWorld(q.xy, d);
        float diff = length(s) - length(hit);
        float range = 1.0 - smoothstep(radius * 0.5, radius, length(p - hit));
        float above = smoothstep(0.015, 0.07, dot(hit - p, n));
        occlusion += smoothstep(0.025, 0.08, diff) * range * above;
    }
    float ao = 1.0 - occlusion / float(SAMPLES) * slot(S, 0) * smoothstep(0.025, 0.18, facing);
    ao = mix(ao, 1.0, smoothstep(48.0, 96.0, far));
    fragColor = vec4(vec3(clamp(ao, 0.32, 1.0)), 1.0);
}
