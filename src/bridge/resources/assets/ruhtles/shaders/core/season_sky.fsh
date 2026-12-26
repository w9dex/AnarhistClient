#version 330
#extension GL_ARB_separate_shader_objects : require

#define RUHTLES_WORLD_CORE
#include <ruhtles:world.glsl>
#include <ruhtles:season_sky.glsl>

layout(location = 0) in vec3 worldRay;
layout(location = 0) out vec4 fragColor;

void main() {
    worldSetup();
    seasonSetup();
    vec3 color = skyColor(normalize(worldRay), int(wf(126)), false);
    fragColor = vec4(color, 1.0);
}
