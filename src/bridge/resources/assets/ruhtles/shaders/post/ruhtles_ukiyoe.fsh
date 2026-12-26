#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D OrigSampler;
uniform sampler2D DepthSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 OrigSize;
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

const int INKS = 10;
const vec3 PALETTE[INKS] = vec3[](
    vec3(0.10, 0.11, 0.13),   // sumi black
    vec3(0.12, 0.23, 0.37),   // indigo
    vec3(0.18, 0.37, 0.56),   // prussian blue
    vec3(0.56, 0.72, 0.85),   // pale sky
    vec3(0.95, 0.90, 0.81),   // cream paper
    vec3(0.85, 0.64, 0.29),   // ochre
    vec3(0.78, 0.27, 0.18),   // vermilion
    vec3(0.49, 0.60, 0.42),   // sage green
    vec3(0.30, 0.40, 0.25),   // pine green
    vec3(0.91, 0.65, 0.65)    // cherry pink
);

vec3 inks(vec3 c) {
    // the two closest inks, blended a little so gradients stay smooth like bokashi printing
    float best = 1.0e9;
    float second = 1.0e9;
    vec3 a = c;
    vec3 b = c;
    for (int i = 0; i < INKS; i++) {
        vec3 d = (c - PALETTE[i]) * vec3(0.9, 1.2, 0.8);
        float dd = dot(d, d);
        if (dd < best) {
            second = best;
            b = a;
            best = dd;
            a = PALETTE[i];
        } else if (dd < second) {
            second = dd;
            b = PALETTE[i];
        }
    }
    float blend = clamp(best / (best + second) * 1.6, 0.0, 0.5);
    return mix(a, b, blend);
}

void main() {
    vec2 uv = texCoord;
    vec2 pixel = uv * OutSize;
    vec3 original = texture(OrigSampler, uv).rgb;
    float depth = texture(DepthSampler, uv).r;
    float dist = linearDepth(depth);

    vec3 painted = saturateColor(texture(InSampler, uv).rgb, saturationAmount() * 1.15);
    vec3 color = mix(painted, inks(painted), 0.8);

    // the sky is the famous gradient: deep prussian blue at the top fading into paper
    if (isSky(depth)) {
        float y = clamp(uv.y, 0.0, 1.0);
        vec3 sky = mix(vec3(0.95, 0.88, 0.76), vec3(0.16, 0.33, 0.55), smoothstep(0.35, 1.0, y));
        sky = mix(sky, vec3(0.1, 0.2, 0.36), smoothstep(0.85, 1.0, y));
        color = mix(color, sky, 0.75);
    }

    // far mountains fade into blue, like the layers in a print
    float aerial = smoothstep(30.0, 160.0, dist) * fogAmount();
    if (!isSky(depth)) color = mix(color, vec3(0.45, 0.6, 0.75), aerial * 0.6);

    // carved black outlines and a woodgrain in the paper
    float edge = depthEdges(uv, 1.0 + quality() * 1.5);
    color = mix(color, vec3(0.08, 0.08, 0.1), edge * outlineAmount());
    float grain = noise(vec2(pixel.x * 0.004, pixel.y * 0.12)) * 0.5 + noise(pixel * 0.35) * 0.5;
    color *= 0.93 + 0.07 * grain;
    color *= paper(pixel);

    color = finish(color, uv);
    fragColor = vec4(mix(original, color, intensity()), 1.0);
}
