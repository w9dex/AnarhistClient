#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

const float PADDING = 1.0;
const float RADIUS_SCALE = 16.0;
const float FADE_SCALE = 10000.0;

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;

layout(location = 1) out vec4 vertexColor;
layout(location = 2) out vec2 localPos;
layout(location = 5) out vec2 screenUv;
layout(location = 3) flat out vec2 halfSize;
layout(location = 4) flat out vec4 radii;
layout(location = 6) flat out float glassFade;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    screenUv = gl_Position.xy / gl_Position.w * 0.5 + 0.5;
#ifdef FLIP_Y
    screenUv.y = 1.0 - screenUv.y;
#endif
    vertexColor = Color * ColorModulator;
    localPos = UV0;
    halfSize = abs(UV0) - PADDING;
    radii = min(vec4(UV1.x, UV1.y, UV2.x, UV1.x) / RADIUS_SCALE, vec4(min(halfSize.x, halfSize.y)));
    glassFade = clamp(float(UV2.y) / FADE_SCALE, 0.0, 1.0);
}
