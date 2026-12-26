#version 330
#extension GL_ARB_separate_shader_objects : require

// The shader 3D box of the ESP: a glass prism around the hitbox. The vertex colors already run from the bottom color
// up to the top color; on top of that gradient a domain warped noise flows upwards like smoke in a tube, a film grain
// shimmers, a scan band climbs, sparks rise, and the edges are a crisp line whose brightness runs along it as noise.

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 data;
layout(location = 2) in vec3 local;

layout(location = 0) out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    mat2 turn = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 5; i++) {
        v += a * vnoise(p);
        p = turn * p * 2.03 + vec2(17.1, 9.2);
        a *= 0.5;
    }
    return v;
}

void main() {
    float time = abs(data.x);
    bool outlined = data.x >= 0.0;
    float level = floor(data.y * 0.5);
    float height = data.y - level * 2.0;
    float strength = level / 10.0;

    bool side = local.y > 0.0;
    // where on the face, 0..1 both ways, and the spot in noise space: around the box and up it, seamless over the sides
    vec2 uv = side ? vec2(local.x * 0.5 + 0.5, height) : local.xz * 0.5 + 0.5;
    vec2 p = side ? vec2((floor(local.z * 4.0 + 0.5) + uv.x) * 0.6, height * 1.8) : uv * 0.6 + vec2(height * 7.3, 0.0);

    // distance to the nearest edge of the face in screen pixels
    vec2 px = max(fwidth(uv), vec2(1.0e-5));
    vec2 edge2 = min(uv, 1.0 - uv) / px;
    float edge = min(edge2.x, edge2.y);

    vec3 base = vertexColor.rgb;
    vec3 hot = min(base * 1.7 + vec3(0.18), vec3(1.0));

    // smoke rising in the tube: noise warped by noise, scrolling up
    vec2 q = vec2(fbm(p * 2.0 + vec2(0.0, -time * 0.35)), fbm(p * 2.0 + vec2(5.2, -time * 0.45)));
    float smoke = fbm(p * 2.6 + q * 1.8 + vec2(0.0, -time * 0.6));
    smoke = smoothstep(0.25, 0.85, smoke);

    // the gradient itself: dense at the feet, thinning upward, the noise eats into it
    float profile = side ? mix(0.62, 0.14, smoothstep(0.0, 1.0, height)) : (height < 0.5 ? 0.5 : 0.18);
    float fillA = profile * mix(1.0, 0.35 + 1.15 * smoke, strength);
    vec3 fill = mix(base, hot, smoke * (0.35 + 0.65 * strength));

    // film grain over the gradient, a new pattern every frame
    float grain = hash(gl_FragCoord.xy + fract(time * 13.7) * 91.0) - 0.5;
    fill += grain * 0.16 * strength;
    fillA *= 1.0 + grain * 0.5 * strength;

    // light gathers along the edges inside the glass
    float rim = exp(-edge / 9.0) * 0.55 + exp(-edge / 2.5) * 0.35;

    // a band of light climbing the sides, then a fresh one
    float band = 0.0;
    if (side) {
        float y = fract(time * 0.32);
        float d = (height - y) * 9.0;
        band = exp(-d * d) * smoothstep(0.0, 0.15, y) * smoothstep(1.0, 0.8, y);
        band *= 0.6 + 0.4 * vnoise(vec2(p.x * 6.0, time * 2.0));
    }

    // sparks rising through the box
    float spark = 0.0;
    if (side) {
        vec2 cell = vec2(p.x * 9.0, p.y * 9.0 - time * 1.4);
        vec2 id = floor(cell);
        float seed = hash(id);
        if (seed > 0.86) {
            vec2 c = fract(cell) - vec2(hash(id + 3.1), hash(id + 7.7)) * 0.6 - 0.2;
            float twinkle = 0.5 + 0.5 * sin(time * 6.0 + seed * 40.0);
            spark = smoothstep(0.09, 0.0, length(c)) * twinkle * (1.0 - height * 0.6);
        }
    }

    // the outline: a crisp core with a soft halo, its brightness flowing along the edge as noise
    float line = 0.0;
    float halo = 0.0;
    if (outlined) {
        float along = side ? (edge2.x < edge2.y ? p.y * 2.2 : p.x * 2.2) : p.x * 2.2 + p.y * 2.2;
        float pulse = fbm(vec2(along * 3.0 - time * 1.3, time * 0.25));
        pulse = mix(1.0, 0.45 + 1.1 * smoothstep(0.3, 0.75, pulse), strength);
        line = (1.0 - smoothstep(1.0, 2.0, edge)) * pulse;
        halo = exp(-edge / 4.0) * 0.5 * pulse;
    }

    vec3 color = fill * fillA + hot * (rim * 0.8 + band * 0.7 + spark * 1.4 + halo) + mix(hot, vec3(1.0), 0.45) * line;
    float alpha = clamp(fillA + rim * 0.55 + band * 0.45 + spark + halo + line, 0.0, 1.0);
    if (alpha < 0.003) discard;
    // straight alpha out of premultiplied light
    fragColor = vec4(min(color / alpha, vec3(1.0)), alpha * vertexColor.a);
}
