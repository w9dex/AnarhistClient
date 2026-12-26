#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec2 light;
layout(location = 3) in vec2 surface;
layout(location = 4) in vec3 surfaceNormal;
layout(location = 5) in vec3 toEye;
layout(location = 6) flat in vec3 sun;
layout(location = 7) in float trodden;
layout(location = 8) flat in float snowCoverage;

layout(location = 0) out vec4 fragColor;

const vec3 ALBEDO = vec3(0.93, 0.95, 0.98);
const vec3 SKY = vec3(0.50, 0.64, 0.88);
const vec3 SHADE = vec3(0.30, 0.45, 0.75);
const vec3 TORCH = vec3(1.0, 0.78, 0.55);

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

vec2 gradient(vec2 cell) {
    float angle = hash(cell) * 6.2831853;
    return vec2(cos(angle), sin(angle));
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = dot(gradient(i), f);
    float b = dot(gradient(i + vec2(1.0, 0.0)), f - vec2(1.0, 0.0));
    float c = dot(gradient(i + vec2(0.0, 1.0)), f - vec2(0.0, 1.0));
    float d = dot(gradient(i + vec2(1.0, 1.0)), f - vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float mottle(vec2 p) {
    vec2 q = vec2(p.x * 0.8 + p.y * 0.6, p.y * 0.8 - p.x * 0.6);
    return noise(q * 0.9) * 0.6 + noise(q * 2.7 + 13.1) * 0.4;
}

void main() {
    if (snowCoverage < 0.999) {
        float thaw = clamp(0.5 + mottle(surface * 0.88) * 1.18, 0.025, 0.975);
        float mask = smoothstep(thaw - 0.09, thaw + 0.09, snowCoverage);
        if (hash(floor(surface * 94.0)) >= mask) discard;
    }
    vec3 view = normalize(toEye);
    float eyeDistance = length(toEye);
    float detail = 1.0 - smoothstep(12.0, 40.0, eyeDistance);
    vec3 n = normalize(surfaceNormal);

    vec3 sunDir = normalize(sun);
    float day = smoothstep(-0.08, 0.2, sunDir.y);
    vec3 lightDir = sunDir.y > -0.05 ? sunDir : normalize(vec3(-sunDir.xy, sunDir.z));
    float lightUp = max(lightDir.y, 0.0);
    vec3 sunColor = mix(vec3(1.0, 0.66, 0.42), vec3(1.0, 0.97, 0.92), smoothstep(0.0, 0.4, lightUp));
    vec3 lightColor = mix(vec3(0.32, 0.40, 0.62) * 0.35, sunColor, day);

    float sky = light.x * light.x;
    float torch = light.y * light.y * light.y;
    float facing = dot(n, lightDir);
    float wrap = clamp((facing + 0.3) / 1.3, 0.0, 1.0);
    float shade = 1.0 - wrap;
    float hemisphere = 0.72 + 0.28 * n.y;
    float hollow = 1.0 - trodden * 0.22;

    vec3 ambient = mix(vec3(0.08, 0.11, 0.19), SKY * 0.62, day) * hemisphere;
    vec3 direct = lightColor * wrap * mix(0.25, 0.78, day) * smoothstep(-0.02, 0.12, lightUp + 0.1);
    vec3 albedo = ALBEDO * (1.0 + mottle(surface) * 0.06);
    vec3 color = albedo * (direct + ambient) * sky * hollow;
    color += SHADE * shade * 0.16 * sky * day * (0.6 + trodden * 0.8);
    color += ALBEDO * TORCH * torch * 0.95;

    float fresnel = pow(1.0 - max(dot(n, view), 0.0), 5.0);
    color += SKY * fresnel * 0.18 * sky * day;

    vec2 grain = floor(surface * 46.0);
    vec3 glance = floor(view * 14.0 + reflect(-lightDir, n) * 9.0);
    float glint = hash(grain + glance.xz * 7.13 + glance.y * 3.71);
    float sparkle = smoothstep(0.9965, 0.9995, glint) * detail * sky * smoothstep(0.0, 0.25, lightUp) * day;
    color += vec3(1.0, 0.98, 0.95) * sparkle * 1.6;

    color = min(color, vec3(1.0));
    fragColor = apply_fog(vec4(color, 1.0), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
