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

layout(location = 0) out vec2 TexCoord;
layout(location = 1) out vec3 color;
layout(location = 2) out vec3 color2;
layout(location = 3) out float time;
layout(location = 4) out float speed;
layout(location = 5) out float scale;
layout(location = 6) out float outline;
layout(location = 7) out float glow;
layout(location = 8) out float fill;
layout(location = 9) out float alpha;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    TexCoord = UV0;
    color = Color.rgb;
    color2 = min(Color.rgb * 1.8, vec3(1.0));
    alpha = Color.a;
    fill = float(UV1.x) / 1000.0;
    glow = float(UV1.y) / 1000.0;
    time = float(UV2.x) / 100.0;
    scale = float(UV2.y) / 1000.0;
    outline = Normal.x * 5.0;
    speed = Normal.y * 5.0;
}
