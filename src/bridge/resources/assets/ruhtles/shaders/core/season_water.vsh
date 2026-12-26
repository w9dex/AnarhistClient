#version 330
#extension GL_ARB_separate_shader_objects : require

#define RUHTLES_WORLD_CORE
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <ruhtles:world.glsl>
#include <ruhtles:season_sky.glsl>
#include <ruhtles:season_water_wave.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 0) out vec3 surfacePosition;
layout(location = 1) flat out vec3 material;
layout(location = 2) out float waveCrest;

const float WAVE_LIFT = 0.55;
const float WAVE_BASE = 0.15;
const float WAVE_NEAR = 30.0;
const float WAVE_FAR = 44.0;

void main() {
    vec3 position = Position;
    waveCrest = 0.0;
    if (Color.r > 0.5) {
        seasonSetup();
        vec3 camera = wv(62);
        float fade = 1.0 - smoothstep(WAVE_NEAR, WAVE_FAR, length(position.xz));
        float height = waterHeight(mod(position.xz + camera.xz, 512.0));
        waveCrest = height / WATER_HEIGHT_RANGE;
        position.y += fade * (height * waterWaveStrength() * WAVE_LIFT + WAVE_BASE);
    }
    surfacePosition = position;
    material = Color.rgb;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
}
