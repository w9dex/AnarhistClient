#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

const float PADDING = 12.0;
const float RADIUS_SCALE = 16.0;

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;

layout(location = 1) out vec4 vertexColor;
layout(location = 2) out vec2 localPos;
layout(location = 3) flat out vec2 halfSize;
layout(location = 4) flat out vec4 radii;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color * ColorModulator;
    localPos = UV0;
    halfSize = abs(UV0) - PADDING;
    radii = min(vec4(UV1, UV2) / RADIUS_SCALE, vec4(min(halfSize.x, halfSize.y)));
}
