#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 1) in vec4 vertexColor;
layout(location = 2) in vec2 localPos;
layout(location = 3) flat in vec2 halfSize;
layout(location = 4) flat in vec4 radii;

layout(location = 0) out vec4 fragColor;

const float PADDING = 12.0;

void main() {
    float radius = localPos.x < 0.0 ? (localPos.y < 0.0 ? radii.x : radii.w) : (localPos.y < 0.0 ? radii.y : radii.z);
    vec2 q = abs(localPos) - halfSize + radius;
    float distance = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
    float a = 1.0 - clamp(distance / PADDING, 0.0, 1.0);
    fragColor = vec4(vertexColor.rgb, vertexColor.a * a * a * a);
}
