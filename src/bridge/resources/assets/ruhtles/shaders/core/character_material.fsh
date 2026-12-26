#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:light.glsl>

uniform sampler2D Sampler0;
uniform sampler2D MaterialSampler;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec4 lightMapColor;
layout(location = 4) in vec4 overlayColor;
layout(location = 5) in vec2 texCoord0;
layout(location = 6) in vec3 worldNormal;
layout(location = 7) in vec3 worldView;

layout(location = 0) out vec4 fragColor;

// The surfaces of a styled character (Ruthless): the material map gives per texel
//   r  smoothness   g  metalness   b  anisotropy (satin, hair)   a  clear coat (latex, wet looks, gems)
// Lit like any entity (the two lights of the game, the light map, the hurt overlay, fog), plus what makes the
// materials read: GGX highlights from both lights, a stretched satin sheen along the drape, a lacquer coat with a
// strong fresnel, and reflections of a photo studio: a dark room, a big key softbox, a strip light above, and a rim
// light behind in the accent color of the palette.

const float PI = 3.14159265;

float ggx(float nh, float a) {
    float a2 = a * a;
    float d = nh * nh * (a2 - 1.0) + 1.0;
    return a2 / (PI * d * d + 1e-5);
}

float smith(float nv, float nl, float a) {
    float k = a * 0.5;
    return (nv / (nv * (1.0 - k) + k)) * (nl / (nl * (1.0 - k) + k));
}

vec3 schlick(vec3 f0, float c) {
    return f0 + (1.0 - f0) * pow(1.0 - c, 5.0);
}

// a soft rectangle of light on the sphere of directions, its edge wider for rougher surfaces
float softbox(vec3 r, vec3 center, vec2 size, float blur) {
    vec3 c = normalize(center);
    vec3 side = normalize(cross(vec3(0.0, 1.0, 0.0), c));
    vec3 up = cross(c, side);
    float facing = dot(r, c);
    if (facing <= 0.0) return 0.0;
    vec2 p = vec2(dot(r, side), dot(r, up)) / facing;
    vec2 d = abs(p) - size;
    float edge = max(d.x, d.y);
    return 1.0 - smoothstep(-blur, blur, edge);
}

vec3 studio(vec3 r, float rough, vec3 accent, vec3 place) {
    float blur = 0.02 + rough * 0.9;
    // the room: dark, but the light of the place (sky by day) shows in it so metal never turns black
    vec3 env = mix(vec3(0.03, 0.028, 0.034), vec3(0.16, 0.17, 0.2) * (0.4 + place), smoothstep(-0.3, 1.0, r.y));
    env += vec3(0.05) * smoothstep(0.0, -1.0, r.y);
    // key softbox high in front and to the side, a long strip light overhead, a rim in the accent color behind
    env += vec3(1.0, 0.97, 0.94) * 2.6 * softbox(r, vec3(0.55, 0.5, -0.65), vec2(0.38, 0.5), blur);
    env += vec3(0.9, 0.92, 1.0) * 1.6 * softbox(r, vec3(0.0, 1.0, 0.05), vec2(0.12, 1.2), blur);
    env += accent * 2.0 * softbox(r, vec3(-0.75, 0.25, 0.7), vec2(0.18, 0.85), blur);
    env += accent * 0.8 * softbox(r, vec3(0.8, 0.1, 0.65), vec2(0.1, 0.7), blur);
    return env;
}

