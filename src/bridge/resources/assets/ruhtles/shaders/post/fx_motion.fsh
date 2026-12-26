#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// Motion blur from how each pixel moved since the last frame: the pixel is put back into the world and projected
// with the camera of the last frame, the blur runs along that line only. Turning and flying fast smear the picture
// in the right direction, close things more than far ones when you move; standing still nothing blurs, and the hand
// stays sharp.
// Slot 7: strength, more blur at speed.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 7;
const int SAMPLES = 12;

void main() {
    worldSetup();
    float depth = depthAt(texCoord);
    vec3 scene = texture(InSampler, texCoord).rgb;
    if (W_fixedSky && isSky(depth)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 p = isSky(depth) ? viewDir(texCoord) * 4000.0 : toWorld(texCoord, depth);
    if (length(p) < 0.8) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    // where this point was on the screen last frame
    vec4 clip = W_previous * vec4(p + W_moved, 1.0);
    if (clip.w <= 0.01) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec2 before = clip.xy / clip.w * 0.5 + 0.5;
    float boost = 1.0 + slot(S, 1) * smoothstep(8.0, 40.0, W_speed);
    vec2 velocity = (texCoord - before) * slot(S, 0) * boost;
    float len = length(velocity);
    float most = 0.06;
    if (len > most) velocity *= most / len;
    if (len < 0.0008) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 sum = scene;
    float total = 1.0;
    float jitter = pixelNoise(gl_FragCoord.xy) - 0.5;
    for (int i = 0; i < SAMPLES; i++) {
        float t = (float(i) + jitter) / float(SAMPLES) - 0.5;
        vec2 uv = texCoord - velocity * t;
        if (!onScreen(uv)) continue;
        // the hand does not smear into the world
        float d = depthAt(uv);
        if (W_fixedSky && isSky(d)) continue;
        if (!isSky(d) && length(toWorld(uv, d)) < 0.8) continue;
        sum += texture(InSampler, uv).rgb;
        total += 1.0;
    }
    fragColor = vec4(sum / total, 1.0);
}
