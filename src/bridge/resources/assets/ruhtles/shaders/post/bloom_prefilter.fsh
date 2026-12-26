#version 330
#extension GL_ARB_separate_shader_objects : require

// The light that blooms: a soft threshold on brightness with a knee, so the bloom fades in instead of cutting on,
// taken from a small 13 tap filter that already smooths away single bright pixels (no flicker on sparkling edges).

uniform sampler2D InSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 ParamsSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec3 tap(vec2 offset) {
    return texture(InSampler, texCoord + offset / InSize).rgb;
}

// weighted against very bright single pixels, the Karis average
float karis(vec3 c) {
    return 1.0 / (1.0 + max(max(c.r, c.g), c.b));
}

void main() {
    vec4 p = texelFetch(ParamsSampler, ivec2(0, 0), 0);
    float threshold = p.g;
    float knee = max(p.a * threshold, 1e-4);

    vec3 a = tap(vec2(-2.0, -2.0)), b = tap(vec2(0.0, -2.0)), c = tap(vec2(2.0, -2.0));
    vec3 d = tap(vec2(-1.0, -1.0)), e = tap(vec2(1.0, -1.0));
    vec3 f = tap(vec2(-2.0, 0.0)), g = tap(vec2(0.0, 0.0)), h = tap(vec2(2.0, 0.0));
    vec3 i = tap(vec2(-1.0, 1.0)), j = tap(vec2(1.0, 1.0));
    vec3 k = tap(vec2(-2.0, 2.0)), l = tap(vec2(0.0, 2.0)), m = tap(vec2(2.0, 2.0));
    vec3 g0 = (d + e + i + j) * 0.25;
    vec3 g1 = (a + b + f + g) * 0.25;
    vec3 g2 = (b + c + g + h) * 0.25;
    vec3 g3 = (f + g + k + l) * 0.25;
    vec3 g4 = (g + h + l + m) * 0.25;
    float w0 = karis(g0) * 0.5, w1 = karis(g1) * 0.125, w2 = karis(g2) * 0.125, w3 = karis(g3) * 0.125, w4 = karis(g4) * 0.125;
    vec3 color = (g0 * w0 + g1 * w1 + g2 * w2 + g3 * w3 + g4 * w4) / (w0 + w1 + w2 + w3 + w4);

    // the soft knee: below the threshold minus the knee nothing, then a smooth curve, then all of it
    float brightness = max(max(color.r, color.g), color.b);
    float soft = clamp(brightness - threshold + knee, 0.0, 2.0 * knee);
    soft = soft * soft / (4.0 * knee + 1e-4);
    float contribution = max(soft, brightness - threshold) / max(brightness, 1e-4);
    fragColor = vec4(color * contribution, 1.0);
}
