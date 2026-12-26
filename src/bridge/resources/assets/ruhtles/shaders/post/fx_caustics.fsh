#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// Light through moving water: on everything under the water surface (the water map knows exactly where it is) a
// network of bright lines dances, cast from the sun through the waves, fading with depth. Under water shafts of
// light hang down from the surface and sway.
// Slot 3: strength, scale, speed, shafts, color.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 3;

// the edges between cells of a moving cell pattern: thin bright lines where the waves focus the light
float cells(vec2 p, float t) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    float first = 8.0;
    float second = 8.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 o = vec2(float(x), float(y));
            vec2 h = hash22(i + o);
            vec2 point = o + 0.5 + 0.4 * sin(t + 6.2831 * h);
            float d = length(point - f);
            if (d < first) {
                second = first;
                first = d;
            } else if (d < second) {
                second = d;
            }
        }
    }
    return 1.0 - smoothstep(0.0, 0.12, second - first);
}

float caustic(vec2 p, float t) {
    // two patterns drifting apart, where both are bright the light is focused
    float a = cells(p + vec2(t * 0.11, t * 0.07), t * 0.9);
    float b = cells(p * 1.37 + vec2(-t * 0.09, t * 0.13) + 5.3, t * 1.1);
    return pow(a * 0.6 + b * 0.6, 2.2);
}

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    float depth = depthAt(texCoord);
    float strength = slot(S, 0);
    vec3 tint = slotColor(S, 4);
    float t = W_time * slot(S, 2);
    float dayLight = mix(1.0, 0.25, W_night) * (1.0 - W_rain * 0.6);
    vec3 color = scene;

    if (!isSky(depth)) {
        vec3 p = worldAt(texCoord);
        float surface = waterAt(p);
        bool under = surface > -9000.0 ? p.y < surface - 0.03 : W_underwater > 0.5;
        if (under) {
            float deep = surface > -9000.0 ? surface - p.y : 4.0;
            vec3 worldPos = p + W_camera;
            // the pattern falls along the sun, so it slides on walls
            vec3 sun = normalize(W_sun.y > 0.05 ? W_sun : vec3(0.0, 1.0, 0.0));
            vec2 at = worldPos.xz - sun.xz / max(sun.y, 0.2) * deep;
            vec2 px = 1.0 / OutSize;
            vec3 n = normalAt(texCoord, p, px);
            float up = 0.45 + 0.55 * max(n.y, 0.0);
            float c = caustic(at * slot(S, 1), t);
            float fade = exp(-deep * 0.18) * smoothstep(0.0, 0.3, deep);
            color += scene * tint * c * strength * fade * up * dayLight * 2.2 + tint * c * strength * fade * up * dayLight * 0.04;
        }
    }

    // shafts of light hanging from the surface, swaying
    if (W_underwater > 0.5 && slot(S, 3) > 0.0) {
        vec3 dir = viewDir(texCoord);
        float x = atan(dir.x, dir.z) * 6.0;
        float shaft = pow(noise2(vec2(x * 1.7 + sin(t * 0.3) * 0.8, t * 0.15)), 4.0) + pow(noise2(vec2(x * 3.1 - t * 0.2, 4.0)), 6.0) * 0.6;
        float upward = smoothstep(-0.4, 0.8, dir.y);
        float dist = isSky(depth) ? 24.0 : min(length(worldAt(texCoord)), 24.0);
        color += tint * shaft * upward * (dist / 24.0) * slot(S, 3) * dayLight * 0.5;
    }
    fragColor = vec4(color, 1.0);
}
