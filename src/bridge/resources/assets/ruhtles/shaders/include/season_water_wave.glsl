#ifndef RUHTLES_SEASON_WATER_WAVE_GLSL
#define RUHTLES_SEASON_WATER_WAVE_GLSL

const vec2 WATER_SWELL = vec2(34.0, 13.0) * (6.2831853 / 512.0);
const vec2 WATER_CROSS_SWELL = vec2(-16.0, 47.0) * (6.2831853 / 512.0);
const vec2 WATER_WAVE_A = vec2(14.0, 7.0) * (6.2831853 / 512.0);
const vec2 WATER_WAVE_B = vec2(-19.0, 31.0) * (6.2831853 / 512.0);
const vec2 WATER_WAVE_C = vec2(63.0, -29.0) * (6.2831853 / 512.0);
const float WATER_HEIGHT_RANGE = 0.31;

vec2 waterPhase(vec2 position) {
    return vec2(dot(position, WATER_SWELL) - seasonTime * 1.28,
        dot(position, WATER_CROSS_SWELL) - seasonTime * 1.83);
}

float waterWaveStrength() {
    return seasonal(0.78, 0.56, 1.24, 0.42, 0.75) + storm * 1.45 + precipitation * 0.64;
}

float waterHeight(vec2 p) {
    vec2 phase = waterPhase(p);
    return 0.088 * sin(phase.x) + 0.047 * sin(phase.y)
        + 0.088 * sin(dot(p, WATER_WAVE_A) - seasonTime * 0.81)
        + 0.063 * sin(dot(p, WATER_WAVE_B) + seasonTime * 1.02)
        + 0.024 * sin(dot(p, WATER_WAVE_C) - seasonTime * 1.92);
}

#endif
