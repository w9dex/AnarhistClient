#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec3 surfacePosition;
layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = vec4(length(surfacePosition), 0.0, 0.0, 1.0);
}
