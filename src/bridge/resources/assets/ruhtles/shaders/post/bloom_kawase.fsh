#version 330
#extension GL_ARB_separate_shader_objects : require

// One round of the Kawase blur: four bilinear taps on the diagonals at a growing offset. A few rounds give a wide,
// smooth glow for a fraction of the work of a gaussian of the same reach. The radius setting scales the offsets.

uniform sampler2D InSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 ParamsSize;
};

layout(std140) uniform BloomConfig {
    float Offset;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float radius = 0.4 + texelFetch(ParamsSampler, ivec2(0, 0), 0).b * 2.0;
    vec2 o = (Offset * radius + 0.5) / InSize;
    vec3 sum = texture(InSampler, texCoord + vec2(o.x, o.y)).rgb;
    sum += texture(InSampler, texCoord + vec2(-o.x, o.y)).rgb;
    sum += texture(InSampler, texCoord + vec2(o.x, -o.y)).rgb;
    sum += texture(InSampler, texCoord + vec2(-o.x, -o.y)).rgb;
    fragColor = vec4(sum * 0.25, 1.0);
}
