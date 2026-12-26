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

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const float MASK_CODE_FIRST = 8.0;
const float MASK_CODE_LAST = 31.0;

vec3 petal(ivec2 pixel) {
    pixel = clamp(pixel, ivec2(0), ivec2(InSize) - 1);
    if (texelFetch(DepthSampler, pixel, 0).r <= 1.0e-7) return vec3(0.0);
    vec4 color = texelFetch(InSampler, pixel, 0);
    float code = round(color.a * 255.0);
    if (code < MASK_CODE_FIRST || code > MASK_CODE_LAST) return vec3(0.0);
    float glow = (code - MASK_CODE_FIRST) / (MASK_CODE_LAST - MASK_CODE_FIRST);
    float luma = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 vivid = clamp(mix(vec3(luma), color.rgb, 1.5), 0.0, 1.0);
    return vivid * glow;
}

void main() {
    ivec2 center = ivec2(texCoord * InSize);
    vec3 sum = petal(center) * 0.4;
    sum += petal(center + ivec2(1, 0)) * 0.15;
    sum += petal(center + ivec2(-1, 0)) * 0.15;
    sum += petal(center + ivec2(0, 1)) * 0.15;
    sum += petal(center + ivec2(0, -1)) * 0.15;
    fragColor = vec4(sum, 1.0);
}
