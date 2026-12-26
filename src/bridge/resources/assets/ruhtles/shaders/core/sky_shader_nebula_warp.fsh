#version 330
#extension GL_ARB_separate_shader_objects : require

// By OwnedMe

#include <ruhtles:sky_direction.glsl>
layout(location = 1) in vec4 vertexColor;
layout(location = 2) flat in float uTime;

layout(location = 0) out vec4 fragColor;

#define u_Time uTime
#define u_Mouse vec2(0.0)

#define ITERATIONS 14
#define FORMUPARAM 0.79
#define VOLSTEPS 5
#define STEPSIZE 0.39
#define ZOOM 0.9
#define TILE 0.85
#define SPEED2 0.0
#define BRIGHTNESS 0.003
#define DARKMATTER 0.4
#define DISTFADING 0.56
#define SATURATION 0.8
#define TRANSVERSE_SPEED (ZOOM*0.4)
#define CLOUD 0.11

float triangle(float x, float a) {
    return 2.0 * abs(2.0 * ((x / a) - floor((x / a) + 0.5))) - 1.0;
}

float field(in vec3 p) {
    float strength = 7.0 + 0.03 * log(1.e-6 + fract(sin(u_Time) * 4373.11));
    float accum = 0.0;
    float prev = 0.0;
    float tw = 0.0;

    float mag = dot(p, p);
    p = abs(p) / mag + vec3(-0.5, -0.8 + 0.1 * sin(u_Time * 0.7 + 2.0), -1.1 + 0.3 * cos(u_Time * 0.3));
    float w = exp(-0.0 / 7.0);
    accum += w * exp(-strength * pow(abs(mag - prev), 2.3));
    tw += w;
    prev = mag;

    return max(0.0, 5.0 * accum / tw - 0.7);
}

void main() {
    float time2 = u_Time;
    float speed = SPEED2;
    speed = 0.01 * cos(time2 * 0.02 + 3.1415926 / 4.0);

    float a_xz = 0.9;
    float a_yz = -0.6;
    float a_xy = 0.9 + u_Time * 0.08;

    mat2 rot_xz = mat2(cos(a_xz), sin(a_xz), -sin(a_xz), cos(a_xz));
    mat2 rot_yz = mat2(cos(a_yz), sin(a_yz), -sin(a_yz), cos(a_yz));
    mat2 rot_xy = mat2(cos(a_xy), sin(a_xy), -sin(a_xy), cos(a_xy));

    vec3 dir = skyDirection() * ZOOM;
    vec3 from = vec3(0.0);
    from.x -= 5.0 * (u_Mouse.x - 0.5);
    from.y -= 5.0 * (u_Mouse.y - 0.5);

    vec3 forward = vec3(0.0, 0.0, 1.0);
    from.x += TRANSVERSE_SPEED * cos(0.001 * u_Time) + 0.001 * u_Time;
    from.y += TRANSVERSE_SPEED * sin(0.001 * u_Time) + 0.001 * u_Time;
    from.z += 0.0003 * u_Time;

    dir.xy *= rot_xy;
    forward.xy *= rot_xy;
    dir.xz *= rot_xz;
    forward.xz *= rot_xz;
    dir.yz *= rot_yz;
    forward.yz *= rot_yz;

    from.xy *= -rot_xy;
    from.xz *= rot_xz;
    from.yz *= rot_yz;

    float zooom = (time2 - 3311.0) * speed;
    from += forward * zooom;
    float sampleShift = mod(zooom, STEPSIZE);
    float zoffset = -sampleShift;
    sampleShift /= STEPSIZE;

    float s = 0.24;
    float s3 = s + STEPSIZE / 2.0;
    vec3 v = vec3(0.0);
    float t3 = 0.0;
    vec3 backCol2 = vec3(0.0);

    for (int r = 0; r < VOLSTEPS; r++) {
        vec3 p2 = from + (s + zoffset) * dir;
        vec3 p3 = from + (s3 + zoffset) * dir;

        p2 = abs(vec3(TILE) - mod(p2, vec3(TILE * 2.0)));
        p3 = abs(vec3(TILE) - mod(p3, vec3(TILE * 2.0)));

#ifdef CLOUD
        t3 = field(p3);
#endif

        float pa, a = pa = 0.0;
        for (int i = 0; i < ITERATIONS; i++) {
            p2 = abs(p2) / max(dot(p2, p2), 1e-7) - FORMUPARAM;
            float D = abs(length(p2) - pa);
            a += i > 7 ? min(12.0, D) : D;
            pa = length(p2);
        }
        a = a * a * a;

        float s1 = s + zoffset;
        float fade = pow(DISTFADING, max(0.0, float(r) - sampleShift));
        v += fade;

        if (r == 0) fade *= (1.0 - sampleShift);
        if (r == VOLSTEPS - 1) fade *= sampleShift;

        v += vec3(s1, s1*s1, s1*s1*s1*s1) * a * BRIGHTNESS * fade;
        backCol2 += mix(0.11, 1.0, 1.0) * vec3(1.8*t3*t3*t3, 1.4*t3*t3, t3) * fade;

        s += STEPSIZE;
        s3 += STEPSIZE;
    }

    v = mix(vec3(length(v)), v, SATURATION);
    vec4 forCol2 = vec4(v * 0.01, 1.0);

#ifdef CLOUD
    backCol2 *= CLOUD;
#endif
    backCol2.b *= 1.8;
    backCol2.r *= 0.05;
    backCol2.b = 0.5 * mix(backCol2.g, backCol2.b, 0.8);
    backCol2.g = 0.0;
    backCol2.bg = mix(backCol2.gb, backCol2.bg, 0.5 * (cos(u_Time * 0.01) + 1.0));

    fragColor = (forCol2 + vec4(backCol2, 1.0)) * vertexColor;
}
