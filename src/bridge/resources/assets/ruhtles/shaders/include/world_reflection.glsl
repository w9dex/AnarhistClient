#ifndef RUHTLES_WORLD_REFLECTION_GLSL
#define RUHTLES_WORLD_REFLECTION_GLSL

vec3 reflectionSky(vec3 direction) {
    float up = clamp(direction.y, 0.0, 1.0);
    return mix(W_fog, W_sky, smoothstep(0.0, 0.4, up)) * mix(1.0, 0.25, W_night);
}

float reflectionEdge(vec2 uv) {
    vec2 edge = min(uv, 1.0 - uv);
    return smoothstep(0.0, 0.08, min(edge.x, edge.y));
}

// Accept a crossing from the front of a surface. A silhouette can jump between unrelated depths.
vec3 traceReflection(vec3 origin, vec3 direction, float maxDistance) {
    float stepLength = 0.22;
    float traveled = 0.0;
    vec3 front = origin;
    float frontDepth = 0.0;
    bool hasFront = false;
    for (int i = 0; i < 28; i++) {
        traveled += stepLength;
        if (traveled > maxDistance) break;
        vec3 at = origin + direction * traveled;
        vec4 q = project(at);
        if (q.w < 0.0 || !onScreen(q.xy)) break;
        float depth = depthAt(q.xy);
        if (isSky(depth)) {
            hasFront = false;
        } else {
            float surface = length(toWorld(q.xy, depth));
            float behind = length(at) - surface;
            if (behind <= 0.0) {
                front = at;
                frontDepth = surface;
                hasFront = true;
            } else if (hasFront && behind <= stepLength + 0.2 && abs(frontDepth - surface) <= stepLength + 0.3) {
                vec3 a = front;
                vec3 b = at;
                for (int k = 0; k < 5; k++) {
                    vec3 midpoint = (a + b) * 0.5;
                    vec4 mq = project(midpoint);
                    if (mq.w < 0.0 || !onScreen(mq.xy)) return vec3(0.0);
                    float md = depthAt(mq.xy);
                    if (isSky(md)) return vec3(0.0);
                    if (length(midpoint) > length(toWorld(mq.xy, md))) b = midpoint;
                    else a = midpoint;
                }
                vec4 hq = project(b);
                if (hq.w < 0.0 || !onScreen(hq.xy)) return vec3(0.0);
                float hd = depthAt(hq.xy);
                if (isSky(hd)) return vec3(0.0);
                float gap = length(b) - length(toWorld(hq.xy, hd));
                return vec3(hq.xy, reflectionEdge(hq.xy) * (1.0 - smoothstep(0.06, 0.25, gap)));
            } else {
                hasFront = false;
            }
        }
        stepLength *= 1.18;
    }
    return vec3(0.0);
}

#endif
