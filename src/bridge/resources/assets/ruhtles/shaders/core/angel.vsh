#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// Position: camera relative world position of the corner
// Color:    tint, alpha is the strength
// UV0:      the shape coordinate (sprites -1..1, strips x across -1..1 and y along 0..1, surfaces their own grid)
// UV1:      x the shape, y a seed
// UV2:      x seconds since the effect started x 100, y a shape parameter x 1000
// Normal:   the surface normal in world space, sprites face the camera
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 uv;
layout(location = 2) flat out ivec2 shape;
layout(location = 3) flat out vec2 timing;
layout(location = 4) out vec3 normal;
layout(location = 5) out vec3 relative;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    uv = UV0;
    shape = UV1;
    timing = vec2(float(UV2.x) / 100.0, float(UV2.y) / 1000.0);
    normal = Normal;
    relative = Position;
}
