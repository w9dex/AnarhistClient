#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>
#include <minecraft:dynamictransforms.glsl>

// The HandShader styles besides the spirit glow (hand_glow.fsh), one of them picked by a define:
//   NEBULA   clouds of colored gas drifting over the arm, bright cores burning white, faint stars; covers the skin
//   PLASMA   thin electric arcs crawling along the arm and branching, flickering, added on top of the skin
//   HOLOGRAM a see through projection: tinted, scan lines climbing the screen, the skin's pixel grid lit up,
//            a bright rim and bands that tear sideways now and then
// The first color comes in the vertex color, the second color and the strength in the overlay slot (see HandShader).

uniform sampler2D Sampler0;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec3 viewNormal;
layout(location = 3) in vec3 viewPosition;
layout(location = 4) flat in ivec2 params;
layout(location = 5) in vec3 modelPosition;

layout(location = 0) out vec4 fragColor;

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
    mat2 turn = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 6; i++) {
        v += a * noise(p);
        p = turn * p * 2.02 + vec2(17.1, 9.7);
        a *= 0.5;
    }
    return v;
}

vec3 unpack565(int packed) {
    return vec3(float((packed >> 11) & 31) / 31.0, float((packed >> 5) & 63) / 63.0, float(packed & 31) / 31.0);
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
    float rim = pow(1.0 - facing, 2.4);
    // the skin's pixels as coordinates keep the pattern stuck to the arm
    vec2 uv = texCoord0 * 64.0;

#if defined(NEBULA)
    vec2 p = uv * 0.09 + vec2(seconds * 0.03, -seconds * 0.05);
    vec2 warp = vec2(fbm(p + vec2(0.0, seconds * 0.04)), fbm(p + vec2(5.2, 1.3) - seconds * 0.03));
    float gas = fbm(p * 1.4 + warp * 2.2);
    float detail = fbm(p * 4.0 - warp + seconds * 0.06);
    // two gases in the two colors, bright cores where the gas is thick burn toward white
    vec3 deep = mix(colorB * 0.35, colorA * 0.55, smoothstep(0.2, 0.7, warp.x));
    vec3 color = mix(deep, mix(colorA, colorB, smoothstep(0.3, 0.8, detail)), smoothstep(0.35, 0.75, gas));
    float core = smoothstep(0.62, 0.86, gas + detail * 0.25);
    color = mix(color, vec3(1.0), core * 0.8);
    // faint stars that twinkle
    vec2 cell = floor(uv * 2.0);
    float star = step(0.975, hash(cell)) * (0.5 + 0.5 * sin(seconds * 3.0 + hash(cell + 7.0) * 30.0));
    star *= max(0.0, 1.0 - length(fract(uv * 2.0) - 0.5) * 3.0);
    color += vec3(star);
    // light from the front so the arm keeps its shape, and a rim of the second color
    color *= 0.65 + 0.45 * facing;
    color += colorB * rim * 0.9;
    float alpha = clamp(strength * (0.82 + 0.18 * gas) + rim * 0.3, 0.0, 1.0);
    fragColor = vec4(min(color, vec3(1.0)), alpha);
#elif defined(PLASMA)
    vec2 p = uv * vec2(0.12, 0.08);
    float t = seconds;
    // arcs where the warped noise crosses its middle, two layers crawling in opposite directions
    float a = fbm(p + vec2(fbm(p * 2.0 + t * 0.35), t * 0.5));
    float b = fbm(p * 1.6 + vec2(4.0, -t * 0.7) + fbm(p * 3.0 - t * 0.4));
    float arcA = 0.012 / (abs(a - 0.5) + 0.012);
    float arcB = 0.009 / (abs(b - 0.5) + 0.009);
    arcA = pow(arcA, 1.6);
    arcB = pow(arcB, 1.6);
    // the arcs flicker like a bad contact
    float flicker = 0.75 + 0.25 * noise(vec2(t * 18.0, 3.0));
    vec3 color = colorA * arcA + colorB * arcB + vec3(1.0) * pow(max(arcA, arcB), 3.0) * 0.6;
    color += mix(colorA, colorB, 0.5) * (0.06 + rim * 0.8);
    fragColor = vec4(color * flicker * strength, 1.0);
#elif defined(HOLOGRAM)
    float t = seconds;
    vec2 screen = gl_FragCoord.xy;
    // scan lines climbing the screen, and one brighter wide band
    float lines = 0.55 + 0.45 * sin(screen.y * 1.4 - t * 12.0);
    float band = pow(0.5 + 0.5 * sin(screen.y * 0.012 - t * 2.2), 24.0);
    // the skin's pixel grid lit up faintly
    vec2 grid = abs(fract(uv) - 0.5);
    float edge = smoothstep(0.42, 0.5, max(grid.x, grid.y));
    // a band that tears and flashes now and then
    float row = floor(screen.y / 18.0);
    float tear = step(0.93, hash(vec2(row, floor(t * 8.0))));
    vec3 skin = texel.rgb * 0.35 + vec3(dot(texel.rgb, vec3(0.3, 0.59, 0.11))) * 0.4;
    vec3 tint = mix(colorA, colorB, clamp(texCoord0.y * 2.0 + 0.3 * sin(t), 0.0, 1.0));
    vec3 color = tint * (skin * 1.4 + 0.25) * lines + tint * edge * 0.6 + vec3(1.0) * (band * 0.35 + rim * rim * 0.5) + tint * rim * 1.2;
    color += vec3(tear) * tint * 0.8;
    float alpha = clamp(strength * (0.35 + 0.25 * lines + edge * 0.3 + band * 0.4 + rim * 0.8 + tear * 0.3), 0.0, 1.0);
    fragColor = vec4(min(color, vec3(1.0)), alpha);
#else
    fragColor = vec4(colorA * strength, 1.0);
#endif
}
