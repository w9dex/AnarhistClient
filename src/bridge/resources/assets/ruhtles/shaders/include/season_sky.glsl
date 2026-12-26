#ifndef RUHTLES_SEASON_SKY_GLSL
#define RUHTLES_SEASON_SKY_GLSL

#include <ruhtles:noble_optics.glsl>

const int SEASON_DOUBLE_CLOUDS = 1;
const int SEASON_PHOTON = 2;
const int SEASON_NOBLE = 3;
const int SEASON_STORM_CLOUDS = 4;

vec4 seasons;
float storm;
float seasonTime;
float overcast;
float precipitation;
float wetness;
float cloudTime;

float seasonal(float spring, float summer, float autumn, float winter, float neutral) {
    return dot(seasons, vec4(spring, summer, autumn, winter)) + neutral * max(0.0, 1.0 - dot(seasons, vec4(1.0)));
}

vec3 seasonColor(vec3 spring, vec3 summer, vec3 autumn, vec3 winter, vec3 neutral) {
    return spring * seasons.x + summer * seasons.y + autumn * seasons.z + winter * seasons.w
        + neutral * max(0.0, 1.0 - dot(seasons, vec4(1.0)));
}

float cloudNoise(vec2 p) {
    mat2 rot = mat2(1.64, -1.17, 1.17, 1.64);
    float field = noise2(p) * 0.56;
    p = rot * p + vec2(9.3, 7.4);
    field += noise2(p) * 0.27;
    p = rot * p + vec2(21.7, 13.0);
    return field + noise2(p) * 0.17;
}

float cloudField(vec2 p, float coverage) {
    return smoothstep(coverage, coverage + 0.18, cloudNoise(p));
}

float cloudDensity(vec3 point, float threshold, bool fine) {
    if (point.y >= 1.0) return 0.0;
    // A broad weather field determines cloud bases. 3D turbulence breaks the top and edges into small lobes.
    float weather = noise2(point.xz * 0.76);
    if (weather < threshold - 0.22) return 0.0;
    weather = weather * 0.79 + noise2(point.xz * 1.61 + vec2(14.1, 7.8)) * 0.21;
    vec3 cells = point * vec3(2.23, 2.66, 2.23) + vec3(5.2, 3.7, 9.8);
    float billows = noise3(cells);
    float cap = clamp(0.38 + (weather - threshold) * 2.2 + (billows - 0.5) * 0.38, 0.03, 1.00);
    float profile = smoothstep(0.0, 0.13, point.y) * (1.0 - smoothstep(cap * 0.66, cap, point.y));
    if (profile < 0.003) return 0.0;
    float amount = weather * 0.74 + billows * 0.26 - threshold + 0.048;
    if (fine && amount > -0.03 && amount < 0.225) {
        float erosion = noise3(cells * 2.73 + vec3(3.0, 5.0, 8.0));
        amount -= (1.0 - erosion) * 0.095;
    }
    return profile * smoothstep(-0.03, 0.13, amount);
}

