#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;
layout(location = 2) out vec3 viewNormal;
layout(location = 3) out vec3 viewPosition;
layout(location = 4) out vec3 worldPosition;
layout(location = 5) out vec3 worldNormal;

void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    vertexColor = Color;
    texCoord0 = UV0;
    // positions and normals in the same space, the camera at the origin
    viewPosition = view.xyz;
    viewNormal = mat3(ModelViewMat) * Normal;
    // the model is laid out around the camera without its turn, so these are world directions
    worldPosition = Position;
    worldNormal = Normal;
}
