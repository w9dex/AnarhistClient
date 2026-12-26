#ifndef RUHTLES_PHOTON_WAVES_GLSL
#define RUHTLES_PHOTON_WAVES_GLSL

// Photon Shaders, Copyright (c) 2021-2025 Benjamin Stott (SixthSurge).
// Adapted from include/surface/water_normal.glsl at 2a3d502.
// License: assets/ruhtles/licenses/Photon.txt.
// Photon credits Belmu for the original Gerstner wave expression.
// The Gerstner wave is differentiated analytically. Integer harmonics preserve
// continuity when the Ruhtles camera-relative coordinates wrap at 512 blocks.
vec2 photonWaterSlope(vec2 position, float time) {
    const float tau = 6.283185307;
    const mat2 waveRotation = mat2(-0.73736888, 0.67549029, -0.67549029, -0.73736888);
    vec2 direction = vec2(0.8660254, 0.5);
    vec2 slope = vec2(0.0);
    float frequency = 38.0;
    float amplitude = 0.16;
    for (int i = 0; i < 4; ++i) {
        vec2 k = round(direction * frequency) * (tau / 512.0);
        float omega = sqrt(9.8 * length(k));
        float phase = omega * time * 0.55 - dot(k, position) + float(i) * 1.7;
        float crest = sin(phase) * 0.5 + 0.5;
        slope -= k * (amplitude * crest * cos(phase));
        direction = waveRotation * direction;
        amplitude *= 0.57;
        frequency *= 1.40;
    }
    return slope;
}

#endif
