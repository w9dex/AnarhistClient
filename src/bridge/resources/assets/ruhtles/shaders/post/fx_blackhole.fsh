#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// A black hole hangs in the sky: a black core, a thin bright photon ring, a tilted disc of glowing
// matter that swirls around it, light bent around the core, and a violet fog that thickens with
// distance and spirals toward the hole.
// Slot 10: yaw, pitch, size, disc color, fog density, spin, lensing, fog color.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 10;

void main() {
    worldSetup();
    float depth = depthAt(texCoord);
    bool sky = isSky(depth);
    if (W_fixedSky) {
        fragColor = vec4(texture(InSampler, texCoord).rgb, 1.0);
        return;
    }
    float yaw = radians(slot(S, 0));
    float pitch = radians(slot(S, 1));
    float size = slot(S, 2);
    vec3 discColor = slotColor(S, 3);
    float density = slot(S, 6);
    float spin = slot(S, 7);
    float lensing = slot(S, 8);
    vec3 fogColor = slotColor(S, 9);

    if (!sky) {
        // Minecraft's reversed depth is near / view distance for its perspective projection.
        // Using it directly keeps the terrain tint independent of the sky's angular projection.
        float distanceToSurface = min(0.05 / depth, 128.0);
        float fog = 0.70 * (1.0 - exp(-distanceToSurface * density * 0.012));
        vec3 terrain = texture(InSampler, texCoord).rgb;
        fragColor = vec4(mix(terrain, fogColor * 0.35, fog), 1.0);
        return;
    }

    vec3 hole = normalize(vec3(-sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch)));
    vec3 up = abs(hole.y) > 0.95 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
    vec3 bu = normalize(cross(up, hole));
    vec3 bv = cross(hole, bu);

    vec3 lowerLeft = wv(100);
    vec3 ray = lowerLeft + texCoord.x * (wv(103) - lowerLeft) + texCoord.y * (wv(106) - lowerLeft);
    vec3 dir = normalize(ray);
    float c = clamp(dot(dir, hole), -1.0, 1.0);
    float chord = length(dir - hole);
    vec3 scene = textureLod(InSampler, texCoord, 0.0).rgb;

    // Bend the world ray near the hole and blend out at the edge of the image.
    if (lensing > 0.0) {
        float lensFade = (1.0 - smoothstep(size * 1.3, size * 4.5, chord)) * smoothstep(0.0, 0.001, chord);
        vec3 away = dir - hole * c;
        away *= inversesqrt(max(dot(away, away), 1e-8));
        float pull = size * size * 0.9 * lensing / max(chord, size * 0.2);
        float shift = min(pull, size * 1.6) * lensFade;
        vec3 tangent = away * c - hole * length(cross(dir, hole));
        vec3 bent = dir * cos(shift) + tangent * sin(shift);
        vec4 clip = W_matrix * vec4(bent * 200.0, 1.0);
        vec2 sampleUv = clip.xy / max(clip.w, 0.01) * 0.5 + 0.5;
        vec2 border = min(sampleUv, 1.0 - sampleUv);
        float edge = smoothstep(0.005, 0.035, min(border.x, border.y));
        sampleUv = clamp(sampleUv, 0.0, 1.0);
        float skySample = isSky(depthAt(sampleUv)) ? 1.0 : 0.0;
        float mixAmount = step(0.01, clip.w) * edge * lensFade * skySample;
        scene = mix(scene, textureLod(InSampler, sampleUv, 0.0).rgb, mixAmount);
    }

    vec2 q = vec2(dot(dir, bu), dot(dir, bv));
    // the fog thickens with distance and glows toward the hole, in slow spiral arms
    float toward = exp(-chord * 2.2);
    float logRadius = log(chord + 0.02);
    float phase = logRadius * 1.5 - W_time * 0.125 * spin;
    vec2 armDirection = q / max(length(q), 1e-5);
    vec2 armUv = mat2(cos(phase), -sin(phase), sin(phase), cos(phase)) * armDirection;
    float arms = fbm3(vec3(armUv * 2.0, logRadius * 2.0 - W_time * 0.1));
    vec3 tint = fogColor * (0.35 + 1.4 * toward * (0.6 + 0.8 * arms)) + discColor * toward * toward * 0.4;
    scene = mix(scene, scene * 0.3 + tint, 0.75);

    float discVisibility = 1.0 - smoothstep(0.75, 1.05, chord);
    // Limit the disc to the front of the hole with a continuous angular falloff.
    vec2 e = q / max(size, 1e-3);
    e.y /= 0.32;
    float radius = length(e);
    vec2 discDirection = e / max(radius, 1e-5);
    float discPhase = W_time * spin * 0.53 / max(radius, 0.5);
    vec2 discUv = mat2(cos(discPhase), -sin(discPhase), sin(discPhase), cos(discPhase)) * discDirection;
    float swirl = fbm3(vec3(discUv * 3.0, radius * 4.0));
    float ring = smoothstep(1.3, 1.6, radius) * (1.0 - smoothstep(2.8, 4.2, radius));
    float doppler = 1.0 + 0.7 * discDirection.x;
    vec3 glow = discColor * discVisibility * ring * (0.6 + 0.9 * swirl) * doppler * 1.6;
    float front = 1.0 - smoothstep(-0.003, 0.003, q.y);
    float clearCore = smoothstep(size * 0.96, size * 1.02, chord);
    float photonOffset = (chord - size * 1.06) / (size * 0.05);
    float photon = exp(-photonOffset * photonOffset);
    float halo = exp(-max(chord - size, 0.0) / (size * 0.9)) * 0.35 * discVisibility;
    vec3 light = discColor * (photon * 2.2 + halo) + vec3(1.0) * photon * 0.6;
    scene = (scene + light) * clearCore + glow * mix(clearCore * clearCore, 1.0, front);
    fragColor = vec4(scene, 1.0);
}
