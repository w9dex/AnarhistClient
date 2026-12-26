#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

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
    float coverage = clamp(0.5 - distance / max(fwidth(distance), 1e-4), 0.0, 1.0);

    vec2 norm = clamp((localPos + halfSize) / (2.0 * halfSize), 0.0, 1.0);
    vec2 texSize = vec2(textureSize(Sampler0, 0));
    vec2 faceUv = (vec2(8.0, 8.0) + norm * 8.0) / texSize;
    vec4 face = texture(Sampler0, faceUv);
    if (texSize.y >= 63.5) {
        vec2 hatUv = (vec2(40.0, 8.0) + norm * 8.0) / texSize;
        vec4 hat = texture(Sampler0, hatUv);
        face.rgb = mix(face.rgb, hat.rgb, hat.a);
    }

    fragColor = vec4(face.rgb * vertexColor.rgb, coverage * vertexColor.a);
}