void main() {
    vec4 albedo = texture(Sampler0, texCoord0);
    if (albedo.a < 0.1) discard;
    vec4 mat = texture(MaterialSampler, texCoord0);
    float smoothness = mat.r, metal = mat.g, aniso = mat.b, coat = mat.a;

    vec3 n = normalize(worldNormal);
    if (!gl_FrontFacing) n = -n;
    vec3 v = normalize(worldView);
    float nv = max(dot(n, v), 1e-3);
    vec3 accent = max(vertexColor.rgb, vec3(0.05));

    // the light of the place: block and sky light from the light map, how bright it is decides how much the
    // studio reflections and highlights show, so a character in a dark cave does not shine
    vec3 place = lightMapColor.rgb;
    float bright = clamp(dot(place, vec3(0.299, 0.587, 0.114)), 0.0, 1.0);

    // diffuse like the game lights entities
    vec2 nl2 = max(vec2(dot(Light0_Direction, n), dot(Light1_Direction, n)), 0.0);
    float diffuse = min(1.0, (nl2.x + nl2.y) * MINECRAFT_LIGHT_POWER + MINECRAFT_AMBIENT_LIGHT);

    float rough = clamp(1.0 - smoothness, 0.03, 1.0);
    float a = rough * rough;
    vec3 base = albedo.rgb;
    vec3 f0 = mix(vec3(0.04), base, metal);

    // highlights from both lights of the game
    vec3 spec = vec3(0.0);
    for (int i = 0; i < 2; i++) {
        vec3 l = normalize(i == 0 ? Light0_Direction : Light1_Direction);
        float nl = max(dot(n, l), 0.0);
        if (nl <= 0.0) continue;
        vec3 h = normalize(l + v);
        float nh = max(dot(n, h), 0.0);
        spec += ggx(nh, a) * smith(nv, nl, a) / (4.0 * nv + 1e-3) * schlick(f0, max(dot(h, v), 0.0)) * (i == 0 ? 1.0 : 0.6);
        // satin and hair: a sheen stretched along the drape (the threads run down the body)
        if (aniso > 0.01) {
            vec3 strand = normalize(vec3(0.0, 1.0, 0.0) - n * n.y + vec3(1e-4));
            float th = dot(strand, h);
            float sheen = pow(sqrt(max(0.0, 1.0 - th * th)), mix(24.0, 160.0, smoothness));
            spec += vec3(sheen * aniso * 0.35 * nl) * mix(vec3(1.0), base * 2.0 + 0.2, 0.6);
        }
    }

    // reflections of the studio
    vec3 r = reflect(-v, n);
    vec3 env = studio(r, rough, accent, place);
    vec3 fenv = schlick(f0, nv);
    vec3 reflection = env * fenv * mix(1.0, 0.35, rough * rough);

    // the lacquer coat of latex and wet looks: a mirror-smooth layer over the color with a strong fresnel
    float fcoat = 0.04 + 0.96 * pow(1.0 - nv, 5.0);
    vec3 coatEnv = studio(r, 0.02, accent, place);
    vec3 coatLayer = coat * coatEnv * fcoat * 1.15;
    for (int i = 0; i < 2; i++) {
        vec3 l = normalize(i == 0 ? Light0_Direction : Light1_Direction);
        float nl = max(dot(n, l), 0.0);
        vec3 h = normalize(l + v);
        coatLayer += coat * vec3(ggx(max(dot(n, h), 0.0), 0.012) * 0.06 * nl * (0.04 + 0.96 * pow(1.0 - max(dot(h, v), 0.0), 5.0)) * 25.0);
    }

    vec3 kd = (1.0 - metal) * (1.0 - fenv * 0.5);
    vec3 lit = base * kd * diffuse;
    // metal still catches the light around it, not only the studio lights
    lit += base * metal * diffuse * 0.35;
    // latex and coated surfaces read darker and deeper under the coat
    lit *= 1.0 - coat * 0.25;
    vec3 shine = (spec + reflection) * mix(0.25, 1.0, bright);
    vec3 coatShine = coatLayer * mix(0.2, 1.0, bright);
    vec3 color = lit * place + shine * mix(place, vec3(1.0), 0.35) + coatShine;

    // a soft rim in the accent color where the surface turns away, like a colored back light
    float rim = pow(1.0 - nv, 3.5) * (0.08 + 0.2 * smoothness) * bright;
    color += accent * rim * (1.0 - metal * 0.5);

    // tone: keep the highlights from clipping hard
    color = color / (1.0 + max(vec3(0.0), color - 0.8) * 0.6);

    vec4 outColor = vec4(color, albedo.a) * vec4(1.0, 1.0, 1.0, vertexColor.a) * ColorModulator;
    outColor.rgb = mix(overlayColor.rgb, outColor.rgb, overlayColor.a);
    fragColor = apply_fog(outColor, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
