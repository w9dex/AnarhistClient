#version 330
#extension GL_ARB_separate_shader_objects : require

// Dual Kawase downsample, the output is half the size of Sampler0
uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord;
layout(location = 1) flat in float offset;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 o = offset / vec2(textureSize(Sampler0, 0));

    vec4 sum = texture(Sampler0, texCoord) * 4.0;
    sum += texture(Sampler0, texCoord - o);
    sum += texture(Sampler0, texCoord + o);
    sum += texture(Sampler0, texCoord + vec2(o.x, -o.y));
    sum += texture(Sampler0, texCoord - vec2(o.x, -o.y));

    fragColor = vec4((sum / 8.0).rgb, 1.0);
}
