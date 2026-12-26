#version 330
#extension GL_ARB_separate_shader_objects : require

// A gaussian blur of the outline silhouettes in one direction. The color is weighted by the coverage, so the glow
// keeps the color of each entity instead of fading to black at the edges. The reach comes from the params texture.

uniform sampler2D InSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 ParamsSize;
};

layout(std140) uniform BlurConfig {
    vec2 BlurDir;
    float Scale;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float radius = 2.0 + texelFetch(ParamsSampler, ivec2(0, 0), 0).g * 10.0;
    // 13 bilinear taps over the same reach as 25 point taps: half the texture reads, the filtering fills the gaps
    vec2 stepSize = BlurDir / InSize * radius * Scale / 6.0;
    vec3 color = vec3(0.0);
    float coverage = 0.0;
    float total = 0.0;
    for (int i = -6; i <= 6; i++) {
        float x = float(i) / 6.0;
        float w = exp(-x * x * 3.0);
        vec4 s = texture(InSampler, texCoord + stepSize * float(i));
        color += s.rgb * s.a * w;
        coverage += s.a * w;
        total += w;
    }
    vec3 average = coverage > 1e-4 ? color / coverage : vec3(0.0);
    fragColor = vec4(average, coverage / total);
}
