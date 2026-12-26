#version 330
#extension GL_ARB_separate_shader_objects : require

// Sampler0: the first person hand drawn alone, its alpha is the silhouette. Sampler1: 1x1, the outline color.
// Only pixels just outside the silhouette are lit, so the line hugs the shape without covering the hand.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float inside(vec2 uv) {
    return step(0.1, texture(Sampler0, uv).a);
}

void main() {
    if (inside(texCoord) > 0.5) discard;
    vec2 px = 1.0 / vec2(textureSize(Sampler0, 0));
    float edge = 0.0;
    for (int x = -2; x <= 2; x++) {
        for (int y = -2; y <= 2; y++) {
            if (x * x + y * y > 5) continue;
            edge = max(edge, inside(texCoord + vec2(x, y) * px));
        }
    }
    if (edge <= 0.0) discard;
    fragColor = texture(Sampler1, vec2(0.5));
}
