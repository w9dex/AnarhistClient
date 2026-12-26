#version 330
#extension GL_ARB_separate_shader_objects : require

// The Angel kill effect. Every quad says which shape it is and the shader draws it procedurally:
//  0 feather  a real feather: rounded vane, shaft, barbs, split edges, lit as a curved surface
//  1 beam     a shaft of light along a wing feather, a hot core and light streaming along it
//  2 halo     the solid halo torus: glowing metal light with a moving sheen
//  3 shell    a glowing volume around a mesh (sphere, torus), dense where you look through more of it
//  4 sigil    a holy circle on the ground: rings, turning runes, a star of lines and a cross
//  5 tube     a 3D shaft of light around a tube mesh, light running along, faded at both ends
//  6 crystal  a facet of a 3D crystal: lit by its own normal, glowing edges, a glint that wanders over it

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 uv;
layout(location = 2) flat in ivec2 shape;
layout(location = 3) flat in vec2 timing;
layout(location = 4) in vec3 normal;
layout(location = 5) in vec3 relative;

layout(location = 0) out vec4 fragColor;

const float TAU = 6.2831853;
const vec3 GOLD = vec3(1.0, 0.78, 0.38);
const vec3 WARM = vec3(1.0, 0.95, 0.84);
const vec3 HALO_TINT = vec3(0.95, 1.0, 0.62);
const vec3 SUN = vec3(0.32, 0.86, 0.4);

float hash11(float n) {
    return fract(sin(n * 127.1) * 43758.5453);
}

float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amp = 0.5;
    mat2 turn = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 5; i++) {
        sum += amp * noise(p);
        p = turn * p * 2.03 + 17.1;
        amp *= 0.5;
    }
    return sum;
}

mat2 rotate(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, s, -s, c);
}

float aa(float d) {
    float w = max(fwidth(d), 1.0e-4);
    return 1.0 - smoothstep(-w, w, d);
}

