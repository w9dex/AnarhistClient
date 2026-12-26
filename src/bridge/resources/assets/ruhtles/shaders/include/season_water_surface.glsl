#include <ruhtles:photon_waves.glsl>
#include <ruhtles:season_water_wave.glsl>

vec2 waterSlope(vec2 p, int style) {
    float wave = waterWaveStrength();
    vec2 phase = waterPhase(p);
    vec2 swell = WATER_SWELL * 0.088 * cos(phase.x) + WATER_CROSS_SWELL * 0.047 * cos(phase.y);
    if (style == SEASON_PHOTON) return wave * (photonWaterSlope(p, seasonTime) + swell * 0.56);
    return wave * (swell + WATER_WAVE_A * 0.088 * cos(dot(p, WATER_WAVE_A) - seasonTime * 0.81)
        + WATER_WAVE_B * 0.063 * cos(dot(p, WATER_WAVE_B) + seasonTime * 1.02)
        + WATER_WAVE_C * 0.024 * cos(dot(p, WATER_WAVE_C) - seasonTime * 1.92));
}

vec3 seasonWaterNormal(vec3 surface, float distance, int style) {
    vec2 slope = waterSlope(mod((surface + W_camera).xz, 512.0), style);
    if (precipitation > 0.01) {
        vec2 pool = (surface + W_camera).xz * 2.0;
        vec2 grid = mod(floor(pool), 1024.0);
        vec2 drop = fract(pool) - mix(vec2(0.22), vec2(0.78), hash22(grid));
        float radius = length(drop);
        float age = fract(seasonTime * 2.25 + hash12(grid));
        float ring = radius - age * 0.43;
        float ripple = exp(-ring * ring * 950.0) * sin(ring * 155.0) * (1.0 - age);
        slope += drop / max(radius, 0.025) * ripple * precipitation * (1.0 - smoothstep(0.03, 0.21, max(length(dFdx(pool)), length(dFdy(pool))))) * 0.07;
    }
    return normalize(vec3(-slope.x, 1.0, -slope.y));
}

float seasonWaterFresnel(vec3 normal, vec3 view, int style) {
    float facing = clamp(dot(normal, -view), 0.0, 1.0);
    if (style == SEASON_NOBLE) return 0.08 + 0.91 * nobleWaterFresnel(facing);
    return 0.13 + 0.79 * pow(1.0 - facing, 4.0);
}
