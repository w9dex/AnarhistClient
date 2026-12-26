#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:sky_direction.glsl>
layout(location = 1) in vec4 vertexColor;
layout(location = 2) flat in float uTime;

layout(location = 0) out vec4 fragColor;

float stroke(vec2 p, vec2 a, vec2 b) {
    vec2 leg = b - a;
    vec2 offset = p - a;
    return length(offset - leg * clamp(dot(offset, leg) / dot(leg, leg), 0.0, 1.0));
}

float glyph(vec2 p, int letter) {
    const vec2 tl = vec2(-0.28, 0.37), tr = vec2(0.28, 0.37);
    const vec2 bl = vec2(-0.28, -0.37), br = vec2(0.28, -0.37);
    const vec2 ml = vec2(-0.28, 0.0), mr = vec2(0.28, 0.0);
    float left = stroke(p, tl, bl);
    float right = stroke(p, tr, br);
    if (letter == 0) { // К
        vec2 join = vec2(-0.18, 0.02);
        return min(left, min(stroke(p, join, tr), stroke(p, join, br)));
    }
    if (letter == 1) { // Р
        float bowl = min(stroke(p, tl, tr), min(stroke(p, tr, mr), stroke(p, mr, ml)));
        return min(left, bowl);
    }
    if (letter == 2) { // Ы
        vec2 middle = vec2(0.02, 0);
        vec2 foot = vec2(0.02, -0.37);
        return min(min(left, right), min(stroke(p, ml, middle), min(stroke(p, middle, foot), stroke(p, foot, bl))));
    }
    if (letter == 3) { // М
        return min(min(left, right), min(stroke(p, tl, vec2(0, -0.06)), stroke(p, tr, vec2(0, -0.06))));
    }
    if (letter == 4) { // Н
        return min(min(left, right), stroke(p, ml, mr));
    }
    if (letter == 5) { // А
        vec2 cap = vec2(0, 0.37);
        return min(min(stroke(p, cap, bl), stroke(p, cap, br)), stroke(p, vec2(-0.15, -0.05), vec2(0.15, -0.05)));
    }
    // Ш
    return min(min(left, right), min(stroke(p, bl, br), stroke(p, vec2(0, 0.37), vec2(0, -0.37))));
}

void main() {
    vec3 direction = skyDirection();
    float height = direction.y;
    vec3 flag = mix(vec3(0.78, 0.025, 0.025), vec3(0.025, 0.055, 0.74), smoothstep(-0.175, -0.165, height));
    flag = mix(flag, vec3(0.90, 0.90, 0.89), smoothstep(0.165, 0.175, height));
    float shade = 0.96 + 0.04 * cos(direction.x * 9.0 + height * 5.0 - uTime * 0.55);
    vec3 color = flag * shade;

    // An upright plane facing a fixed azimuth. Both lines share one baseline per row.
    float facing = dot(direction.xz, vec2(-0.342, 0.94));
    vec2 plane = vec2(dot(direction.xz, vec2(-0.94, -0.342)), height) / max(facing, 0.06);
    vec2 text = (plane - vec2(0.0, 0.25)) * 4.2;
    float aa = clamp(max(length(dFdx(text)), length(dFdy(text))) * 0.65, 0.006, 0.07);
    if (facing > 0.15 && abs(text.y) < 1.02) {
        bool upper = text.y >= 0.0;
        float row = text.x + (upper ? 2.0 : 1.5);
        int column = int(floor(row));
        if (column >= 0 && column < (upper ? 4 : 3)) {
            vec2 glyphPoint = vec2(fract(row) - 0.5, text.y - (upper ? 0.52 : -0.52));
            float distance = glyph(glyphPoint, column + (upper ? 0 : 4));
            float border = 1.0 - smoothstep(0.105 - aa, 0.105 + aa, distance);
            float ink = 1.0 - smoothstep(0.068 - aa, 0.068 + aa, distance);
            color = mix(color, vec3(0.08, 0.065, 0.055), border);
            color = mix(color, vec3(0.99, 0.965, 0.86), ink);
        }
    }
    fragColor = vec4(color * vertexColor.rgb, 1.0);
}
