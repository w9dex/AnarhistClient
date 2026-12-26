#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:sky_direction.glsl>
layout(location = 1) in vec4 vertexColor;
layout(location = 2) flat in float uTime;

layout(location = 0) out vec4 fragColor;

#define u_Time uTime
float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p){
    vec2 i = floor(p);
    vec2 f = fract(p);
    float a = hash(i);
    float b = hash(i + vec2(1.0,0.0));
    float c = hash(i + vec2(0.0,1.0));
    float d = hash(i + vec2(1.0,1.0));
    vec2 u = f*f*(3.0-2.0*f);
    return mix(a, b, u.x) + (c - a)*u.y*(1.0 - u.x) + (d - b)*u.x*u.y;
}

float fbm(vec2 p){
    float v = 0.0;
    float amp = 0.5;
    for(int i=0;i<5;i++){
        v += amp * noise(p);
        p *= 2.0;
        amp *= 0.5;
    }
    return v;
}

void main(void){
    vec2 p = skyPatternCoord();
    vec2 uv = p * 0.5 + 0.5;

    vec2 starP = p * 250.0;
    float stars = 0.0;
    float s1 = pow(noise(floor(starP) * 0.5 + u_Time*0.02), 60.0);
    float s2 = pow(noise(floor(starP*1.3) * 0.3 - u_Time*0.01), 80.0);
    float s3 = pow(noise(floor(starP*2.1) * 0.2 + vec2(12.3)), 100.0);
    stars = max(s1, max(s2, s3));

    float bigStars = 0.0;
    vec2 bgrid = floor(starP * 0.25);
    for(int xo=-1; xo<=1; xo++){
        for(int yo=-1; yo<=1; yo++){
            vec2 cell = bgrid + vec2(xo, yo);
            float h = hash(cell);
            if(h > 0.996){
                vec2 center = (cell + 0.5) / 0.25;
                float d = length(starP - center);
                bigStars += smoothstep(0.25, 0.0, d) * (1.2 + 0.5*hash(cell+1.0));
            }
        }
    }

    // туман ипучий
    vec2 np = p * 1.5 - vec2(u_Time*0.05, sin(u_Time*0.13)*0.1);
    float n = fbm(np * 1.5);
    float n2 = fbm(np * 3.0 + vec2(5.0, 2.0));
    float neb = smoothstep(0.25, 0.8, n * 0.8 + n2 * 0.4);
    vec3 nebColor = mix(vec3(0.05,0.02,0.12), vec3(0.8,0.3,0.9), pow(neb,1.4));
    nebColor = mix(nebColor, vec3(0.2,0.6,1.0), pow(n2,1.8)*0.6);

    float core = exp(-length(p)*2.2);
    vec3 coreColor = vec3(1.0,0.9,0.7) * core * 0.7;

    float streaks = fbm(p*6.0 + vec2(u_Time*0.15, u_Time*0.07));
    streaks = pow(streaks, 3.0) * 0.2;

    vec3 col = vec3(0.0);
    col += nebColor * neb * 0.9;
    col += coreColor;
    col += vec3(stars) * 2.0;
    col += vec3(bigStars) * 2.5;
    col += vec3(streaks);

    float vign = smoothstep(0.8, 0.2, length(uv - 0.5));
    col *= mix(vec3(1.05), vec3(0.95,1.02,1.08), vign);
    col = 1.0 - exp(-col);
    col = pow(col, vec3(0.9));

    fragColor = vec4(col * vertexColor.rgb, vertexColor.a);
}
