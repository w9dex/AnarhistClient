#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 viewNormal;
layout(location = 3) in vec3 viewPosition;
layout(location = 4) in vec3 worldPosition;
layout(location = 5) in vec3 worldNormal;

layout(location = 0) out vec4 fragColor;

// Chams for entity models. The vertex color is the chams color, its alpha the opacity.
//   SPIRIT:   a ghostly body, nearly clear in the middle with a deep glowing rim and slow waves of light rising
//   FLAT:     one solid color with a soft rim so the shape still reads
//   TEXTURED: the skin itself, washed in the color
//   GLASS:    tinted glass: clear in the middle and thick at the edges (fresnel), the sky reflected in it, sharp
//             highlights and a long streak of light, a rainbow sheen at grazing angles, the skin bent through it

// the sky around, for the reflections: bright above, a warm band at the horizon, dark ground, a sun
vec3 environment(vec3 r, vec3 tint) {
    float up = r.y;
    vec3 sky = mix(vec3(0.55, 0.68, 0.9), vec3(0.95, 0.97, 1.0), smoothstep(0.0, 0.9, up));
    vec3 horizon = vec3(1.0, 0.86, 0.72);
    vec3 ground = mix(tint * 0.15, vec3(0.06, 0.06, 0.08), 0.6);
    vec3 env = up > 0.0 ? mix(horizon, sky, smoothstep(0.0, 0.25, up)) : mix(horizon * 0.6, ground, smoothstep(0.0, 0.2, -up));
    vec3 sun = normalize(vec3(0.4, 0.75, 0.35));
    env += vec3(1.0, 0.95, 0.85) * pow(max(dot(r, sun), 0.0), 220.0) * 6.0;
    return env;
}

vec3 hueShift(float t) {
    return 0.5 + 0.5 * cos(6.28318 * (t + vec3(0.0, 0.33, 0.67)));
}

void main() {
    vec4 texel = texture(Sampler0, texCoord0);
    if (texel.a < 0.1) discard;

    vec3 n = normalize(viewNormal);
    vec3 v = normalize(-viewPosition);
    float facing = abs(dot(n, v));
    float rim = pow(1.0 - facing, 2.2);
    float seconds = GameTime * 1200.0;
    vec3 color = vertexColor.rgb;
    float alpha = vertexColor.a;

#if defined(SPIRIT)
    // light rising through the body in soft bands
    float wave = 0.5 + 0.5 * sin(texCoord0.y * 55.0 - seconds * 2.2 + texCoord0.x * 12.0);
    wave = pow(wave, 6.0);
    float body = 0.18 + 0.82 * rim + 0.35 * wave;
    vec3 hot = mix(color, vec3(1.0), 0.35 * rim * rim);
    fragColor = vec4(hot, clamp(alpha * body, 0.0, 1.0));
#elif defined(GLASS)
    vec3 wn = normalize(worldNormal);
    vec3 wv = normalize(-worldPosition);
    float cosine = clamp(dot(wn, wv), 0.0, 1.0);
    // schlick fresnel of glass: little reflection looking straight in, a mirror at the edges
    float fresnel = 0.04 + 0.96 * pow(1.0 - cosine, 5.0);
    vec3 r = reflect(-wv, wn);
    vec3 reflection = environment(r, color);

    // the skin seen through the glass, bent by the surface and washed in the tint
    vec2 bent = texCoord0 + wn.xz * 0.004 * (1.0 - cosine);
    vec3 inside = texture(Sampler0, bent).rgb;
    float lum = dot(inside, vec3(0.299, 0.587, 0.114));
    vec3 body = color * (0.35 + lum * 0.55);

    // highlights: a sharp key light, a soft fill from below and a long streak running over the body
    vec3 key = normalize(vec3(0.35, 0.8, 0.45));
    vec3 halfway = normalize(key + wv);
    float spec = pow(max(dot(wn, halfway), 0.0), 160.0) * 2.2 + pow(max(dot(wn, halfway), 0.0), 24.0) * 0.18;
    float streak = pow(0.5 + 0.5 * sin((worldPosition.y + worldPosition.x * 0.4) * 9.0 - seconds * 0.8), 40.0) * (1.0 - cosine) * 0.6;
    // thin film: a faint rainbow at grazing angles
    vec3 sheen = hueShift(cosine * 1.6 + seconds * 0.05) * pow(1.0 - cosine, 2.0) * 0.35;
    // the edge of the glass is thick and bright
    float edge = pow(1.0 - cosine, 6.0);

    vec3 glass = body * (1.0 - fresnel) * 0.6 + reflection * fresnel + sheen + vec3(spec + streak) + mix(color, vec3(1.0), 0.6) * edge * 0.8;
    float clear = 0.18 + 0.75 * fresnel + edge * 0.4;
    float shine = clamp(spec + streak + dot(sheen, vec3(0.33)), 0.0, 1.0);
    fragColor = vec4(glass, clamp(alpha * max(clear, shine), 0.0, 1.0));
#elif defined(FLAT)
    vec3 shaded = color * (0.75 + 0.25 * facing) + rim * 0.25 * mix(color, vec3(1.0), 0.5);
    fragColor = vec4(shaded, alpha);
#else
    float lum = dot(texel.rgb, vec3(0.299, 0.587, 0.114));
    vec3 washed = mix(texel.rgb, color * (0.45 + lum * 1.1), 0.65) + rim * color * 0.6;
    fragColor = vec4(washed, alpha);
#endif
}
