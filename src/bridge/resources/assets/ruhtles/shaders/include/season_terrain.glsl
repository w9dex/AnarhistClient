uniform sampler2D MaterialsSampler;

float exposedGround(vec3 p) {
    ivec2 column = ivec2(floor(p.xz - vec2(wf(117), wf(119))));
    if (any(lessThan(column, ivec2(0))) || any(greaterThanEqual(column, ivec2(128)))) return 0.0;
    vec2 height = round(texelFetch(MaterialsSampler, column, 0).ba * 255.0);
    float top = height.x + height.y * 256.0 + wf(118);
    return 1.0 - smoothstep(0.025, 0.13, abs(p.y + W_camera.y - top));
}

vec3 landMaterial(vec3 scene, vec3 p, float distance) {
    float green = smoothstep(0.013, 0.095, scene.g - max(scene.r * 0.83, scene.b * 1.13));
    float moisture = wetness * (1.0 - seasons.w) * (1.0 - smoothstep(24.0, 55.0, distance));
    if (green <= 0.0 && moisture <= 0.003) return scene;
    vec3 tiled = mod(p + W_camera, vec3(512.0));
    float patch = noise2(tiled.xz * 0.25 + tiled.y * 0.125);
    vec3 land = scene;
    if (green > 0.0) {
        vec3 foliage = seasonColor(mix(vec3(0.49, 0.72, 0.27), vec3(0.75, 0.82, 0.42), patch),
            mix(vec3(0.055, 0.39, 0.15), vec3(0.22, 0.50, 0.13), patch),
            mix(vec3(0.96, 0.33, 0.08), vec3(0.89, 0.67, 0.18), patch),
            vec3(0.57, 0.68, 0.72), vec3(0.28, 0.60, 0.20));
        float light = smoothstep(0.02, 0.72, luma(scene));
        vec3 surface = foliage * (0.22 + 1.0 * light + (patch - 0.5) * 0.12);
        land = mix(scene, surface, green * (0.83 - storm * 0.11));
    }
    if (moisture > 0.003) {
        float puddle = smoothstep(0.48, 0.69, patch) * (1.0 - green * 0.55);
        float grazing = pow(clamp(1.0 - abs(p.y) / max(distance, 1.0e-3), 0.0, 1.0), 6.0);
        vec3 wetLand = land * (0.69 - puddle * 0.13) + vec3(0.28, 0.34, 0.41) * puddle * grazing * 0.44;
        land = mix(land, wetLand, moisture * exposedGround(p));
    }
    return land;
}
