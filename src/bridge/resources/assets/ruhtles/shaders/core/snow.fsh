#version 330
#extension GL_ARB_separate_shader_objects : require

// A six-armed ice crystal drawn from distance fields. The quad is folded into one 30 degree wedge, so one arm with its
// branches makes the whole star. Four kinds: a fern-like dendrite, a stellar star, a ribbed hexagonal plate and a broad
// sector star, each flake with its own branch lengths. Ice tinted, a soft halo around, a rainbow sheen on the edges
// and a glint whenever the face turns to the camera. Flakes too small on screen for detail become a soft dot.

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 uv;
layout(location = 2) flat in vec4 seed;
layout(location = 3) flat in vec2 light;
layout(location = 4) flat in float seconds;

layout(location = 0) out vec4 fragColor;

const float PI = 3.14159265;
const vec2 DIR60 = vec2(0.5, 0.8660254);
const vec2 DIR30 = vec2(0.8660254, 0.5);

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

// a branch leaving the arm at `at`, 60 degrees off it, kept inside the wedge
float branch(vec2 f, float at, float len, float width) {
    len = min(len, at * 0.92);
    return segment(f, vec2(at, 0.0), vec2(at, 0.0) + DIR60 * len) - width * (1.0 - 0.5 * clamp((f.x - at) / max(len, 1.0e-3), 0.0, 1.0));
}

// distance to a hexagon with its corners on the arms
float hexagon(vec2 f, float radius) {
    return dot(f, DIR30) - radius * 0.8660254;
}

void main() {
    float r = length(uv);
    if (r > 1.0) discard;

    float kind = floor(seed.x * 4.0);
    vec4 rnd = fract(seed.yzwx * vec4(7.13, 3.71, 5.37, 9.11) + seed.x * 11.7);

    // fold into one wedge: x runs along the arm, y away from it, never negative
    float angle = atan(uv.y, uv.x);
    float wedge = PI / 3.0;
    angle = abs(mod(angle + wedge * 0.5, wedge) - wedge * 0.5);
    vec2 f = vec2(cos(angle), sin(angle)) * r;

    float solid;
    float film = 1.0e3;
    if (kind < 0.5) {
        // fern: a thin arm with many short branches
        float w = 0.035 * (1.0 - 0.45 * f.x);
        solid = segment(f, vec2(0.0), vec2(0.93, 0.0)) - w;
        for (int i = 0; i < 6; i++) {
            float at = 0.22 + float(i) * 0.12;
            float len = (0.26 - float(i) * 0.03) * (0.7 + 0.5 * fract(rnd.x * 13.0 + float(i) * 0.37));
            solid = min(solid, branch(f, at, len, 0.022));
        }
        solid = min(solid, hexagon(f, 0.12));
    } else if (kind < 1.5) {
        // stellar: three big pairs of branches and little plates on the tips
        float w = 0.05 * (1.0 - 0.35 * f.x);
        solid = segment(f, vec2(0.0), vec2(0.86, 0.0)) - w;
        solid = min(solid, branch(f, 0.32 + 0.06 * rnd.x, 0.28 + 0.1 * rnd.y, 0.04));
        solid = min(solid, branch(f, 0.55 + 0.05 * rnd.z, 0.26 + 0.08 * rnd.w, 0.035));
        solid = min(solid, branch(f, 0.74, 0.14 + 0.06 * rnd.x, 0.03));
        solid = min(solid, length(f - vec2(0.88, 0.0)) - 0.07);
        solid = min(solid, abs(hexagon(f, 0.2)) - 0.025);
        film = hexagon(f, 0.2);
    } else if (kind < 2.5) {
        // plate: a hexagon of ice with a ring and ribs inside
        float outer = 0.62 + 0.12 * rnd.x;
        film = hexagon(f, outer);
        solid = abs(film) - 0.03;
        solid = min(solid, abs(hexagon(f, outer * (0.5 + 0.12 * rnd.y))) - 0.02);
        solid = min(solid, max(segment(f, vec2(0.0), vec2(outer, 0.0)) - 0.025, film));
        solid = min(solid, length(f - vec2(outer, 0.0)) - 0.05);
        solid = min(solid, branch(f, outer * 0.75, 0.12, 0.02));
    } else {
        // sector star: broad arms like leaves, a rib down each
        float len = 0.85 + 0.1 * rnd.x;
        float halfw = mix(0.2, 0.05, smoothstep(0.1, len, f.x)) * (0.8 + 0.4 * rnd.y);
        film = max(f.y - halfw, max(f.x - len, -f.x));
        film = min(film, hexagon(f, 0.24));
        solid = abs(film) - 0.022;
        solid = min(solid, segment(f, vec2(0.0), vec2(len, 0.0)) - 0.018);
        solid = min(solid, branch(f, len * 0.6, 0.1, 0.015));
    }

    // a pixel in quad units, to keep the edges crisp at any distance
    float aa = max(length(fwidth(uv)) * 0.75, 1.0e-4);
    float lines = 1.0 - smoothstep(-aa, aa, solid);
    float plate = (1.0 - smoothstep(-aa, aa, film)) * 0.38;
    float halo = exp(-max(solid, 0.0) * 16.0) * 0.28 * (1.0 - r);
    float shape = clamp(lines + plate + halo, 0.0, 1.0);

    // too few pixels for a crystal: a soft round dot instead
    float tiny = smoothstep(0.1, 0.32, aa);
    float blob = exp(-r * r * 7.0) * 0.85;
    shape = mix(shape, blob, tiny);

    // ice: cold blue in the thin film, white in the dense lines, a rainbow along the edges
    vec3 tint = vertexColor.rgb;
    vec3 ice = mix(tint * vec3(0.78, 0.9, 1.0), tint, lines);
    float edge = exp(-abs(solid) * 40.0) * (1.0 - tiny);
    vec3 rainbow = 0.5 + 0.5 * cos(6.2832 * (r * 1.6 + light.x * 0.8 + seed.y + vec3(0.0, 0.33, 0.67)));
    ice += rainbow * edge * 0.18;
    ice *= 0.8 + 0.2 * light.y;

    // the glint: a flash when the face turns to the camera, and a twinkle in the middle
    float glint = pow(light.x, 14.0);
    float twinkle = 0.5 + 0.5 * sin(seconds * (5.0 + 6.0 * seed.z) + seed.w * 40.0);
    float spark = glint * (0.6 + 0.4 * twinkle) * (exp(-r * 5.0) * 1.4 + lines * 0.6);
    ice = mix(ice, vec3(1.0), clamp(spark, 0.0, 1.0));

    float alpha = vertexColor.a * clamp(shape * (0.6 + 0.4 * light.x) + spark * 0.5, 0.0, 1.0);
    if (alpha < 0.004) discard;
    fragColor = vec4(min(ice, vec3(1.0)), alpha);
}
