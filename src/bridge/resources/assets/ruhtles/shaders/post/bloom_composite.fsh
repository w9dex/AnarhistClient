#version 330
#extension GL_ARB_separate_shader_objects : require

// The bloom laid over the picture: the close glow and the wide glow added to the scene, then a gentle tone curve
// that rolls the brightest parts off instead of clipping them to flat white, so lit areas keep their color.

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
    vec4 p = texelFetch(ParamsSampler, ivec2(0, 0), 0);
    float intensity = p.r * 2.5;
    vec3 scene = texture(SceneSampler, texCoord).rgb;
    vec3 near = texture(NearSampler, texCoord).rgb;
    vec3 far = texture(FarSampler, texCoord).rgb;
    vec3 bloom = (near * 0.55 + far * 0.75) * intensity;
    vec3 color = scene + bloom;
    // only what goes above 1 is compressed, the rest of the picture is left as it was
    vec3 over = max(color - 0.8, 0.0);
    color = min(color, 0.8) + over / (1.0 + over * 1.25);
    fragColor = vec4(color, 1.0);
}
