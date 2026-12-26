#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:sky_direction.glsl>
layout(location = 1) in vec4 vertexColor;
layout(location = 2) flat in float uTime;

layout(location = 0) out vec4 fragColor;

#define u_Time uTime
#define u_Mouse vec2(-1.0, -1.0)

float noise(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float smoothNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(noise(i + vec2(0.0, 0.0)), noise(i + vec2(1.0, 0.0)), u.x),
        mix(noise(i + vec2(0.0, 1.0)), noise(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    vec2 shift = vec2(100.0);
    for (int i = 0; i < 6; ++i) {
        v += a * smoothNoise(p);
        p = p * 2.0 + shift;
        a *= 0.5;
    }
    return v;
}

void main() {
    vec2 uv = skyPatternCoord();

    float t = u_Time * 0.1;
    vec2 p = uv * 3.0 + vec2(cos(t), sin(t)) * 0.5;

    float n = fbm(p + fbm(p + t));

    vec3 base = mix(vertexColor.rgb * 0.5, vertexColor.rgb, n);

    vec3 color = base + 0.3 * vertexColor.rgb * sin(n * 10.0 + t);

    color *= smoothstep(0.0, 1.0, n);

    float glow = 0.1 / (0.01 + length(uv) * 0.5);
    color += vertexColor.rgb * glow * 0.5;

    vec2 m = u_Mouse;
    float dist = length(uv - m);
    color += vertexColor.rgb * exp(-dist * 5.0) * 0.5;

    fragColor = vec4(color, vertexColor.a);
}
