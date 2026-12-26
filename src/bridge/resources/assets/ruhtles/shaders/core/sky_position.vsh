#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 Corner;
layout(location = 1) in vec4 RayAndPhase;
layout(location = 2) in vec4 Tint;

layout(location = 0) out vec3 skyRay;
layout(location = 1) out vec4 vertexColor;
layout(location = 2) flat out float uTime;

void main() {
    gl_Position = vec4(Corner, 0.0, 1.0);
    skyRay = RayAndPhase.xyz;
    vertexColor = Tint;
    uTime = RayAndPhase.w;
}
