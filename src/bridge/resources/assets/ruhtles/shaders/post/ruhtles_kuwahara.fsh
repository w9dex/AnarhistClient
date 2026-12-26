#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 ParamsSize;
};

#include <minecraft:globals.glsl>

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec4 P(int i) {
    return texelFetch(ParamsSampler, ivec2(i, 0), 0);
}

float intensity() { return P(0).r; }
float quality() { return P(0).g; }
float bloomAmount() { return P(0).b * 2.0; }
float grainAmount() { return P(0).a; }
float vignetteAmount() { return P(1).r; }
float outlineAmount() { return P(1).g; }
float saturationAmount() { return P(1).b * 2.0; }
float chromaticAmount() { return P(2).r; }
float fogAmount() { return P(2).g; }
float raysAmount() { return P(2).b; }

float seconds() {
    return GameTime * 1200.0;
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1.0, 0.0)), u.x), mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float value = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 5; i++) {
        value += amplitude * noise(p);
        p = p * 2.03 + vec2(17.1, 9.3);
        amplitude *= 0.5;
    }
    return value;
}

// 1 below lo, 0 above hi, smooth between: smoothstep with the edges the other way is undefined in GLSL
float fall(float lo, float hi, float x) {
    return 1.0 - smoothstep(lo, hi, x);
}

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

vec3 saturateColor(vec3 c, float amount) {
    return mix(vec3(luma(c)), c, amount);
}

// reversed depth with an infinite far plane: distance is near / depth
float linearDepth(float depth) {
    return 0.05 / max(depth, 1.0e-7);
}

bool isSky(float depth) {
    return depth <= 1.0e-7;
}

vec3 tonemap(vec3 x) {
    // ACES fitted curve, keeps bright bloom from clipping into flat white
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

// washi paper: soft fibres and a little tooth
float paper(vec2 pixel) {
    float fibres = fbm(pixel * vec2(0.012, 0.05)) * 0.6 + fbm(pixel * 0.11) * 0.4;
    return 0.92 + 0.08 * fibres;
}

// red and blue sampled a little apart, like a cheap lens
vec3 chromatic(sampler2D source, vec2 uv, float amount) {
    vec2 dir = (uv - 0.5) * amount * 0.012;
    return vec3(texture(source, uv + dir).r, texture(source, uv).g, texture(source, uv - dir).b);
}

vec3 finish(vec3 color, vec2 uv) {
    vec2 centered = (uv - 0.5) * vec2(1.0, 0.85);
    float vignette = fall(0.25, 0.95, length(centered) * 1.35);
    color *= mix(1.0, vignette, vignetteAmount());
    float grain = hash12(uv * OutSize + fract(seconds() * 3.17) * 911.0) - 0.5;
    color += grain * grainAmount() * 0.09;
    return color;
}

// edges where the depth jumps, the lines of ink, wider with quality
float depthEdges(vec2 uv, float width) {
    vec2 texel = width / OutSize;
    float c = linearDepth(texture(DepthSampler, uv).r);
    float l = linearDepth(texture(DepthSampler, uv - vec2(texel.x, 0.0)).r);
    float r = linearDepth(texture(DepthSampler, uv + vec2(texel.x, 0.0)).r);
    float d = linearDepth(texture(DepthSampler, uv - vec2(0.0, texel.y)).r);
    float u = linearDepth(texture(DepthSampler, uv + vec2(0.0, texel.y)).r);
    float edge = (abs(l - c) + abs(r - c) + abs(d - c) + abs(u - c)) / max(c, 0.05);
    return smoothstep(0.08, 0.4, edge);
}

void main() {
    // generalized kuwahara: eight sectors around the pixel, the one with the least variance wins, flat areas stay
    // flat and edges stay sharp, like layers of printed ink
    vec2 uv = texCoord;
    int radius = 2 + int(quality() * 5.0);
    vec3 mean[8];
    vec3 square[8];
    for (int s = 0; s < 8; s++) {
        mean[s] = vec3(0.0);
        square[s] = vec3(0.0);
    }
    vec3 center = texture(InSampler, uv).rgb;
    for (int r = 1; r <= radius; r++) {
        for (int s = 0; s < 8; s++) {
            for (int k = 0; k < 3; k++) {
                float angle = (float(s) + (float(k) + 0.5) / 3.0) * 0.785398;
                vec2 offset = vec2(cos(angle), sin(angle)) * float(r) / OutSize;
                vec3 c = texture(InSampler, uv + offset).rgb;
                mean[s] += c;
                square[s] += c * c;
            }
        }
    }
    float count = float(radius * 3);
    vec3 result = center;
    float best = 1.0e9;
    vec3 weighted = vec3(0.0);
    float weights = 0.0;
    for (int s = 0; s < 8; s++) {
        vec3 m = (mean[s] + center) / (count + 1.0);
        vec3 v = (square[s] + center * center) / (count + 1.0) - m * m;
        float variance = v.r + v.g + v.b;
        // soft pick: sectors with less variance count much more
        float w = 1.0 / (1.0 + pow(variance * 400.0, 4.0));
        weighted += m * w;
        weights += w;
    }
    fragColor = vec4(weighted / max(weights, 1.0e-5), 1.0);
}
