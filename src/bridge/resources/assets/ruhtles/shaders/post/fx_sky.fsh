#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>

// The night sky, drawn over the sky pixels: two layers of twinkling stars in their own colors, the milky way with
// dark dust lanes, a big moon with craters and a halo, falling stars now and then, and the aurora, curtains of light
// rising in the north that fold, ripple and drift. The stars and the milky way turn with the sky.
// Slot 0: stars, milky way, aurora, moon, falling stars, aurora speed, two aurora colors, twinkle.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int S = 0;

vec3 starLayer(vec3 dir, float scale, float chance, float size, float twinkle) {
    vec3 p = dir * scale;
    vec3 cell = floor(p - 0.5);
    vec3 result = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        vec3 c = cell + vec3(float(i & 1), float((i >> 1) & 1), float((i >> 2) & 1));
        float h = hash13(c);
        if (h < chance) continue;
        vec3 star = c + hash33(c) * 0.8 + 0.1;
        star = normalize(star) * scale;
        float d = length(p - star);
        float bright = (h - chance) / (1.0 - chance);
        float glow = exp(-d * d / (size * size)) * (0.4 + bright * 1.6);
        // a star twinkles at its own pace
        float t = 0.65 + 0.35 * sin(W_time * (1.5 + h * 6.0) + h * 80.0) * twinkle + 0.35 * (1.0 - twinkle);
        // hot blue, white and cool orange stars
        vec3 tint = mix(vec3(1.0, 0.78, 0.6), vec3(0.7, 0.82, 1.0), fract(h * 13.7));
        tint = mix(tint, vec3(1.0), 0.45);
        result += tint * glow * t;
    }
    return result;
}

vec3 milkyWay(vec3 dir) {
    vec3 axis = normalize(vec3(0.35, 0.25, 0.9));
    float across = dot(dir, axis);
    float band = exp(-across * across / 0.05);
    if (band < 0.01) return vec3(0.0);
    float glow = fbm3(dir * 4.0) * 0.8 + fbm3(dir * 11.0) * 0.4;
    // dark lanes of dust down the middle
    float dust = smoothstep(0.45, 0.75, fbm3(dir * 6.0 + 3.0)) * exp(-across * across / 0.012);
    vec3 color = mix(vec3(0.35, 0.3, 0.6), vec3(0.95, 0.75, 0.6), smoothstep(0.4, 0.9, glow));
    return color * band * glow * glow * (1.0 - dust * 0.85) * 0.55;
}

// one curtain layer of the aurora at a height: thin folds that ripple
float curtain(vec2 p, float t) {
    float fold = noise2(vec2(p.x * 0.6 + t * 0.15, t * 0.05)) * 3.0;
    float x = p.x * 1.4 + fold + sin(p.y * 0.8 + t * 0.4) * 0.5;
    float ridge = 1.0 - abs(noise2(vec2(x, p.y * 0.25 + t * 0.1)) * 2.0 - 1.0);
    float rays = noise2(vec2(x * 7.0, t * 0.6));
    return pow(ridge, 6.0) * (0.55 + 0.45 * rays);
}

vec3 aurora(vec3 dir, float speed, vec3 low, vec3 high) {
    if (dir.y <= 0.02) return vec3(0.0);
    vec3 sum = vec3(0.0);
    float t = W_time * speed;
    float jitter = pixelNoise(gl_FragCoord.xy);
    for (int i = 0; i < 28; i++) {
        float f = (float(i) + jitter) / 28.0;
        float height = 1.0 + f * 1.4;
        vec2 p = dir.xz / dir.y * height;
        // it hangs in the north, toward minus z
        float north = smoothstep(-0.1, 0.9, -p.y * 0.5 + 0.4);
        if (north <= 0.0) continue;
        float c = curtain(p * 0.9 + vec2(0.0, 3.0), t);
        // green at the bottom of the curtain, violet at the top
        vec3 color = mix(low, high, smoothstep(0.1, 0.9, f));
        sum += color * c * north * (1.0 - f) * 0.11;
    }
    // it fades toward the horizon
    return sum * smoothstep(0.02, 0.2, dir.y);
}

