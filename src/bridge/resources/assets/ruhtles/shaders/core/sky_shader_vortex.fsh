#version 330
#extension GL_ARB_separate_shader_objects : require

// by OwnedMe

#include <ruhtles:sky_direction.glsl>
layout(location = 1) in vec4 vertexColor;
layout(location = 2) flat in float uTime;

layout(location = 0) out vec4 fragColor;

#define u_Time uTime
#define repeat(i, n) for(int i = 0; i < n; i++)

void main(void)
{
    vec3 dir = skyDirection();

    float a1 = 1.0;
    float a2 = u_Time * 20.0 + 0.5;

    mat2 rot1 = mat2(cos(a1), sin(a1), -sin(a1), cos(a1));
    mat2 rot2 = rot1;

    dir.xz *= rot1;
    dir.xy *= rot2;

    vec3 from = vec3(0.0, 0.0, 0.0);
    from += vec3(0.0025 * u_Time, 0.03 * u_Time, -2.0);
    from.xz *= rot1;
    from.xy *= rot2;

    float s = 0.1, fade = 0.07;
    vec3 v = vec3(0.4);

    repeat(r, 10) {
        vec3 p = from + s * dir * 1.5;
        p = abs(vec3(0.750) - mod(p, vec3(0.750 * 2.0)));

        p.x += float(r * r) * 0.01;
        p.y += float(r) * 0.02;

        float pa, a = pa = 0.0;
        repeat(i, 12) {
            p = abs(p) / max(dot(p, p), 1e-7) - 0.340;
            a += abs(length(p) - pa * 0.2);
            pa = length(p);
        }

        a *= a * a * 2.0;
        v += vec3(s * s, s, s * s) * a * 0.0017 * fade;
        fade *= 0.960;
        s += 0.110;
    }

    v = mix(vec3(length(v)), v, 0.8);

    float luminance = dot(v, vec3(0.299, 0.587, 0.114));
    fragColor = vec4(v * vertexColor.rgb * 0.01, luminance * vertexColor.a);
}
