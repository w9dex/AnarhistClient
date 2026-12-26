#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const int GLASS_SAMPLES = 48;
const int EDGE_SAMPLES = 12;
const int GLOW_SAMPLES = 40;
const int GLOW_STRIDE = 4;
const float GOLDEN = 2.39996323;
const float BASE_LINES = 1080.0;
const float EDGE_RADIUS = 3.0;
const float TINT = 0.07;
const float RIM = 0.32;

float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float handAt(vec2 uv) {
    return step(1.0e-7, texture(Sampler0, uv).r);
}

vec2 disk(int i, int count, float spin) {
    float along = sqrt((float(i) + 0.5) / float(count));
    float angle = float(i) * GOLDEN + spin;
    return vec2(cos(angle), sin(angle)) * along;
}

void main() {
    vec4 colorA = texelFetch(Sampler2, ivec2(0, 0), 0);
    vec4 colorB = texelFetch(Sampler2, ivec2(1, 0), 0);
    vec4 flags = texelFetch(Sampler2, ivec2(2, 0), 0);
    vec4 extra = texelFetch(Sampler2, ivec2(3, 0), 0);
    bool glowOn = flags.r > 0.5;
    bool glassOn = flags.g > 0.5;
    float glowSize = flags.b;
    float blurAmount = flags.a;
    float time = (extra.r * 255.0 * 256.0 + extra.g * 255.0) / 65535.0 * 256.0;
    float strength = extra.b;

    vec2 size = vec2(textureSize(Sampler1, 0));
    vec2 pixel = 1.0 / size;
    float scale = size.y / BASE_LINES;
    float spin = hash(gl_FragCoord.xy) * 6.2831853;
    float inside = handAt(texCoord);

    if (glassOn && inside > 0.5) {
        float edgeCoverage = 0.0;
        vec2 outward = vec2(0.0);
        for (int i = 0; i < EDGE_SAMPLES; i++) {
            vec2 offset = disk(i, EDGE_SAMPLES, spin);
            float hand = handAt(texCoord + offset * EDGE_RADIUS * scale * pixel);
            edgeCoverage += hand;
            outward -= offset * hand;
        }
        edgeCoverage /= float(EDGE_SAMPLES);
        float rim = 1.0 - smoothstep(0.55, 0.95, edgeCoverage);
        vec2 bend = length(outward) > 1.0e-4 ? normalize(outward) * rim * 2.5 * scale * pixel : vec2(0.0);

        float radius = (0.5 + blurAmount * 14.0) * scale;
        vec3 behind = vec3(0.0);
        float total = 0.0;
        for (int i = 0; i < GLASS_SAMPLES; i++) {
            vec2 offset = disk(i, GLASS_SAMPLES, spin);
            float weight = exp(-dot(offset, offset) * 2.2);
            behind += texture(Sampler1, texCoord + bend + offset * radius * pixel).rgb * weight;
            total += weight;
        }
        behind /= total;
        vec3 glass = mix(behind, colorA.rgb, TINT) + vec3(1.0) * rim * RIM;
        fragColor = vec4(min(glass, vec3(1.0)), 1.0);
        return;
    }

    if (!glowOn || inside > 0.5) discard;
    float radius = (4.0 + glowSize * 34.0) * scale;
    float halo = 0.0;
    vec2 pull = vec2(0.0);
    for (int pass = 0; pass < GLOW_STRIDE; pass++) {
        for (int i = pass; i < GLOW_SAMPLES; i += GLOW_STRIDE) {
            vec2 direction = disk(i, GLOW_SAMPLES, spin);
            float weight = handAt(texCoord + direction * radius * pixel) * exp(-dot(direction, direction) * 3.0);
            halo += weight;
            pull += direction * weight;
        }
        if (pass == 0 && halo == 0.0) discard;
    }
    halo = halo / float(GLOW_SAMPLES) * 4.0;
    if (halo < 0.003) discard;
    float flow = 0.5 + 0.5 * sin(atan(pull.y, pull.x) * 2.0 + time * 1.6 + texCoord.y * 6.0);
    float breath = 0.86 + 0.14 * sin(time * 2.4);
    float alpha = clamp(pow(halo, 0.8) * breath * strength, 0.0, 1.0);
    vec3 color = mix(colorA.rgb, colorB.rgb, flow) + vec3(0.22) * alpha * alpha;
    fragColor = vec4(color, alpha);
}
