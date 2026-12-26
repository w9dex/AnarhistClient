#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 viewNormal;
layout(location = 3) in vec3 viewPosition;
layout(location = 4) flat in ivec2 params;
layout(location = 5) in vec3 modelPosition;

layout(location = 0) out vec4 fragColor;

// A spirit glow laid over the arms in first person, added on top of the skin:
//   a rim of light where the arm turns away from the eye,
//   veins of energy: two layers of flowing noise that rise along the arm and cross each other,
//   a slow breathing wave that runs from the hand to the shoulder,
//   tiny sparks that flicker on the surface,
// the first color in the vertex color, the second color and the strength packed into the overlay slot.

float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec2(17.1, 9.7);
        a *= 0.5;
    }
    return v;
}

vec3 unpack565(int packed) {
    float r = float((packed >> 11) & 31) / 31.0;
    float g = float((packed >> 5) & 63) / 63.0;
    float b = float(packed & 31) / 31.0;
    return vec3(r, g, b);
}

void main() {
    vec4 texel = texture(Sampler0, texCoord0);
    if (texel.a < 0.1) discard;

    float seconds = GameTime * 1200.0;
    vec3 colorA = vertexColor.rgb;
    vec3 colorB = unpack565(params.x);
    float strength = float(params.y & 255) / 255.0;

    vec3 n = normalize(viewNormal);
    vec3 v = normalize(-viewPosition);
    float facing = clamp(abs(dot(n, v)), 0.0, 1.0);
    float rim = pow(1.0 - facing, 2.6);

    // the skin's own coordinates keep the pattern stuck to the arm as it moves
    vec2 uv = texCoord0 * vec2(64.0, 64.0);
    float flowA = fbm(vec2(uv.x * 0.35, uv.y * 0.22 + seconds * 1.6));
    float flowB = fbm(vec2(uv.x * 0.5 + 40.0, uv.y * 0.3 - seconds * 1.1));
    // thin bright veins where the two flows cross their middle value
    float veins = smoothstep(0.08, 0.0, abs(flowA - 0.5)) + 0.7 * smoothstep(0.06, 0.0, abs(flowB - 0.52));
    veins = clamp(veins, 0.0, 1.5);

    // a wave of light breathing along the arm
    float along = uv.y * 0.12;
    float wave = pow(0.5 + 0.5 * sin(along * 2.0 - seconds * 2.4), 8.0);

    // sparks that flicker in a fine grid on the surface
    vec2 cell = floor(uv * 1.5);
    float sparkSeed = hash(cell + floor(seconds * 6.0));
    float spark = step(0.965, sparkSeed) * (1.0 - length(fract(uv * 1.5) - 0.5) * 2.2);
    spark = max(spark, 0.0);

    float mixAmount = clamp(flowA * 1.3 - 0.15 + wave * 0.4, 0.0, 1.0);
    vec3 tint = mix(colorA, colorB, mixAmount);
    float light = 0.12 + rim * 1.35 + veins * 0.75 + wave * 0.35 + spark * 1.4;
    vec3 glow = tint * light + vec3(1.0) * (spark * 0.6 + rim * rim * 0.25);
    fragColor = vec4(glow * strength, 1.0);
}
