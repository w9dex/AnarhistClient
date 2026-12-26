#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    worldSetup();
    float depth = depthAt(texCoord);
    bool sky = isSky(depth);
    vec3 position = toWorld(texCoord, sky ? 0.5 : depth);
    bool water = screenWaterDistance(position, length(position), sky) > 0.0;
    fragColor = vec4(vec3(water ? 1.0 : 0.0), 1.0);
}
