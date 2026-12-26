#version 330
#extension GL_ARB_separate_shader_objects : require

#include <ruhtles:world.glsl>
#include <ruhtles:season_sky.glsl>
#include <ruhtles:season_color_grade.glsl>
#include <ruhtles:season_terrain.glsl>

uniform sampler2D InSampler;


layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
    vec2 WorldSize;
    vec2 MaterialsSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    worldSetup();
    seasonSetup();
    vec3 scene = textureLod(InSampler, texCoord, 0.0).rgb;
    if (wf(115) > 0.5 && W_underwater < 0.5) {
        float depth = depthAt(texCoord);
        if (!isSky(depth)) {
            vec3 position = toWorld(texCoord, depth);
            float distance = length(position);
            if (distance > 0.72) {
                if (wf(127) <= 0.5) scene = landMaterial(scene, position, distance);
                vec3 air = seasonColor(vec3(0.71, 0.80, 0.85), vec3(0.74, 0.79, 0.90),
                    vec3(0.78, 0.65, 0.55), vec3(0.70, 0.76, 0.86), W_fog);
                air = mix(air, vec3(0.41, 0.48, 0.55), overcast * 0.78);
                float haze = smoothstep(mix(20.0, 7.0, precipitation), mix(max(45.0, W_distance), 49.0, precipitation), distance)
                    * (0.21 + overcast * 0.32 + storm * 0.24) * wf(120);
                float whiteout = seasons.w * smoothstep(0.38, 0.92, storm) * smoothstep(2.0, 43.0, distance) * wf(120);
                air = mix(air, vec3(0.61, 0.70, 0.80), whiteout);
                scene = mix(scene, air * mix(0.34, 1.0, smoothstep(-0.22, 0.22, W_sun.y)), max(haze, whiteout * 0.81));
            }
        }
    }
    if (wf(121) > 0.5) scene = gradeScene(scene);
    fragColor = vec4(clamp(scene, 0.0, 1.0), 1.0);
}