#version 330
#extension GL_ARB_separate_shader_objects : require
// Custom Made by: Aphrodite & Dxchx

#include <ruhtles:sky_direction.glsl>
layout(location = 1) in vec4 vertexColor;
layout(location = 2) flat in float uTime;

layout(location = 0) out vec4 fragColor;

#define u_Time uTime
// -----------------------------
// Constants
// -----------------------------
const float R0 = 6360e3;
const float Ra = 6380e3;
const int steps = 64;
const int stepss = 4;
const float Hr = 8e3;
const float Hm = 1.2e3;
const float I = 10.0;
const float g = 0.76;
const float g2 = g * g;

// -----------------------------
// Atmospheric parameters
// -----------------------------
vec3 C  = vec3(0.0, -R0, 0.0);
vec3 bM = vec3(21e-6);
vec3 bR = vec3(5.8e-6, 13.5e-6, 33.1e-6);
vec3 Ds = normalize(vec3(0.0, 0.09, -1.0));

// -----------------------------
// Noise functions
// -----------------------------
float hash(vec3 p) {
    return fract(sin(dot(p, vec3(12.9898,78.233,45.164))) * 43758.5453);
}

float noise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f*f*(3.0 - 2.0*f);

    float n000 = hash(i + vec3(0,0,0));
    float n100 = hash(i + vec3(1,0,0));
    float n010 = hash(i + vec3(0,1,0));
    float n110 = hash(i + vec3(1,1,0));
    float n001 = hash(i + vec3(0,0,1));
    float n101 = hash(i + vec3(1,0,1));
    float n011 = hash(i + vec3(0,1,1));
    float n111 = hash(i + vec3(1,1,1));

    float nx00 = mix(n000,n100,f.x);
    float nx10 = mix(n010,n110,f.x);
    float nx01 = mix(n001,n101,f.x);
    float nx11 = mix(n011,n111,f.x);

    float nxy0 = mix(nx00,nx10,f.y);
    float nxy1 = mix(nx01,nx11,f.y);

    return mix(nxy0,nxy1,f.z);
}

float fnoise(vec3 v) {
    return 0.55*noise(v) + 0.225*noise(v*2.0) + 0.125*noise(v*3.99) + 0.0625*noise(v*8.9);
}

// -----------------------------
// Clouds
// -----------------------------
float cloud(vec3 p) {
    vec3 drift = vec3(0.0,0.0,-u_Time*0.3) + vec3(0.001*sin(u_Time*0.1),0.0,0.001*cos(u_Time*0.1));
    float c = fnoise(p*2e-4 + drift);
    c += 0.1 * fnoise(p*5e-5 + drift*0.5);
    c = smoothstep(0.38,0.66,c);
    return c * c * 35.0;
}

// -----------------------------
// Atmospheric densities
// -----------------------------
void densities(in vec3 pos, out float rayleigh, out float mie) {
    float h = length(pos - C) - R0;
    rayleigh = exp(-h / Hr);

    float cld = 0.0;
    if(h > 5e3 && h < 1e4) {
        cld = cloud(pos + vec3(23175.7, 0.0, -u_Time*3e3));
        cld *= sin(3.1415*(h-5e3)/5e3);
    }
    mie = exp(-h / Hm) + cld;
}

// -----------------------------
// Ray-sphere intersection (atmosphere)
float escape(in vec3 p, in vec3 d, in float R) {
    vec3 v = p - C;
    float b = dot(v,d);
    float c = dot(v,v) - R*R;
    float det2 = b*b - c;
    if(det2 < 0.0) return -1.0;
    float det = sqrt(det2);
    float t1 = -b - det;
    float t2 = -b + det;
    return (t1 >= 0.0) ? t1 : t2;
}

// -----------------------------
// Light scattering
vec3 scatter(vec3 o, vec3 d) {
    float L = escape(o,d,Ra);
    if(L < 0.0) return vec3(0.0);

    float mu = dot(d, Ds);
    float opmu2 = 1.0 + mu*mu;
    float phaseR = 0.0596831 * opmu2;
    float phaseM = 0.1193662 * (1.0 - g2) * opmu2 / ((2.0+g2) * pow(1.0 + g2 - 2.0*g*mu, 1.5));

    vec3 Rcol = vec3(0.0);
    vec3 Mcol = vec3(0.0);
    float depthR = 0.0;
    float depthM = 0.0;

    // Shorter steps near the origin resolve the dense lower cloud layer.
    float start = 0.0;
    for(int i=0;i<steps;i++) {
        float fraction = float(i + 1) / float(steps);
        float end = L * fraction * fraction;
        float dl = end - start;
        vec3 p = o + d * ((start + end) * 0.5);
        start = end;
        float dR,dM;
        densities(p,dR,dM);
        dR *= dl; dM *= dl;
        depthR += dR; depthM += dM;

        float Ls = escape(p, Ds, Ra);
        if(Ls > 0.0) {
            float depthRs = 0.0;
            float depthMs = 0.0;
            float lightStart = 0.0;
            for(int j=0;j<stepss;j++) {
                float lightFraction = float(j + 1) / float(stepss);
                float lightEnd = Ls * lightFraction * lightFraction;
                float dls = lightEnd - lightStart;
                vec3 ps = p + Ds * ((lightStart + lightEnd) * 0.5);
                lightStart = lightEnd;
                float dRs, dMs;
                densities(ps,dRs,dMs);
                depthRs += dRs*dls;
                depthMs += dMs*dls;
            }
            vec3 A = exp(-(bR*(depthRs+depthR) + bM*(depthMs+depthM)));
            Rcol += A*dR;
            Mcol += A*dM;
        }
    }

    vec3 col = I*(Rcol*bR*phaseR + Mcol*bM*phaseM);
    col = vec3(col.r*0.5 + col.b*0.7, col.g*0.3, col.b*1.2 + col.r*0.2); // purple tint
    return col;
}

// -----------------------------
// Starfield
vec3 stars(vec2 uv) {
    float t1 = fnoise(vec3(uv*200.0, u_Time*0.01));
    float t2 = fnoise(vec3(uv*400.0, u_Time*0.02));
    float brightness = smoothstep(0.995,1.0,t1) + smoothstep(0.998,1.0,t2);
    return vec3(0.8,0.6,1.0) * brightness; // pale purple stars
}

void main() {
    vec2 uv = skyPatternCoord();

    // The entire screen samples the upper atmosphere from one origin.
    // Projecting the lower half onto a water plane stretched clouds into a seam.
    vec3 origin = vec3(0.0, 2500.0, 0.0);
    vec3 ray = normalize(vec3(uv.x, 0.95 + uv.y * 0.55, -2.0));
    vec3 color = scatter(origin, ray);
    color += stars(uv * 0.5 + 0.5);

    float env = mix(1.0, 0.65, smoothstep(0.25, 1.0, uv.y));
    vec3 mapped = 1.0 - exp(-max(color, vec3(0.0)));
    fragColor = vec4(env * pow(mapped, vec3(0.4)) * vertexColor.rgb, 1.0);
}
