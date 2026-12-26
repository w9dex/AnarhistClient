#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 1) in vec4 vertexColor;
layout(location = 2) in vec2 localPos;
layout(location = 3) flat in vec2 halfSize;
layout(location = 4) flat in vec4 radii;

layout(location = 0) out vec4 fragColor;

float cornerRadius(vec2 p) {
    return p.x < 0.0 ? (p.y < 0.0 ? radii.x : radii.w) : (p.y < 0.0 ? radii.y : radii.z);
}

void main() {
    float radius = cornerRadius(localPos);
    vec2 q = abs(localPos) - halfSize + radius;
    float distance = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
    float aa = max(fwidth(distance), 1e-4);
    float thickness = max(0.75, aa);
    float outer = clamp(0.5 - distance / aa, 0.0, 1.0);
    float inner = clamp(0.5 + (distance + thickness) / aa, 0.0, 1.0);
    fragColor = vec4(vertexColor.rgb, vertexColor.a * outer * inner);
}
