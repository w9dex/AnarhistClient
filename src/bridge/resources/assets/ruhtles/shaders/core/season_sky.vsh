#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec4 ClipPosition;
layout(location = 1) in vec3 Direction;
layout(location = 0) out vec3 worldRay;

void main() {
    gl_Position = vec4(ClipPosition.xy, 0.0, ClipPosition.w);
    worldRay = Direction;
}
