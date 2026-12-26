#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// Ink of pain: when you are hurt, dark red ink runs in from the edges of the screen, from the side the hit came from
// most, in branching streaks that bend the picture under them, then soaks away. At low health it beats slowly.
// Slot 8: amount, time since the hit, direction on the screen, color, low health, distortion.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 8;

void main() {
    worldSetup();
    float amount = slot(S, 0);
    float low = slot(S, 7);
    vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
    vec2 c = (texCoord - 0.5) * aspect;
    float since = slot(S, 1);
    vec2 from = vec2(slot(S, 2), slot(S, 3));
    // the edge: 0 in the middle, 1 at the corners, more toward the side of the hit
    float edge = length(c / vec2(aspect.x * 0.5, 0.5));
    float side = length(from) > 0.01 ? max(dot(normalize(c), normalize(from)), 0.0) : 0.0;
    float t = W_time;
    // streaks of ink: noise stretched outward from the middle
    float angle = atan(c.y, c.x);
    float streaks = fbm2(vec2(angle * 3.0, length(c) * 2.0 - since * 0.6) + 3.0);
    float blots = fbm2(c * 5.0 + vec2(since * 0.2, 0.0));
    float pulse = low * (0.55 + 0.45 * sin(t * 4.0));
    float reach = amount * (0.55 + side * 0.45) + pulse * 0.45;
    float ink = smoothstep(1.15 - reach * 0.75, 1.15 - reach * 0.75 + 0.25, edge + streaks * 0.45 + blots * 0.2);
    ink *= clamp(reach * 1.6, 0.0, 1.0);
    // the ink bends what is under it
    vec2 bend = vec2(fbm2(c * 4.0 + t * 0.4), fbm2(c * 4.0 - t * 0.4 + 7.0)) - 0.5;
    vec2 uv = texCoord + bend * ink * slot(S, 8) * 0.03;
    vec3 scene = texture(InSampler, uv).rgb;
    vec3 color = slotColor(S, 4);
    // the ink is darker in its thick parts and glows a little at its edge
    float thick = smoothstep(0.2, 1.0, ink);
    vec3 inked = mix(scene, scene * color * 0.6 + color * 0.08, thick * 0.85);
    float rim = ink * (1.0 - thick) * 1.5;
    inked += color * rim * 0.25;
    fragColor = vec4(inked, 1.0);
}
