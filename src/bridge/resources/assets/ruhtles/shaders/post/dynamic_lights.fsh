#version 330
#extension GL_ARB_separate_shader_objects : require

// Point lights over the picture. Every pixel is put back into the world from the depth buffer (relative to the
// camera), its facing comes from the neighbours, and each light adds by distance and angle. A march toward the light
// through the depth buffer keeps light from going through walls, a glossy highlight reflects the light (stronger on
// smooth surfaces, measured by how even the picture is around the pixel) and a faint glow in the air gives volume.
// The params texture holds floats bit for bit, one per pixel, see DynamicLights.

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 ParamsSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

mat4 inverseMatrix;
mat4 forwardMatrix;
bool zeroToOne;

float param(int i) {
    vec4 t = texelFetch(ParamsSampler, ivec2(i % 64, i / 64), 0);
    uvec4 b = uvec4(round(t * 255.0));
    return uintBitsToFloat((b.a << 24u) | (b.r << 16u) | (b.g << 8u) | b.b);
}

mat4 matrixAt(int base) {
    mat4 m;
    for (int c = 0; c < 4; c++) {
        m[c] = vec4(param(base + c * 4), param(base + c * 4 + 1), param(base + c * 4 + 2), param(base + c * 4 + 3));
    }
    return m;
}

bool isSky(float d) {
    return d <= 0.0 || d >= 1.0;
}

vec3 toWorld(vec2 uv, float d) {
    float z = zeroToOne ? d : d * 2.0 - 1.0;
    vec4 p = inverseMatrix * vec4(uv * 2.0 - 1.0, z, 1.0);
    return p.xyz / p.w;
}

float depthAt(vec2 uv) {
    return textureLod(DepthSampler, uv, 0.0).r;
}

#include <ruhtles:world_surface.glsl>

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

// noise that changes from pixel to pixel, so the shadow steps blend instead of banding
float noise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

float shadow(vec3 from, vec3 light, int steps, float jitter) {
    float lit = 1.0;
    for (int s = 0; s < 12; s++) {
        if (s >= steps) break;
        // up to most of the way, the light's own block is not a wall
        float t = (float(s) + jitter) / float(steps) * 0.88;
        vec3 at = mix(from, light, t);
        vec4 clip = forwardMatrix * vec4(at, 1.0);
        if (clip.w <= 0.05) break;
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) continue;
        float d = depthAt(uv);
        if (isSky(d)) continue;
        float behind = length(at) - length(toWorld(uv, d));
        // something is in front of the step, and not so far in front that it is only a thing in the foreground
        lit *= 1.0 - 0.85 * smoothstep(0.08, 0.25, behind) * (1.0 - smoothstep(1.2, 1.8, behind));
    }
    return lit;
}

void main() {
    vec3 scene = texture(InSampler, texCoord).rgb;
    int count = int(param(33));
    if (count <= 0) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    inverseMatrix = matrixAt(0);
    forwardMatrix = matrixAt(16);
    zeroToOne = param(32) > 0.5;
    float intensity = param(34);
    float gloss = param(35);
    int steps = int(param(36));
    float volumetric = param(37);

    float depth = depthAt(texCoord);
    bool skyPixel = isSky(depth);
    vec3 view = skyPixel ? normalize(toWorld(texCoord, 0.5)) * 256.0 : toWorld(texCoord, depth);
    float far = length(view);
    if (!(far > 1e-4)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 toEye = -view / far;

    vec3 diffuse = vec3(0.0);
    vec3 specular = vec3(0.0);
    vec3 air = vec3(0.0);

    vec3 normal = vec3(0.0, 1.0, 0.0);
    float smoothness = 0.0;
    if (!skyPixel) {
        vec2 px = 1.0 / DepthSize;
        normal = normalAt(texCoord, view, px);

        // how even the picture is around the pixel: glass, ice, quartz and metal are even, dirt and leaves are not
        vec3 c1 = texture(InSampler, texCoord + vec2(px.x, 0.0) * 1.5).rgb;
        vec3 c2 = texture(InSampler, texCoord - vec2(px.x, 0.0) * 1.5).rgb;
        vec3 c3 = texture(InSampler, texCoord + vec2(0.0, px.y) * 1.5).rgb;
        vec3 c4 = texture(InSampler, texCoord - vec2(0.0, px.y) * 1.5).rgb;
        vec4 neighbors = vec4(luma(c1), luma(c2), luma(c3), luma(c4));
        float mean = (dot(neighbors, vec4(1.0)) + luma(scene)) / 5.0;
        vec4 differences = neighbors - mean;
        float variance = dot(differences, differences) * 0.25;
        smoothness = 1.0 - smoothstep(0.0, 0.004, variance);
    }

    float jitter = noise(gl_FragCoord.xy);
    vec3 surface = view + normal * 0.04;
    for (int i = 0; i < 48; i++) {
        if (i >= count) break;
        int base = 64 + i * 8;
        vec3 light = vec3(param(base), param(base + 1), param(base + 2));
        float radius = param(base + 3);
        vec3 color = vec3(param(base + 4), param(base + 5), param(base + 6));
        float strength = param(base + 7);

        // a glow in the air: how close the view ray passes to the light, before it hits the surface
        if (volumetric > 0.0) {
            float along = clamp(dot(light, -toEye), 0.0, far);
            float miss = length(light + toEye * along);
            float size = radius * 0.18;
            air += color * strength * exp(-miss * miss / (size * size)) * 0.22;
        }
        if (skyPixel || dot(normal, normal) < 0.5) continue;

        vec3 toLight = light - surface;
        float dist = length(toLight);
        if (dist < 1e-4 || dist >= radius) continue;
        vec3 dir = toLight / dist;
        float x = dist / radius;
        float falloff = pow(clamp(1.0 - x * x, 0.0, 1.0), 2.0) / (1.0 + dist * 0.35);
        float facing = clamp((dot(normal, dir) + 0.15) / 1.15, 0.0, 1.0);
        if (falloff * facing <= 0.002) continue;

        float lit = steps > 0 ? shadow(surface, light, steps, jitter) : 1.0;
        if (lit <= 0.01) continue;
        diffuse += color * strength * falloff * facing * lit;

        // the light seen in the surface: a sharp highlight on smooth things, a wide soft one on rough
        vec3 halfway = dir + toEye;
        halfway *= inversesqrt(max(dot(halfway, halfway), 1e-8));
        float shine = mix(14.0, 140.0, smoothness);
        float fresnel = 0.06 + 0.94 * pow(1.0 - clamp(dot(normal, toEye), 0.0, 1.0), 5.0);
        float highlight = pow(max(dot(normal, halfway), 0.0), shine) * (shine + 8.0) / 25.0;
        specular += color * strength * falloff * lit * highlight * fresnel * (0.25 + 0.75 * smoothness);
    }

    // what the surface would look like in white light, so dark places still take the color of the light
    float l = luma(scene);
    vec3 albedo = min(scene * inversesqrt(max(l, 0.02)) * 0.6, vec3(1.0));
    float fade = skyPixel ? 0.0 : 1.0 - smoothstep(64.0, 96.0, far);
    vec3 color = scene + (diffuse * albedo * intensity + specular * gloss * intensity) * fade + air * volumetric * intensity;
    fragColor = vec4(color, 1.0);
}
