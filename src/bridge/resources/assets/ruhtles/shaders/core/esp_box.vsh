#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in vec3 Normal;

// UV0.x: seconds, negative without the outline; UV0.y: height on the box 0..1 plus 2 x noise level (0..10)
// Normal: sides (u * 2 - 1, 1, face / 4), caps (a * 2 - 1, -1, b * 2 - 1), never normalized
layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 data;
layout(location = 2) out vec3 local;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    data = UV0;
    local = Normal;
}
