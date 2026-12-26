#version 330
#extension GL_ARB_separate_shader_objects : require

// Dual Kawase upsample, the output is twice the size of Sampler0
uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord;
layout(location = 1) flat in float offset;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 o = 0.5 * offset / vec2(textureSize(Sampler0, 0));

    vec4 sum = texture(Sampler0, texCoord + vec2(-o.x * 2.0, 0.0));
    sum += texture(Sampler0, texCoord + vec2(-o.x, o.y)) * 2.0;
    sum += texture(Sampler0, texCoord + vec2(0.0, o.y * 2.0));
    sum += texture(Sampler0, texCoord + vec2(o.x, o.y)) * 2.0;
    sum += texture(Sampler0, texCoord + vec2(o.x * 2.0, 0.0));
    sum += texture(Sampler0, texCoord + vec2(o.x, -o.y)) * 2.0;
    sum += texture(Sampler0, texCoord + vec2(0.0, -o.y * 2.0));
    sum += texture(Sampler0, texCoord + vec2(-o.x, -o.y)) * 2.0;

    fragColor = vec4((sum / 12.0).rgb, 1.0);
}
