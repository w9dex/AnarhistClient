#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 TexCoord;
layout(location = 1) in vec3 color;
layout(location = 2) in vec3 color2;
layout(location = 3) in float time;
layout(location = 4) in float speed;
layout(location = 5) in float scale;
layout(location = 6) in float outline;
layout(location = 7) in float glow;
layout(location = 8) in float fill;
layout(location = 9) in float alpha;
const float outlineOnly = 0.0;
layout(location = 0) out vec4 OutColor;

// край грани по UV (вместо выборки из белой текстуры)
float faceEdge(vec2 uv, float s) {
    float d = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    return 1.0 - smoothstep(0.0, max(s, 0.1) * 0.05, d);
}

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 345.45));
    p += dot(p, p + 34.345);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);

    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float value = 0.0;
    float amp = 0.55;
    for (int i = 0; i < 5; i++) {
        value += noise(p) * amp;
        p = p * 2.02 + vec2(8.1, 4.7);
        amp *= 0.5;
    }
    return value;
}

void main() {
    vec2 uv = TexCoord;
    float mask = 1.0;
    if (mask <= 0.0) discard;

    float e = faceEdge(uv, outline);
    float edgeBand = smoothstep(0.02, 0.38, e);
    if (outlineOnly > 0.5) {
        float edgeAlpha = clamp(edgeBand * alpha, 0.0, 1.0) * mask;
        if (edgeAlpha <= 0.001) discard;
        OutColor = vec4(mix(color, color2, 0.7), edgeAlpha);
        return;
    }

    vec2 p = (uv - 0.5) * mix(6.0, 16.0, clamp(scale / 3.0, 0.0, 1.0));
    float t = time * max(speed, 0.001);
    float ang = atan(p.y, p.x + 1e-6) + t * 0.35;
    float rad = length(p);

    vec2 warp = vec2(
        fbm(p * 0.85 + vec2(t * 0.25, -t * 0.17)),
        fbm(p * 0.72 - vec2(t * 0.19, t * 0.23))
    );
    vec2 q = p + (warp - 0.5) * 1.7;

    float rings = 1.0 - abs(sin(rad * 2.8 - t * 1.2 + fbm(q * 0.85) * 3.2));
    rings = pow(clamp(rings, 0.0, 1.0), 4.5);

    float cards = 1.0 - abs(sin((ang * 3.0 + rad * 0.8) * 2.2 + t * 0.8));
    cards = pow(clamp(cards, 0.0, 1.0), 6.0);

    float grain = fbm(q * 2.2 + vec2(t * 0.35, -t * 0.28));
    float pulse = smoothstep(0.08, 0.95, rings + cards * 0.85 + grain * 0.35);

    vec3 base = mix(color, color2, clamp(0.25 + cards * 0.6 + grain * 0.2, 0.0, 1.0));
    vec3 highlight = mix(color2, vec3(1.0, 0.95, 0.75), clamp(rings * 0.85 + pulse * 0.25, 0.0, 1.0));
    float innerMask = clamp(mask - edgeBand * 0.6, 0.0, 1.0);
    float fillStrength = fill * innerMask * (0.22 + pulse * 0.92);
    float glowStrength = edgeBand * (0.34 + glow * 0.14);

    vec3 rgb = base * fillStrength + highlight * glowStrength;
    float outAlpha = clamp(alpha * (fillStrength * 0.96 + edgeBand * 0.42) * mask, 0.0, 1.0);
    if (outAlpha <= 0.001) discard;

    OutColor = vec4(rgb, outAlpha);
}
