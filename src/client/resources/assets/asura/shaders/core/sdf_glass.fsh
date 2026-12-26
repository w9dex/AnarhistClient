#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 1) in vec4 vertexColor;
layout(location = 2) in vec2 localPos;
layout(location = 5) in vec2 screenUv;
layout(location = 3) flat in vec2 halfSize;
layout(location = 4) flat in vec4 radii;
layout(location = 6) flat in float glassFade;

layout(location = 0) out vec4 fragColor;

float cornerRadius(vec2 p) {
    return p.x < 0.0 ? (p.y < 0.0 ? radii.x : radii.w) : (p.y < 0.0 ? radii.y : radii.z);
}

void main() {
    float radius = cornerRadius(localPos);
    vec2 q = abs(localPos) - halfSize + radius;
    float distance = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
    float coverage = clamp(0.5 - distance / max(fwidth(distance), 1e-4), 0.0, 1.0);
    vec3 background = texture(Sampler0, screenUv).rgb;
    float noise = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    vec3 color = mix(background, vertexColor.rgb, vertexColor.a) + (noise - 0.5) / 255.0;
    fragColor = vec4(color, coverage * glassFade);
}
