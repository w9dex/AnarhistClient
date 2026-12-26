#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D SceneSampler;
uniform sampler2D NearSampler;
uniform sampler2D FarSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 SceneSize;
    vec2 NearSize;
    vec2 FarSize;
    vec2 ParamsSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float strength = texelFetch(ParamsSampler, ivec2(0, 0), 0).r * 2.0;
    vec3 scene = texture(SceneSampler, texCoord).rgb;
    vec3 near = texture(NearSampler, texCoord).rgb;
    vec3 far = texture(FarSampler, texCoord).rgb;
    vec3 color = scene + (near * 1.4 + far * 1.8) * strength;
    vec3 over = max(color - 0.8, 0.0);
    color = min(color, 0.8) + over / (1.0 + over * 1.25);
    fragColor = vec4(color, 1.0);
}
