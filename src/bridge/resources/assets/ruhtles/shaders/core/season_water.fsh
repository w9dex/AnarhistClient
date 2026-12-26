#version 330
#extension GL_ARB_separate_shader_objects : require

#define RUHTLES_WORLD_CORE
#include <ruhtles:world.glsl>
#include <ruhtles:season_sky.glsl>
#include <ruhtles:season_water_surface.glsl>

layout(location = 0) in vec3 surfacePosition;
layout(location = 1) flat in vec3 material;
layout(location = 2) in float waveCrest;
layout(location = 0) out vec4 fragColor;

float periodicWaterNoise(vec2 p, float period) {
    vec2 cell = floor(p);
    vec2 gradient = fract(p);
    vec2 smoothWeight = gradient * gradient * (3.0 - 2.0 * gradient);
    float a = hash12(mod(cell, period));
    float b = hash12(mod(cell + vec2(1.0, 0.0), period));
    float c = hash12(mod(cell + vec2(0.0, 1.0), period));
    float d = hash12(mod(cell + vec2(1.0), period));
    return mix(mix(a, b, smoothWeight.x), mix(c, d, smoothWeight.x), smoothWeight.y);
}

float rippleLines(vec2 p, float clock) {
    vec2 scale = vec2(219.0, 173.0) * (6.2831853 / 512.0);
    vec2 phase = vec2(p.x * scale.x - clock * 2.60, p.y * scale.y + clock * 1.85);
    float shape = abs(sin(phase.x + 0.78 * sin(phase.y)) * sin(phase.y + 0.72 * cos(phase.x)));
    float footprint = max(length(dFdx(phase)), length(dFdy(phase)));
    float line = 1.0 - smoothstep(0.035, 0.13 + min(footprint * 0.20, 0.24), shape);
    return line * (1.0 - smoothstep(0.35, 1.65, footprint));
}

void main() {
    worldSetup();
    seasonSetup();
    int style = int(wf(126));
    float distance = length(surfacePosition);
    vec3 view = surfacePosition / max(distance, 0.001);
    vec3 absolutePosition = surfacePosition + W_camera;
    if (material.r < 0.5) {
        vec3 face = normalize(cross(dFdx(surfacePosition), dFdy(surfacePosition)));
        float across = abs(face.x) > abs(face.z) ? absolutePosition.z : absolutePosition.x;
        vec2 flow = vec2(across, absolutePosition.y * 0.82);
        float streak = rippleLines(flow, seasonTime * 1.7);
        float veil = periodicWaterNoise(vec2(across * 2.0, flow.y + seasonTime * 0.8), 1024.0);
        vec3 color = mix(vec3(0.06, 0.26, 0.37), vec3(0.40, 0.65, 0.76), streak * (0.32 + 0.42 * veil));
        color *= mix(0.55, 1.0, smoothstep(-0.14, 0.25, W_sun.y));
        float fog = smoothstep(W_distance * 0.65, max(1.0, W_distance), distance);
        fragColor = vec4(mix(color, W_fog, fog), (0.61 + 0.23 * streak) * (1.0 - fog));
        return;
    }
    vec3 normal = seasonWaterNormal(surfacePosition, distance, style);
    vec3 reflectedRay = reflect(view, normal);
    reflectedRay = normalize(vec3(reflectedRay.x, max(reflectedRay.y, 0.004), reflectedRay.z));
    vec3 reflected = skyColor(reflectedRay, style, true);
    vec3 tint = seasonColor(vec3(0.05, 0.31, 0.40), vec3(0.02, 0.33, 0.46),
        vec3(0.11, 0.26, 0.28), vec3(0.10, 0.30, 0.42), vec3(0.05, 0.27, 0.38));
    tint *= mix(0.34, 1.0, smoothstep(-0.20, 0.25, W_sun.y));
    float fresnel = seasonWaterFresnel(normal, view, style);
    float highlight = pow(max(dot(reflectedRay, W_sun), 0.0), 145.0)
        * smoothstep(-0.01, 0.07, W_sun.y) * (1.0 - overcast * 0.91);
    vec2 world = absolutePosition.xz;
    vec2 flow = vec2(seasonTime * 0.17, -seasonTime * 0.095);
    vec2 flowing = world * (801.0 / 512.0);
    float distort = periodicWaterNoise(world * (384.0 / 512.0) + flow * 0.6 + vec2(13.0, 6.0), 384.0);
    float folds = periodicWaterNoise(flowing + flow + vec2(4.2 * distort, 2.4 * distort), 801.0);
    float pixelSpan = max(length(dFdx(flowing)), length(dFdy(flowing)));
    float detail = 1.0 - smoothstep(0.12, 0.64, pixelSpan);
    vec2 ripplePosition = world + vec2(0.29, -0.36) * distort;
    vec2 current = (material.gb * 255.0 - 128.0) / 127.0;
    float shimmer;
    if (dot(current, current) > 0.001) {
        float cycle = fract(seasonTime * 0.42);
        float staggered = fract(cycle + 0.5);
        float first = rippleLines(ripplePosition - current * cycle * 2.7, seasonTime);
        float second = rippleLines(ripplePosition - current * staggered * 2.7, seasonTime);
        shimmer = mix(second, first, 1.0 - abs(2.0 * cycle - 1.0));
    } else {
        shimmer = rippleLines(ripplePosition, seasonTime);
    }
    shimmer *= smoothstep(0.36, 0.74, folds);
    float facing = clamp(dot(normal, -view), 0.0, 1.0);
    vec2 phase = waterPhase(world);
    float crest = sin(phase.x + 0.42 * sin(phase.y));
    float swell = smoothstep(0.42, 1.0, crest) * (0.62 + 0.38 * sin(phase.y + 0.6));
    float lift = clamp(waveCrest * 0.5 + 0.5, 0.0, 1.0);
    float daylight = smoothstep(-0.08, 0.25, W_sun.y);
    vec3 deep = tint * vec3(0.55, 0.78, 0.86);
    vec3 body = mix(deep, tint * 1.15, lift) * (0.78 + 0.24 * distort);
    body *= 0.94 + 0.14 * swell + 0.07 * crest;
    vec2 sunFlat = normalize(W_sun.xz + vec2(1.0e-4));
    vec2 viewFlat = normalize(view.xz + vec2(1.0e-4));
    float through = pow(max(dot(viewFlat, sunFlat), 0.0), 3.0) * smoothstep(0.35, 0.95, lift) * (1.0 - facing * 0.6);
    body += vec3(0.08, 0.42, 0.40) * through * daylight * (0.55 + 0.45 * (1.0 - overcast));
    vec3 color = mix(body, reflected, fresnel) + vec3(1.0, 0.68, 0.30) * highlight * 0.50;
    float whitecap = smoothstep(0.62, 0.92, lift) * smoothstep(0.42, 0.78, folds) * clamp(storm * 0.9 + precipitation * 0.35 + 0.08, 0.0, 1.0);
    color = mix(color, vec3(0.88, 0.94, 0.96) * mix(0.45, 1.0, daylight), whitecap * detail * 0.75);
    color += vec3(0.53, 0.69, 0.76) * shimmer * (0.14 + 0.33 * facing) * (0.65 + 0.35 * swell);
    color += reflected * swell * detail * (0.045 + overcast * 0.038);
    float fog = smoothstep(W_distance * 0.65, max(1.0, W_distance), distance);
    color = mix(color, W_fog, fog);
    fragColor = vec4(clamp(color, 0.0, 1.0), mix(0.88, 0.98, fresnel) * (1.0 - fog));
}