vec2 cloudVolume(vec3 ray, vec2 base, float threshold, float thickness, bool reflected) {
    float transmission = 1.0;
    float scattered = 0.0;
    float path = thickness / max(ray.y + 0.12, 0.31);
    vec2 across = ray.xz * path;
    int steps = reflected ? 3 : 12;
    vec3 sunOffset = vec3(W_sun.x * 0.32, 0.15 + max(0.0, W_sun.y) * 0.32, W_sun.z * 0.32);
    float opticalStep = (5.5 + overcast * 4.5) * min(path, 2.5) / float(steps);
    vec2 shear = vec2(0.19, -0.11) + vec2(sin(cloudTime * 0.042), cos(cloudTime * 0.036)) * (0.11 + storm * 0.19);
    // Dither the strata in world directions so their pattern stays fixed through camera bob.
    float stratum = reflected ? 0.5 : mix(0.07, 0.93, hash12(ray.xz * 607.0 + ray.y * 161.0));
    for (int step = 0; step < steps; step++) {
        float height = (float(step) + stratum) / float(steps);
        vec2 plane = base + across * height + shear * height * height;
        vec3 point = vec3(plane.x, height, plane.y);
        float density = cloudDensity(point, threshold, !reflected);
        if (density < 0.002) continue;
        float absorption = 1.0 - exp(-density * opticalStep);
        float sunBlock = reflected ? density : cloudDensity(point + sunOffset, threshold, false);
        float light = 0.22 + 0.78 * exp(-sunBlock * mix(3.5, 5.2, overcast));
        light *= 0.58 + 0.42 * smoothstep(0.03, 0.52, height);
        scattered += transmission * absorption * light;
        transmission *= 1.0 - absorption;
        if (transmission < 0.016) break;
    }
    float opacity = 1.0 - transmission;
    return vec2(opacity, scattered / max(0.001, opacity));
}
vec3 skyColor(vec3 ray, int style, bool reflected) {
    float up = max(ray.y, 0.0);
    float daylight = smoothstep(-0.21, 0.13, W_sun.y);
    float dusk = (1.0 - smoothstep(0.03, 0.47, abs(W_sun.y))) * smoothstep(-0.27, -0.036, W_sun.y);
    float towardSun = clamp(dot(ray, W_sun), 0.0, 1.0);
    vec3 blue = seasonColor(vec3(0.39, 0.64, 0.79), vec3(0.075, 0.34, 0.79),
        vec3(0.23, 0.43, 0.70), vec3(0.36, 0.57, 0.75), vec3(0.24, 0.49, 0.75));
    vec3 horizon = seasonColor(vec3(0.81, 0.92, 0.93), vec3(0.84, 0.87, 0.96),
        vec3(0.92, 0.76, 0.66), vec3(0.77, 0.83, 0.91), vec3(0.72, 0.81, 0.91));
    vec3 sky = mix(horizon, blue, pow(up, 0.52));
    vec3 sunset = seasonColor(vec3(1.0, 0.47, 0.26), vec3(1.0, 0.44, 0.16),
        vec3(1.0, 0.39, 0.15), vec3(0.90, 0.56, 0.66), vec3(1.0, 0.48, 0.29));
    float warm = dusk * exp(-up * 4.6) * (0.27 + 0.73 * pow(towardSun, 3.6));
    sky = mix(sky, sunset, warm * 0.82 * (1.0 - overcast * 0.85));
    vec3 night = mix(vec3(0.087, 0.125, 0.22), vec3(0.022, 0.035, 0.075), min(1.0, up * 2.0));
    sky = mix(night, sky, daylight);
    float twilight = 1.0 - overcast * 0.64;
    sky = mix(sky, mix(vec3(0.29, 0.36, 0.45), vec3(0.21, 0.27, 0.36), up), 0.84 * overcast);

    // The distant atmosphere uses world directions. Nearby camera movement does not translate the cloud volume.
    float altitude = seasonal(0.77, 0.72, 0.81, 0.87, 0.77);
    vec2 drift = vec2(cloudTime * 0.018, -cloudTime * 0.008);
    vec2 p = ray.xz * (altitude / max(ray.y + 0.13, 0.15)) + vec2(8.0, 13.0) + drift;
    p *= seasonal(2.75, 2.38, 2.52, 1.92, 2.48);
    float coverage = seasonal(0.49, 0.60, 0.52, 0.46, 0.53) - overcast * 0.27;
    vec2 upperPlane = p * 0.65 + vec2(27.2, 4.6) + drift * 0.3;
    float upperCutoff = coverage + 0.055;
    float upperOpacity = 0.28;
    // Ruhtles cloud variants inspired by the cloud layers in Bliss and Eclipse.
    if (style == SEASON_DOUBLE_CLOUDS) {
        coverage -= 0.035;
        upperPlane = ray.xz * (2.65 / max(ray.y + 0.19, 0.15)) + vec2(18.0, -6.0) + drift * 0.57;
        upperCutoff = mix(0.42, 0.30, overcast);
        upperOpacity = 0.84;
    } else if (style == SEASON_STORM_CLOUDS) {
        vec2 cirrusPlane = ray.xz * (2.35 / max(ray.y + 0.27, 0.15)) + vec2(3.2, 21.0) + drift * 0.38;
        upperPlane = cirrusPlane * mat2(2.15, 0.74, -0.37, 0.64);
        p *= vec2(mix(0.9, 0.71, overcast), mix(1.2, 0.88, overcast));
        coverage -= mix(0.025, 0.10, overcast);
        upperCutoff = mix(0.42, 0.31, overcast);
        upperOpacity = mix(0.57, 0.70, overcast);
    }
    float thickness = seasonal(0.73, 0.97, 0.80, 0.60, 0.80) * mix(1.0, 1.47, overcast);
    float heightFade = smoothstep(0.025, 0.21, ray.y);
    float rear = heightFade > 0.001 ? cloudField(upperPlane, upperCutoff) : 0.0;
    vec2 volume = heightFade > 0.001 ? cloudVolume(ray, p, coverage, thickness, reflected) : vec2(0.0, 0.45);
    float cloud = volume.x;
    float litEdge = volume.y;
    vec3 shadow = mix(vec3(0.31, 0.39, 0.52), vec3(0.21, 0.26, 0.34), overcast);
    shadow = mix(shadow, vec3(0.43, 0.38, 0.47), dusk * (1.0 - overcast) * 0.68);
    vec3 cloudLit = mix(vec3(0.98, 0.98, 0.97), sunset * vec3(1.05, 1.25, 1.53),
        dusk * (0.56 + towardSun * 0.44));
    cloudLit = mix(cloudLit, vec3(0.39, 0.46, 0.55), overcast * 0.88);
    float rim = sqrt(cloud) * (1.0 - cloud) * pow(towardSun, 10.0) * daylight;
    float forwardLight = rim * mix(0.81, 0.24, overcast);
    vec3 clouds = mix(shadow, cloudLit, clamp(litEdge + forwardLight, 0.0, 1.0)) * mix(0.26, 1.0, daylight);
    clouds += rim * sunset * twilight * 0.27;

    sky = mix(sky, clouds, heightFade * clamp(cloud + (1.0 - cloud) * rear * upperOpacity, 0.0, 0.99));

    if (style == SEASON_NOBLE) {
        float forward = nobleCornetteShanksPhase(dot(ray, W_sun), 0.63);
        float scattered = 1.0 - exp(-forward * (0.84 + dusk));
        vec3 sunlight = mix(vec3(0.96, 0.90, 0.75), sunset, dusk * 0.75);
        sky = mix(sky, sunlight, scattered * daylight * (1.0 - overcast * 0.8) * (1.0 - cloud * 0.55));
    } else if (style == SEASON_STORM_CLOUDS) {
        sky = mix(sky, sky * vec3(0.52, 0.60, 0.70), overcast * cloud * heightFade);
    }
    float disc = smoothstep(0.99946, 0.99987, towardSun);
    float halo = pow(towardSun, 110.0) * 0.22 + pow(towardSun, 18.0) * dusk * 0.15;
    sky += vec3(1.0, 0.75 + 0.19 * (1.0 - dusk), 0.42 + (1.0 - dusk) * 0.5) * (disc + halo)
        * smoothstep(-0.055, 0.027, W_sun.y) * (1.0 - cloud * 0.82) * twilight * twilight;
    float moon = smoothstep(0.9989, 0.99952, max(0.0, dot(ray, W_moon)));
    sky += vec3(0.36, 0.47, 0.66) * moon * W_night * heightFade * (1.0 - cloud);
    float rainbowStrength = smoothstep(0.10, 0.54, wetness) * (1.0 - smoothstep(0.04, 0.27, precipitation))
        * smoothstep(0.02, 0.16, W_sun.y) * (1.0 - smoothstep(0.34, 0.59, W_sun.y));
    if (rainbowStrength > 0.01) {
        float ring = dot(ray, -W_sun);
        vec3 bands = 1.0 - smoothstep(vec3(0.001), vec3(0.013), abs(ring - vec3(0.738, 0.756, 0.774)));
        sky += bands * vec3(0.32, 0.24, 0.20) * rainbowStrength * heightFade * (1.0 - cloud * 0.65);
    }
    return clamp(sky, 0.0, 1.0);
}

void seasonSetup() {
    seasons = vec4(wf(109), wf(110), wf(111), wf(112));
    storm = wf(113);
    seasonTime = wf(116);
    overcast = wf(122);
    precipitation = wf(123);
    wetness = wf(124);
    cloudTime = wf(125);
}

vec3 seasonRay(vec2 uv) {
    vec3 origin = wv(100);
    return normalize(origin + uv.x * (wv(103) - origin) + uv.y * (wv(106) - origin));
}

#endif
