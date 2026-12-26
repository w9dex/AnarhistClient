#ifndef RUHTLES_WORLD_GLSL
#define RUHTLES_WORLD_GLSL

// The shared world params of the world post effects (WorldFx): the camera, the sky, the effect slots and the water
// map, plus the helpers to put pixels back into the world. Positions are relative to the camera, in blocks.

#ifndef RUHTLES_WORLD_CORE
uniform sampler2D DepthSampler;
#endif
uniform sampler2D WorldSampler;

float wf(int i) {
    vec4 t = texelFetch(WorldSampler, ivec2(i % 64, i / 64), 0);
    uvec4 b = uvec4(round(t * 255.0));
    return uintBitsToFloat((b.a << 24u) | (b.r << 16u) | (b.g << 8u) | b.b);
}

vec3 wv(int i) {
    return vec3(wf(i), wf(i + 1), wf(i + 2));
}

mat4 wm(int base) {
    mat4 m;
    for (int c = 0; c < 4; c++) m[c] = vec4(wf(base + c * 4), wf(base + c * 4 + 1), wf(base + c * 4 + 2), wf(base + c * 4 + 3));
    return m;
}

float slot(int s, int i) {
    return wf(128 + s * 32 + i);
}

vec3 slotColor(int s, int i) {
    return vec3(slot(s, i), slot(s, i + 1), slot(s, i + 2));
}

mat4 W_inverse;
mat4 W_matrix;
mat4 W_previous;
vec3 W_moved;
bool W_zeroToOne;
float W_time;
vec3 W_sun;
vec3 W_moon;
float W_night;
float W_rain;
float W_underwater;
vec3 W_camera;
vec3 W_grid;
float W_speed;
float W_skyLight;
vec3 W_fog;
float W_distance;
float W_dimension;
vec3 W_sky;
bool W_fixedSky;

void worldSetup() {
    W_inverse = wm(0);
    W_matrix = wm(16);
    W_previous = wm(32);
    W_moved = wv(48);
    W_zeroToOne = wf(51) > 0.5;
    W_time = wf(52);
    W_sun = wv(53);
    W_moon = wv(56);
    W_night = wf(59);
    W_rain = wf(60);
    W_underwater = wf(61);
    W_camera = wv(62);
    W_grid = wv(65);
    W_speed = wf(68);
    W_skyLight = wf(69);
    W_fog = wv(70);
    W_distance = wf(73);
    W_dimension = wf(74);
    W_sky = wv(75);
    W_fixedSky = wf(99) > 0.5;
}

#ifndef RUHTLES_WORLD_CORE
bool isSky(float d) {
    return d <= 0.0 || d >= 1.0;
}

float depthAt(vec2 uv) {
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 pixel = clamp(ivec2(uv * vec2(size)), ivec2(0), size - 1);
    return texelFetch(DepthSampler, pixel, 0).r;
}

vec3 toWorld(vec2 uv, float d) {
    float z = W_zeroToOne ? d : d * 2.0 - 1.0;
    vec4 p = W_inverse * vec4(uv * 2.0 - 1.0, z, 1.0);
    return p.xyz / p.w;
}

vec3 worldAt(vec2 uv) {
    return toWorld(uv, depthAt(uv));
}

vec3 viewDir(vec2 uv) {
    return normalize(toWorld(uv, 0.5));
}

// x and y on the screen, z the depth; w below zero when the point is behind the camera
vec4 project(vec3 p) {
    vec4 c = W_matrix * vec4(p, 1.0);
    if (c.w <= 0.01) return vec4(-1.0);
    vec3 n = c.xyz / c.w;
    return vec4(n.xy * 0.5 + 0.5, W_zeroToOne ? n.z : n.z * 0.5 + 0.5, 1.0);
}

#include <ruhtles:world_surface.glsl>

bool inWaterGrid(ivec2 column) {
    return all(greaterThanEqual(column, ivec2(0))) && all(lessThan(column, ivec2(64)));
}

float waterColumn(ivec2 column) {
    return inWaterGrid(column) ? wf(512 + column.y * 64 + column.x) : -9999.0;
}

// The water surface over this column, relative to the camera, or below -9000 when there is none.
float waterAt(vec3 p) {
    return waterColumn(ivec2(floor(p.xz - W_grid.xz)));
}

