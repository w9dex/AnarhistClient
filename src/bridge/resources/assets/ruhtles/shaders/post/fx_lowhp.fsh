#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// Low health: the world loses its color, the edges of the screen throb red with each heartbeat
// and the picture splits into colors and swells a little on every beat.
// Slot 9: how low (0..1), the beat (0..1, the heart's lub-dub), desaturation, color, aberration, zoom.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 9;

void main() {
    worldSetup();
    float low = slot(S, 0);
    float beat = slot(S, 1);
    vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
    vec2 c = texCoord - 0.5;
    // the screen swells toward the viewer on each beat
    float zoom = 1.0 - beat * low * slot(S, 7) * 0.02;
    vec2 uv = 0.5 + c * zoom;
    // colors split outward from the middle
    float split = low * (0.002 + beat * 0.006) * slot(S, 6);
    vec2 dir = c * aspect;
    vec3 scene;
    scene.r = texture(InSampler, uv + dir * split).r;
    scene.g = texture(InSampler, uv).g;
    scene.b = texture(InSampler, uv - dir * split).b;
    // the world goes grey
    float grey = luma(scene);
    scene = mix(scene, vec3(grey), clamp(low * slot(S, 2), 0.0, 1.0));
    // the red throb at the edges, veined with noise
    float edge = length(c * aspect / vec2(aspect.x * 0.5, 0.5));
    float veins = fbm2(vec2(atan(c.y, c.x) * 4.0, edge * 3.0 - W_time * 0.2));
    float reach = low * (0.35 + 0.65 * beat);
    float vignette = smoothstep(1.25 - reach * 0.7, 1.25 - reach * 0.7 + 0.45, edge + veins * 0.25);
    vec3 red = slotColor(S, 3);
    scene = mix(scene, scene * 0.35 + red * 0.45, vignette * (0.55 + 0.45 * beat));
    fragColor = vec4(scene, 1.0);
}
