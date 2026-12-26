#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>
#include <ruhtles:world_reflection.glsl>

// Wet world: in the rain the ground darkens and turns glossy, puddles gather in the low spots and mirror
// the world and the sky, and rain drops ring out across them.
// Slot 11: strength, always wet, puddle amount, reflection, ripples.

uniform sampler2D InSampler;
uniform sampler2D WaterSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
    vec2 WaterSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 11;
const int SKY_SAMPLES = 8;

vec3 screenSky() {
    vec3 sum = vec3(0.0);
    float found = 0.0;
    for (int i = 0; i < SKY_SAMPLES; i++) {
        vec2 uv = vec2((float(i) + 0.5) / float(SKY_SAMPLES), 0.93);
        if (isSky(depthAt(uv))) {
            sum += textureLod(InSampler, uv, 0.0).rgb;
            found += 1.0;
        }
    }
    if (found > 0.0) return sum / found;
    return mix(W_fog, W_sky, 0.5) * mix(1.0, 0.25, W_night) * mix(1.0, 0.5, W_rain);
}

vec3 reflectedSky(vec3 direction) {
    vec4 q = project(direction * 2000.0);
    if (q.w > 0.0 && onScreen(q.xy) && isSky(depthAt(q.xy))) {
        vec2 edge = min(q.xy, 1.0 - q.xy);
        float weight = smoothstep(0.0, 0.12, min(edge.x, edge.y));
        vec3 visible = textureLod(InSampler, q.xy, 0.0).rgb;
        if (weight >= 1.0) return visible;
        return mix(screenSky(), visible, weight);
    }
    return screenSky();
}

// rings from rain drops: each cell of the ground gets a drop at its own moment
vec2 ripples(vec2 xz) {
    vec2 cell = floor(xz / 0.7);
    vec2 bend = vec2(0.0);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 c = cell + vec2(x, y);
            vec2 h = hash22(c);
            vec2 centre = (c + h) * 0.7;
            float t = fract(W_time * 0.9 + hash12(c + 3.7));
            vec2 d = xz - centre;
            float r = length(d);
            float wave = sin((r - t * 0.55) * 40.0) * exp(-abs(r - t * 0.55) * 18.0) * (1.0 - t);
            bend += normalize(d + 1e-4) * wave;
        }
    }
    return bend;
}

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    float depth = depthAt(texCoord);
    float wet = slot(S, 0) * max(W_rain, slot(S, 1)) * (1.0 - W_underwater);
    if (isSky(depth) || wet < 0.01 || textureLod(WaterSampler, texCoord, 0.0).b > 0.5) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    // Use reversed camera depth for the base tint. A bad surface normal must not
    // let a single sample darken or brighten a long band of unrelated pixels.
    float depthInBlocks = 0.05 / depth;
    if (!(depthInBlocks >= 0.15 && depthInBlocks <= 96.0)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 v = viewDir(texCoord);
    float forward = (W_matrix * vec4(v, 0.0)).w;
    vec3 p = v * (depthInBlocks / max(forward, 0.1));
    float fade = 1.0 - smoothstep(64.0, 96.0, depthInBlocks);
    wet *= fade * mix(0.4, 1.0, W_skyLight);
    vec3 dark = scene * mix(1.0, 0.72, wet);
    dark = mix(vec3(luma(dark)), dark, 1.0 + 0.25 * wet);

    vec3 n = normalAt(texCoord, p, 1.0 / DepthSize);
    float up = smoothstep(0.82, 0.98, n.y);
    float facing = max(dot(-v, n), 0.0);
    float surface = up * smoothstep(0.08, 0.26, facing);
    if (!(surface > 0.0)) {
        fragColor = vec4(dark, 1.0);
        return;
    }

    vec3 worldPos = p + W_camera;
    float puddle = surface * smoothstep(0.53, 0.65, fbm2(worldPos.xz * 0.55 + 11.0) * 0.8 + fbm2(worldPos.xz * 2.1) * 0.2 + (slot(S, 2) - 1.0) * 0.2);
    vec3 under = mix(dark, dark * 0.78, puddle * wet);
    float reflectionStrength = surface * slot(S, 3);
    if (reflectionStrength <= 0.0) {
        fragColor = vec4(under, 1.0);
        return;
    }

    vec3 rn = n;
    if (puddle > 0.0 && slot(S, 4) > 0.0) {
        vec2 b = ripples(worldPos.xz) * 0.16 * slot(S, 4);
        rn = normalize(vec3(b.x, 1.0, b.y));
    }
    vec3 r = reflect(v, rn);
    float fresnel = 0.04 + 0.96 * pow(1.0 - clamp(dot(-v, rn), 0.0, 1.0), 5.0);
    vec3 reflection = reflectedSky(r);
    vec3 hit = r.y > 0.0 && (puddle > 0.02 || wet > 0.3) ? traceReflection(p + n * 0.075, r, 40.0) : vec3(0.0);
    if (hit.z > 0.0) reflection = mix(reflection, textureLod(InSampler, hit.xy, 0.0).rgb, hit.z);

    float gloss = wet * (fresnel * mix(0.3, 1.0, puddle) + puddle * 0.32);
    float mirror = clamp(gloss * reflectionStrength, 0.0, 0.65);
    vec3 color = mix(under, reflection * 0.8, mirror);
    fragColor = vec4(color, 1.0);
}