bool clipWaterAxis(float origin, float ray, inout float enter, inout float end) {
    if (abs(ray) < 1e-7) return origin >= 0.0 && origin < 64.0;
    vec2 t = (vec2(0.0, 64.0) - origin) / ray;
    enter = max(enter, min(t.x, t.y));
    end = min(end, max(t.x, t.y));
    return enter < end;
}

// The captured depth may belong to the bank or bed behind the translucent surface.
float visibleWaterDistance(vec3 ray, float distanceToScene) {
    float top = wf(98);
    if (top <= -9000.0 || ray.y >= -0.0001 || distanceToScene < 0.15) return -1.0;
    float enter = max(0.1, (top + 0.004) / ray.y);
    float end = min(distanceToScene + 0.025, (wf(97) - 0.004) / ray.y);
    if (enter >= end || !clipWaterAxis(-W_grid.x, ray.x, enter, end)
        || !clipWaterAxis(-W_grid.z, ray.z, enter, end)) return -1.0;

    float start = min(enter + 0.0001, end);
    vec2 at = ray.xz * start - W_grid.xz;
    ivec2 column = ivec2(floor(at));
    ivec2 stepDir = ivec2(sign(ray.xz));
    vec2 stepDistance = 1.0 / max(abs(ray.xz), vec2(1e-7));
    vec2 fraction = fract(at);
    vec2 next = start + mix(fraction, 1.0 - fraction, greaterThan(ray.xz, vec2(0.0))) * stepDistance;
    if (stepDir.x == 0) next.x = 1e8;
    if (stepDir.y == 0) next.y = 1e8;
    for (int i = 0; i < 128; i++) {
        if (!inWaterGrid(column)) break;
        float leave = min(min(next.x, next.y), end);
        float surface = waterColumn(column);
        if (surface > -9000.0) {
            float hit = surface / ray.y;
            if (hit >= enter && hit <= leave) return hit;
        }
        if (leave >= end) break;
        if (next.x <= next.y) {
            enter = next.x;
            next.x += stepDistance.x;
            column.x += stepDir.x;
        } else {
            enter = next.y;
            next.y += stepDistance.y;
            column.y += stepDir.y;
        }
    }
    return -1.0;
}

float screenWaterDistance(vec3 position, float capturedDistance, bool sky) {
    if (W_underwater >= 0.5 || capturedDistance < 1e-5 || wf(98) <= -9000.0) return -1.0;
    float sceneDistance = sky ? 128.0 : min(capturedDistance, 128.0);
    if (sceneDistance < 0.7) return -1.0;
    if (!sky && capturedDistance <= 128.0) {
        // Some render paths write the fluid surface into the main depth buffer.
        float surface = waterAt(position);
        if (surface > -9000.0 && abs(surface - position.y) < 0.12) return capturedDistance;
    }
    return visibleWaterDistance(position / capturedDistance, sceneDistance);
}


#endif

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float hash13(vec3 p3) {
    p3 = fract(p3 * 0.1031);
    p3 += dot(p3, p3.zyx + 31.32);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 hash33(vec3 p3) {
    p3 = fract(p3 * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yxx) * p3.zyx);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1, 0)), u.x), mix(hash12(i + vec2(0, 1)), hash12(i + vec2(1, 1)), u.x), u.y);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 u = f * f * (3.0 - 2.0 * f);
    float a = mix(mix(hash13(i), hash13(i + vec3(1, 0, 0)), u.x), mix(hash13(i + vec3(0, 1, 0)), hash13(i + vec3(1, 1, 0)), u.x), u.y);
    float b = mix(mix(hash13(i + vec3(0, 0, 1)), hash13(i + vec3(1, 0, 1)), u.x), mix(hash13(i + vec3(0, 1, 1)), hash13(i + vec3(1, 1, 1)), u.x), u.y);
    return mix(a, b, u.z);
}

float fbm2(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise2(p);
        p = mat2(1.6, 1.2, -1.2, 1.6) * p;
        a *= 0.5;
    }
    return v;
}

float fbm3(vec3 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise3(p);
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
        a *= 0.5;
    }
    return v;
}

// noise that changes from pixel to pixel, so steps of a march blend instead of banding
float pixelNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

#endif