float line(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

vec4 beam(vec2 p, vec3 tint, float t, float tail, float seed) {
    float x = p.x;
    float core = exp(-x * x * 26.0);
    float soft = exp(-x * x * 3.2) * (1.0 - x * x);
    float flow = fbm(vec2(x * 1.8 + seed, p.y * 7.0 - t * 3.2));
    float shimmer = 0.75 + 0.5 * flow;
    float end = tail > 0.0 ? 1.0 - smoothstep(0.55, 1.0, p.y) : 1.0;
    float fade = mix(1.0, pow(1.0 - p.y, 1.6), tail) * end * smoothstep(0.0, 0.04, p.y);
    float value = (core * 1.15 + soft * 0.42 * shimmer) * fade;
    vec3 color = mix(tint, vec3(1.0), clamp(core * 1.2, 0.0, 1.0));
    return vec4(color, value);
}

vec3 faceNormal(vec3 n, vec3 view) {
    vec3 unit = normalize(n);
    return dot(unit, view) < 0.0 ? -unit : unit;
}

vec4 feather(vec2 p, vec3 tint, float seed, float glow, vec3 n, vec3 view) {
    float y = p.y;
    if (y < 0.0 || y > 1.0) return vec4(0.0);
    float side = p.x < 0.0 ? 0.62 + 0.1 * hash11(seed) : 1.0;
    float rise = smoothstep(0.0, 0.2, y);
    float tip = sqrt(max(0.0, 1.0 - pow(max(y - 0.42, 0.0) / 0.58, 2.2)));
    float width = rise * tip * side;
    float split = noise(vec2(y * 17.0, seed * 3.1));
    float notch = smoothstep(0.72, 0.9, split) * smoothstep(0.35, 0.9, y) * 0.22;
    float across = abs(p.x) / max(width, 1.0e-3);
    float vane = (abs(p.x) - width * (1.0 - notch * smoothstep(0.55, 1.0, across)));
    float inside = aa(vane);
    float shaft = exp(-pow(p.x / (0.035 * (1.15 - y)), 2.0)) * smoothstep(0.0, 0.05, y) * smoothstep(1.0, 0.85, y);
    float calamus = (1.0 - smoothstep(0.0, 0.16, y)) * aa(abs(p.x) - 0.06);
    if (inside + calamus < 0.004) return vec4(0.0);

    float barbs = 0.5 + 0.5 * sin((y * 46.0 + abs(p.x) * 30.0) + noise(vec2(y * 30.0, p.x * 4.0 + seed)) * 2.5);
    float grain = 0.86 + 0.14 * barbs;

    vec3 unit = faceNormal(n, view);
    float facing = abs(dot(normalize(n), view));
    float diffuse = 0.52 + 0.36 * clamp(dot(unit, SUN) * 0.5 + 0.5, 0.0, 1.0);
    float rim = pow(1.0 - facing, 2.5);
    float thin = smoothstep(0.55, 1.0, across);

    vec3 base = mix(tint, vec3(1.0), 0.25) * diffuse * grain;
    base = mix(base, base * GOLD * 1.08, thin * 0.42 + smoothstep(0.7, 1.0, y) * 0.18);
    base += WARM * rim * 0.7;
    base += GOLD * thin * 0.35 * glow;
    base = mix(base, vec3(1.0), shaft * 0.7);
    base += WARM * glow * 0.55;

    float alpha = max(inside * (0.94 - thin * 0.22), calamus);
    return vec4(min(base, vec3(1.25)), alpha);
}

vec4 halo(vec2 p, vec3 tint, float t, vec3 n, vec3 view) {
    vec3 unit = faceNormal(n, view);
    float facing = abs(dot(normalize(n), view));
    vec3 reflected = reflect(-view, unit);
    float spec = pow(max(dot(reflected, normalize(SUN + vec3(0.0, 0.4, 0.0))), 0.0), 36.0);
    float fresnel = pow(1.0 - facing, 2.0);
    float sheen = 0.82 + 0.18 * sin(p.x * TAU * 5.0 - t * 4.5) + 0.12 * sin(p.x * TAU * 13.0 + t * 7.0);
    vec3 color = mix(tint, vec3(1.0), 0.45) * (0.95 + 0.25 * facing) * sheen;
    color += HALO_TINT * fresnel * 0.8 + vec3(spec);
    return vec4(min(color, vec3(1.3)), 1.0);
}

vec4 shell(vec2 p, vec3 tint, float t, float hardness, vec3 n, vec3 view, float seed) {
    float facing = abs(dot(normalize(n), view));
    float body = pow(facing, mix(1.6, 3.5, hardness));
    float flow = 0.75 + 0.5 * fbm(vec2(p.x * 9.0 + seed, p.y * 3.0 - t * 1.4));
    vec3 color = mix(tint, vec3(1.0), body * body * 0.6);
    return vec4(color, body * flow);
}

vec4 tube(vec2 p, vec3 tint, float t, float softness, vec3 n, vec3 view, float seed) {
    float facing = abs(dot(normalize(n), view));
    float body = pow(facing, mix(1.1, 4.5, softness));
    float along = p.y;
    float ends = smoothstep(0.0, 0.07, along) * (1.0 - smoothstep(0.5, 1.0, along));
    float flow = 0.72 + 0.56 * fbm(vec2(p.x * 5.0 + seed, along * 8.0 - t * 3.6));
    float pulse = exp(-pow((along - fract(t * 0.85 + seed * 0.37)) * 7.0, 2.0)) * 0.55;
    vec3 color = mix(tint, vec3(1.0), clamp(body * body * 1.2 + pulse * 0.5, 0.0, 1.0));
    return vec4(color, body * ends * (flow + pulse));
}

vec4 crystal(vec2 p, vec3 tint, float t, float seed, vec3 n, vec3 view) {
    vec3 unit = faceNormal(n, view);
    float facing = abs(dot(normalize(n), view));
    float edge = min(min(p.x, p.y), 1.0 - p.x - p.y);
    float rim = exp(-max(edge, 0.0) * 26.0);
    vec3 sun = normalize(SUN);
    float light = 0.35 + 0.65 * clamp(dot(unit, sun) * 0.5 + 0.5, 0.0, 1.0);
    float spec = pow(max(dot(reflect(-view, unit), sun), 0.0), 24.0);
    float inner = pow(facing, 2.0) * 0.45;
    float glint = pow(max(0.0, sin(t * 3.0 + seed * 9.0 + dot(unit, vec3(3.0, 5.0, 7.0)))), 16.0);
    vec3 color = mix(tint * light, vec3(1.0), clamp(rim * 0.8 + spec + glint * 0.5, 0.0, 1.0));
    return vec4(color, 0.22 + inner + rim * 0.9 + spec + glint * 0.4);
}

vec4 sigil(vec2 p, vec3 tint, float t, float seed) {
    float r = length(p);
    if (r > 1.0) return vec4(0.0);
    float angle = atan(p.y, p.x);
    float spinA = t * 0.35;
    float spinB = -t * 0.55;
    float lines = 0.0;
    lines += aa(abs(r - 0.96) - 0.008);
    lines += aa(abs(r - 0.885) - 0.006);
    lines += aa(abs(r - 0.6) - 0.007);
    lines += aa(abs(r - 0.18) - 0.006);

    float cells = 54.0;
    float a = (angle + spinA) / TAU * cells;
    float cell = floor(a);
    float local = fract(a);
    float glyph = hash12(vec2(cell, seed));
    float band = smoothstep(0.895, 0.9, r) * smoothstep(0.952, 0.947, r);
    float strokeA = step(0.3, glyph) * aa(abs(local - 0.5) - 0.07);
    float strokeB = step(0.6, glyph) * aa(abs(r - 0.925 - (glyph - 0.8) * 0.03) - 0.004);
    float dot_ = step(0.85, glyph) * aa(length(vec2((local - 0.5) * 0.105, r - 0.925)) - 0.008);
    lines += band * (strokeA + strokeB) + dot_;

    vec2 q = rotate(spinB) * p;
    for (int i = 0; i < 6; i++) {
        float k = float(i) * TAU / 6.0;
        vec2 a0 = vec2(cos(k), sin(k)) * 0.6;
        vec2 a1 = vec2(cos(k + TAU / 3.0), sin(k + TAU / 3.0)) * 0.6;
        lines += aa(line(q, a0, a1) - 0.005) * 0.85;
    }
    vec2 c = rotate(spinA * 0.5) * p;
    lines += aa(line(c, vec2(0.0, -0.5), vec2(0.0, 0.55)) - 0.012);
    lines += aa(line(c, vec2(-0.32, 0.12), vec2(0.32, 0.12)) - 0.012);
    float spokes = pow(abs(cos((angle - spinB) * 12.0)), 80.0) * smoothstep(0.6, 0.65, r) * smoothstep(0.885, 0.84, r);

    float pulse = 0.75 + 0.25 * sin(t * 3.0 - r * 9.0);
    float glow = exp(-pow((r - 0.92) / 0.08, 2.0)) * 0.35 + exp(-r * r * 6.0) * 0.25;
    float value = clamp(lines, 0.0, 1.4) * pulse + spokes * 0.6 + glow;
    vec3 color = mix(tint, vec3(1.0), clamp(lines * 0.5, 0.0, 1.0));
    return vec4(color, value * smoothstep(1.0, 0.97, r));
}

void main() {
    int kind = shape.x;
    float seed = float(shape.y) * 0.01;
    float t = timing.x;
    float amount = timing.y;
    vec3 tint = vertexColor.rgb;
    vec3 view = normalize(-relative);

    vec4 result;
    if (kind == 0) result = feather(uv, tint, seed, amount, normal, view);
    else if (kind == 1) result = beam(uv, tint, t, amount, seed);
    else if (kind == 2) result = halo(uv, tint, t, normal, view);
    else if (kind == 3) result = shell(uv, tint, t, amount, normal, view, seed);
    else if (kind == 4) result = sigil(uv, tint, t, seed);
    else if (kind == 5) result = tube(uv, tint, t, amount, normal, view, seed);
    else result = crystal(uv, tint, t, seed, normal, view);

    float alpha = clamp(result.a * vertexColor.a, 0.0, 1.0);
    if (alpha < 0.003) discard;
#if defined(SOLID)
    fragColor = vec4(result.rgb, alpha);
#else
    fragColor = vec4(min(result.rgb, vec3(1.0)), alpha);
#endif
}