vec4 moon(vec3 dir, vec3 moonDir) {
    float cosine = dot(dir, moonDir);
    float angle = acos(clamp(cosine, -1.0, 1.0));
    float radius = 0.075;
    vec3 color = vec3(0.0);
    float disk = 0.0;
    // the halo
    color += vec3(0.55, 0.65, 0.9) * exp(-angle * angle / 0.03) * 0.25;
    color += vec3(0.7, 0.75, 0.95) * exp(-angle * angle / 0.002) * 0.4;
    if (angle < radius) {
        // a point on the disk, in the moon's own frame
        vec3 side = normalize(cross(moonDir, vec3(0.0, 0.0, 1.0) + vec3(0.001)));
        vec3 upv = cross(side, moonDir);
        vec2 q = vec2(dot(dir - moonDir * cosine, side), dot(dir - moonDir * cosine, upv)) / radius;
        float r = length(q);
        float limb = sqrt(max(1.0 - r * r, 0.0));
        float maria = smoothstep(0.35, 0.7, fbm2(q * 2.2 + 4.0));
        float craters = 0.0;
        for (int i = 0; i < 5; i++) {
            vec2 cpos = hash22(vec2(float(i), 7.0)) * 1.4 - 0.7;
            float cr = 0.08 + hash12(vec2(float(i), 3.0)) * 0.12;
            float d = length(q - cpos) / cr;
            craters += smoothstep(1.0, 0.7, d) * 0.25 - smoothstep(1.15, 1.0, d) * smoothstep(0.9, 1.0, d) * 0.15;
        }
        vec3 surface = vec3(0.95, 0.94, 0.88) * (0.75 + 0.25 * limb) * (1.0 - maria * 0.35 - craters * 0.5);
        disk = smoothstep(1.0, 0.96, r);
        color = mix(color, surface * 1.2, disk);
    }
    return vec4(color, disk);
}

vec3 fallingStars(vec3 dir) {
    vec3 sum = vec3(0.0);
    for (int k = 0; k < 2; k++) {
        float period = 5.0 + float(k) * 3.0;
        float epoch = floor(W_time / period + float(k) * 0.37);
        float local = fract(W_time / period + float(k) * 0.37) * period;
        float h = hash12(vec2(epoch, float(k)));
        if (h > 0.55 || local > 0.9) continue;
        vec3 start = normalize(vec3(hash12(vec2(epoch, 1.0)) * 2.0 - 1.0, 0.45 + hash12(vec2(epoch, 2.0)) * 0.5, hash12(vec2(epoch, 3.0)) * 2.0 - 1.0));
        vec3 along = normalize(cross(start, vec3(hash12(vec2(epoch, 4.0)) - 0.5, 1.0, hash12(vec2(epoch, 5.0)) - 0.5)));
        along = normalize(along - vec3(0.0, 0.4, 0.0));
        float run = local / 0.9;
        vec3 head = normalize(start + along * run * 0.5);
        vec3 tail = normalize(start + along * max(run - 0.25, 0.0) * 0.5);
        vec3 seg = head - tail;
        float t = clamp(dot(dir - tail, seg) / max(dot(seg, seg), 1e-6), 0.0, 1.0);
        float d = length(dir - (tail + seg * t));
        float fade = sin(run * 3.14159);
        sum += vec3(0.85, 0.92, 1.0) * exp(-d * d / 0.0000035) * t * t * fade * 1.6;
    }
    return sum;
}

void main() {
    worldSetup();
    vec3 scene = texture(InSampler, texCoord).rgb;
    float depth = depthAt(texCoord);
    if (!isSky(depth) || W_dimension > 0.5 || W_underwater > 0.5) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 dir = viewDir(texCoord);
    float night = W_night * (1.0 - W_rain * 0.85);
    if (night <= 0.01) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    mat4 celestial = wm(78);
    vec3 turned = normalize((celestial * vec4(dir, 0.0)).xyz);
    float horizon = smoothstep(-0.05, 0.15, dir.y);

    vec3 add = vec3(0.0);
    float twinkle = slot(S, 12);
    add += starLayer(turned, 90.0, 0.93, 0.09, twinkle) * slot(S, 0) * horizon;
    add += starLayer(turned, 260.0, 0.85, 0.1, twinkle) * slot(S, 0) * 0.5 * horizon;
    add += milkyWay(turned) * slot(S, 1) * horizon;
    add += fallingStars(dir) * slot(S, 4);
    vec3 lights = aurora(dir, slot(S, 5), slotColor(S, 6), slotColor(S, 9)) * slot(S, 2);
    vec3 color = scene * (1.0 - min(luma(lights) * 0.3, 0.3)) + (add + lights) * night;
    if (slot(S, 3) > 0.5 && W_moon.y > -0.1) {
        vec4 m = moon(dir, normalize(W_moon));
        // the halo adds, the disk covers the vanilla moon
        color = mix(color + m.rgb * night, color * 0.25 + m.rgb, m.a * night);
    }
    fragColor = vec4(color, 1.0);
}
