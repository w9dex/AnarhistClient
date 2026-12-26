#version 330
#extension GL_ARB_separate_shader_objects : require

// One shader for every 2D primitive. Shapes are signed distance fields evaluated together with their analytic
// gradient; the vertex shader hands over the exact local -> pixel jacobian of the instance, so the distance to the
// edge is converted to framebuffer pixels without screen space derivatives: the edge is a one pixel wide box filter
// at every GUI scale, rotation and skew, and stays stable on GPUs with coarse derivatives.
#define MODE_SHAPE 0
#define MODE_TEXTURE 1
#define MODE_TEXT 2
#define MODE_BLUR 3
#define MODE_ARC 4
#define MODE_SNOW 5
#define MODE_HAT 6
#define MODE_TRIANGLE 7
#define MODE_TRIANGLE_TEXTURE 8
#define MODE_MSDF 9

uniform sampler2D Sampler0;

layout(location = 0) in vec4 localUv;
layout(location = 1) in vec4 screen;
layout(location = 2) flat in vec4 shapeParams;
layout(location = 3) flat in vec4 radius;
layout(location = 4) flat in vec4 localPerPixel;
layout(location = 5) flat in vec4 clipRect;
layout(location = 6) flat in vec4 misc;
layout(location = 7) flat in uvec4 colors;
layout(location = 8) flat in vec4 clipRadius;

layout(location = 0) out vec4 fragColor;

vec4 unpackColor(uint c) {
    return vec4(float((c >> 16u) & 255u), float((c >> 8u) & 255u), float(c & 255u), float(c >> 24u)) / 255.0;
}

// distance and gradient to a box with a radius per corner: x = top left, y = top right, z = bottom right,
// w = bottom left, the y axis points down
vec3 roundedBox(vec2 p, vec2 b, vec4 r) {
    float corner = p.x > 0.0 ? (p.y > 0.0 ? r.z : r.y) : (p.y > 0.0 ? r.w : r.x);
    vec2 s = vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    vec2 w = abs(p) - b + corner;
    float g = max(w.x, w.y);
    vec2 q = max(w, 0.0);
    float l = length(q);
    if (g > 0.0) {
        return vec3(l - corner, s * q / max(l, 1.0e-6));
    }
    return vec3(g - corner, s * (w.x > w.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0)));
}

// local units covered by one framebuffer pixel along the gradient direction
float localPixel(vec2 gradient) {
    vec2 g = vec2(dot(localPerPixel.xy, gradient), dot(localPerPixel.zw, gradient));
    return max(length(g), 1.0e-6);
}

// coverage of a pixel by the inside of an edge at signed distance d (local units)
float edge(float d, vec2 gradient) {
    return clamp(0.5 - d / localPixel(gradient), 0.0, 1.0);
}

float clipCoverage() {
    vec2 center = (clipRect.xy + clipRect.zw) * 0.5;
    vec2 halfSize = max((clipRect.zw - clipRect.xy) * 0.5, vec2(0.0));
    vec2 p = screen.xy - center;
    vec4 radii = clipRadius;
    float r = min(p.x > 0.0 ? (p.y > 0.0 ? radii.z : radii.y) : (p.y > 0.0 ? radii.w : radii.x), min(halfSize.x, halfSize.y));
    vec2 w = abs(p) - halfSize + r;
    float d = min(max(w.x, w.y), 0.0) + length(max(w, 0.0)) - r;
    return clamp(0.5 - d * misc.w, 0.0, 1.0);
}

// Coverage of one side of a triangle: the edge a-b with the opposite corner c inside. Edges shared with a neighbour
// triangle of the same polygon are cut hard, so the pieces join without a seam; outer edges get the one pixel filter.
float triangleSide(vec2 p, vec2 a, vec2 b, vec2 c, bool smoothEdge) {
    vec2 e = b - a;
    float len = length(e);
    if (len < 1.0e-6) return 1.0;
    vec2 n = vec2(e.y, -e.x) / len;
    if (dot(c - a, n) > 0.0) n = -n;
    float d = dot(p - a, n);
    return smoothEdge ? edge(d, n) : (d <= 0.0 ? 1.0 : 0.0);
}

float triangleCoverage(vec2 p) {
    vec2 a = radius.xy;
    vec2 b = radius.zw;
    vec2 c = vec2(shapeParams.z, misc.y);
    int edges = int(misc.z + 0.5);
    return triangleSide(p, a, b, c, (edges & 1) != 0) * triangleSide(p, b, c, a, (edges & 2) != 0) * triangleSide(p, c, a, b, (edges & 4) != 0);
}

vec4 shapeColor(vec2 local, vec2 halfSize) {
    vec2 t = clamp(local / max(halfSize, vec2(1.0e-6)) * 0.5 + 0.5, 0.0, 1.0);
    vec4 top = mix(unpackColor(colors.x), unpackColor(colors.y), t.x);
    vec4 bottom = mix(unpackColor(colors.w), unpackColor(colors.z), t.x);
    return mix(top, bottom, t.y);
}

// ---------------------------------------------------------------------------------------------- snow and hats

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1.0, 0.0)), u.x), mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), u.x), u.y);
}

// two octaves are enough for fur and the ragged edge of a clump at these sizes
float fbm(vec2 p) {
    return valueNoise(p) * 0.65 + valueNoise(p * 2.13 + 17.0) * 0.35;
}

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

// A six-armed ice crystal in the unit circle: the plane is folded into one twelfth (a 30 degree wedge mirrored),
// so one arm with its side branches, a plate in the middle and a bead at the tip draw all six. The seed picks how
// long the branches are, whether the plate is solid or a ring and how thick the arms are, no two flakes alike.
float crystal(vec2 p, float seed) {
    const float SECTOR = 1.04719755;
    float r = length(p);
    float a = atan(p.y, p.x);
    a = mod(a + SECTOR * 0.5, SECTOR) - SECTOR * 0.5;
    vec2 q = r * vec2(cos(a), abs(sin(a)));
    float h1 = fract(seed * 7.13);
    float h2 = fract(seed * 13.71);
    float h3 = fract(seed * 29.37);
    float h4 = fract(seed * 53.11);
    float w = 0.045 + 0.035 * h3;
    float d = segment(q, vec2(0.0), vec2(0.84, 0.0)) - w;
    vec2 dir = vec2(0.5, 0.8660254);
    float b1 = 0.26 + 0.14 * h1;
    float b2 = 0.54 + 0.12 * h2;
    d = min(d, segment(q, vec2(b1, 0.0), vec2(b1, 0.0) + dir * (0.16 + 0.24 * h2)) - w * 0.85);
    d = min(d, segment(q, vec2(b2, 0.0), vec2(b2, 0.0) + dir * (0.08 + 0.17 * h1)) - w * 0.7);
    if (h4 > 0.45) d = min(d, segment(q, vec2(0.72, 0.0), vec2(0.72, 0.0) + dir * 0.09) - w * 0.6);
    // the hexagonal plate: its corners point along the arms
    float plate = dot(q, vec2(0.8660254, 0.5)) - (0.13 + 0.11 * h3);
    d = min(d, h4 > 0.6 ? abs(plate + w * 0.6) - w * 0.6 : plate);
    if (h1 > 0.5) d = min(d, length(q - vec2(0.84, 0.0)) - w * 1.7);
    return d;
}

// Premultiplied layer over premultiplied color.
vec4 over(vec4 below, vec3 rgb, float alpha) {
    return vec4(rgb * alpha + below.rgb * (1.0 - alpha), alpha + below.a * (1.0 - alpha));
}

// A snowflake in a square quad, halfSize.x is its radius. localUv.z = seed (below 0.42 a soft clump, above it a
// crystal), localUv.w = how far out of focus it is (0 sharp, 1 a wide bokeh disc), radius.x = glint, radius.y = the
// turn of the crystal's facets.
vec4 snowflake(vec2 local, vec2 halfSize, float pixel) {
    float seed = localUv.z;
    float blur = clamp(localUv.w, 0.0, 1.0);
    // the quad may be bigger than the flake to make room for the glint, radius.z is the flake against it
    float flake = halfSize.x * (radius.z > 0.0 ? radius.z : 1.0);
    vec2 p = local / flake;
    float px = pixel / flake;
    float r = length(p);
    vec4 tint = unpackColor(colors.x);
    float soft = max(px, blur * 0.45);
    vec3 icy = tint.rgb * vec3(0.80, 0.89, 1.0);
    float alpha;
    vec3 rgb;
    if (seed < 0.42 || blur > 0.5) {
        // a clump of crystals, or any flake far out of focus: a round body with a ragged edge that softens into a
        // bokeh disc, a lit core and a faint brighter rim like a real out of focus highlight
        float ragged = (fbm(p * 3.2 + seed * 91.0) - 0.5) * 0.22 * (1.0 - blur);
        float body = 1.0 - smoothstep(0.62 - soft, 0.62 + soft, r + ragged);
        float core = exp(-r * r * 7.0);
        float rim = blur * smoothstep(0.30, 0.6, r) * body * 0.35;
        alpha = body * mix(0.62 + 0.38 * core, 0.42, blur) + rim;
        rgb = mix(icy, tint.rgb, clamp(core + blur * 0.6, 0.0, 1.0));
    } else {
        float d = crystal(p / 0.92, seed) * 0.92;
        float body = 1.0 - smoothstep(-soft, soft, d);
        // light caught along the middle of the arms, a little shimmer turning with the facets
        float spine = 1.0 - smoothstep(0.0, 0.06, abs(d + 0.035));
        float facet = 0.5 + 0.5 * sin(atan(p.y, p.x) * 6.0 + radius.y * 6.2831);
        float glow = exp(-max(d, 0.0) * 16.0) * 0.22 * (1.0 - blur);
        alpha = max(body, glow);
        rgb = mix(icy, tint.rgb, 0.45 + 0.55 * exp(-r * r * 5.0));
        rgb += vec3(0.25) * spine * facet * body;
    }
    // a four point glint, sometimes, as a crystal turns to the light
    float glint = radius.x;
    if (glint > 0.0) {
        vec2 a = abs(p);
        float star = exp(-a.x * 26.0) * exp(-a.y * 3.2) + exp(-a.y * 26.0) * exp(-a.x * 3.2);
        star = star * glint + exp(-r * r * 30.0) * glint * 0.8;
        alpha = max(alpha, star);
        rgb = mix(rgb, vec3(1.0), clamp(star, 0.0, 1.0));
    }
    return vec4(min(rgb, vec3(1.0)), tint.a * clamp(alpha, 0.0, 1.0));
}

// Fluffy white fur at p, shaded by a soft light from the upper left; n is how the surface leans along x and y.
vec3 fur(vec2 p, vec2 n) {
    float tuft = fbm(p * 15.0);
    float fine = valueNoise(p * 42.0);
    vec3 lit = vec3(1.0, 0.99, 0.97);
    vec3 shadow = vec3(0.70, 0.76, 0.88);
    float light = clamp(0.62 - n.x * 0.32 - n.y * 0.42, 0.0, 1.0);
    vec3 c = mix(shadow, lit, light);
    return c * (0.86 + 0.1 * tuft + 0.06 * fine);
}

// A Santa hat in a square quad: the red cone bends over and droops, a white fur brim and a pompom at the tip.
// localUv.z = how far the tip swings (-1 .. 1), colors.x = the red of the cloth.
vec4 santaHat(vec2 local, vec2 halfSize, float pixel) {
    vec2 p = local / halfSize.y;
    float px = pixel / halfSize.y;
    float sway = clamp(localUv.z, -1.5, 1.5);
    vec4 tint = unpackColor(colors.x);
    vec3 cloth = tint.rgb;

    // the spine of the cone, a quadratic curve from the middle of the brim to the tip that hangs off to the right
    vec2 p0 = vec2(-0.04, 0.50);
    vec2 p1 = vec2(0.04 + sway * 0.12, -1.02);
    vec2 p2 = vec2(0.70 + sway * 0.10, -0.16 + abs(sway) * 0.05 - sway * 0.10);
    float best = 1.0e9;
    float bestT = 0.0;
    float bestSide = 0.0;
    for (int i = 0; i <= 28; i++) {
        float t = float(i) / 28.0;
        vec2 c = mix(mix(p0, p1, t), mix(p1, p2, t), t);
        float w = mix(0.66, 0.06, pow(t, 0.72));
        float d = length(p - c) - w;
        if (d < best) {
            best = d;
            bestT = t;
            vec2 tangent = normalize(mix(p1 - p0, p2 - p1, t));
            bestSide = dot(p - c, vec2(-tangent.y, tangent.x)) / w;
        }
    }
    vec2 tip = p2;

    // cloth: a cylinder lit from the upper left, darker towards the bent tip, a soft fold where it bends, and the
    // shadow of the brim and the pompom falling on it
    float side = clamp(bestSide, -1.0, 1.0);
    float roundness = sqrt(max(1.0 - side * side, 0.0));
    float light = clamp(0.35 + 0.55 * roundness - side * 0.25, 0.0, 1.0);
    vec3 red = cloth * (0.45 + 0.75 * light);
    red = mix(red, cloth * 0.35, smoothstep(0.55, 1.0, bestT) * 0.45);
    float fold = exp(-pow((bestT - 0.62) * 9.0, 2.0)) * smoothstep(-0.2, 0.6, side);
    red *= 1.0 - 0.28 * fold;
    red += vec3(0.16, 0.06, 0.06) * pow(max(roundness - side * 0.6, 0.0), 6.0);
    red *= 1.0 - 0.45 * smoothstep(0.18, 0.44, p.y);
    red *= 1.0 - 0.35 * exp(-pow(length(p - tip - vec2(0.02, 0.14)) * 4.5, 2.0));
    // a fine weave
    red *= 0.94 + 0.06 * valueNoise(p * vec2(60.0, 18.0));
    // nothing of the cloth shows under the brim
    best = max(best, p.y - 0.66);
    float clothCov = 1.0 - smoothstep(-px, px, best);
    vec4 color = vec4(red * clothCov, clothCov);

    // the brim: a fat rounded band with tufts breaking up its edge
    vec2 bc = p - vec2(0.0, 0.62);
    vec2 bh = vec2(0.80, 0.19);
    vec2 bw = abs(bc) - bh + 0.19;
    float brim = min(max(bw.x, bw.y), 0.0) + length(max(bw, 0.0)) - 0.19;
    brim -= (fbm(p * 9.0) - 0.45) * 0.09;
    float brimCov = 1.0 - smoothstep(-px * 1.2, px * 1.2, brim);
    vec3 brimColor = fur(p, vec2(bc.x / bh.x * 0.6, bc.y / bh.y));
    color = over(color, brimColor, brimCov);

    // the pompom
    vec2 pc = p - tip - vec2(0.03, 0.03);
    float ball = length(pc) - 0.19 - (fbm(pc * 11.0 + 5.0) - 0.45) * 0.07;
    float ballCov = 1.0 - smoothstep(-px * 1.2, px * 1.2, ball);
    vec3 ballColor = fur(p * 1.3 + 3.0, pc / 0.19);
    ballColor += vec3(0.12) * exp(-pow(length(pc + vec2(0.07, 0.08)) * 9.0, 2.0));
    color = over(color, ballColor, ballCov);

    if (color.a <= 0.0) return vec4(0.0);
    return vec4(min(color.rgb / color.a, vec3(1.0)), color.a * tint.a);
}

void main() {
    int mode = int(misc.x + 0.5);
    vec2 local = localUv.xy;
    vec2 halfSize = shapeParams.xy;
    float border = shapeParams.z;
    float softness = shapeParams.w;

    // no early discard: the text path below still needs derivatives from all four pixels of the quad
    float clip = clipCoverage();

    if (mode == MODE_MSDF) {
        vec2 texCoord = localUv.zw;
        vec2 unitRange = vec2(misc.y) / vec2(textureSize(Sampler0, 0));
        float screenPxRange = max(0.5 * dot(unitRange, vec2(1.0) / max(fwidth(texCoord), vec2(1.0e-6))), 1.0);
        vec3 field = texture(Sampler0, texCoord).rgb;
        float distance = max(min(field.r, field.g), min(max(field.r, field.g), field.b)) - 0.5;
        float coverage = clamp(distance * screenPxRange + 0.5, 0.0, 1.0);
        vec4 color = unpackColor(colors.x);
        float alpha = color.a * coverage * clip;
        if (alpha <= 0.0) {
            discard;
        }
        fragColor = vec4(color.rgb, alpha);
        return;
    }

    if (mode == MODE_TEXT) {
        vec2 texCoord = localUv.zw;
        float weight = misc.y;
        float threshold = 0.5 - weight;
        // each sample covers a quarter of the pixel, so its edge only needs to be half a pixel wide
        float width = max(max(fwidth(texture(Sampler0, texCoord).a), 1.0e-4) * 0.5, softness);
        vec2 dx = dFdx(texCoord);
        vec2 dy = dFdy(texCoord);

        // 4 samples on a rotated grid inside the pixel, keeps thin strokes of small text from breaking up
        float coverage = smoothstep(threshold - width, threshold + width, texture(Sampler0, texCoord + dx * 0.125 + dy * 0.375).a);
        coverage += smoothstep(threshold - width, threshold + width, texture(Sampler0, texCoord - dx * 0.375 + dy * 0.125).a);
        coverage += smoothstep(threshold - width, threshold + width, texture(Sampler0, texCoord + dx * 0.375 - dy * 0.125).a);
        coverage += smoothstep(threshold - width, threshold + width, texture(Sampler0, texCoord - dx * 0.125 - dy * 0.375).a);

        vec4 color = unpackColor(colors.x);
        float alpha = color.a * coverage * 0.25 * clip;
        if (alpha <= 0.0) {
            discard;
        }
        fragColor = vec4(color.rgb, alpha);
        return;
    }

    if (mode == MODE_SNOW || mode == MODE_HAT) {
        // drawn without skew, one isotropic pixel size is exact enough
        float pixel = sqrt(abs(localPerPixel.x * localPerPixel.w - localPerPixel.z * localPerPixel.y));
        vec4 fx = mode == MODE_SNOW ? snowflake(local, halfSize, pixel) : santaHat(local, halfSize, pixel);
        float fxAlpha = fx.a * clip;
        if (fxAlpha <= 0.002) {
            discard;
        }
        fragColor = vec4(fx.rgb, fxAlpha);
        return;
    }

    vec4 color;
    float coverage;

    if (mode == MODE_TRIANGLE || mode == MODE_TRIANGLE_TEXTURE) {
        color = unpackColor(colors.x);
        if (mode == MODE_TRIANGLE_TEXTURE) color *= texture(Sampler0, localUv.zw);
        float triangleAlpha = color.a * triangleCoverage(local) * clip;
        if (triangleAlpha <= 0.0) {
            discard;
        }
        fragColor = vec4(color.rgb, triangleAlpha);
        return;
    }

    if (mode == MODE_ARC) {
        // ring part with round caps, angles start at the top and go clockwise; halfSize.x is the outer radius
        float start = localUv.z;
        float sweep = localUv.w;
        float thickness = border;
        float ringRadius = halfSize.x - thickness * 0.5;
        float aperture = min(sweep * 0.5, 3.14159265);
        float middle = start + aperture;
        vec2 toMiddle = vec2(sin(middle), -cos(middle));
        vec2 along = vec2(cos(middle), sin(middle));
        vec2 p = vec2(abs(dot(local, along)), dot(local, toMiddle));
        vec2 sc = vec2(sin(aperture), cos(aperture));
        float d = (sc.y * p.x > sc.x * p.y ? length(p - sc * ringRadius) : abs(length(p) - ringRadius)) - thickness * 0.5;
        // arcs are drawn without skew, one isotropic pixel size is exact enough for them
        float pixel = sqrt(abs(localPerPixel.x * localPerPixel.w - localPerPixel.z * localPerPixel.y));
        coverage = clamp(0.5 - d / max(pixel, 1.0e-6), 0.0, 1.0);
        color = unpackColor(colors.x);
    } else {
        color = shapeColor(local, halfSize);
        if (mode == MODE_TEXTURE) {
            color *= texture(Sampler0, localUv.zw);
        } else if (mode == MODE_BLUR) {
            color *= vec4(texture(Sampler0, screen.zw).rgb, 1.0);
        }

        vec3 box = roundedBox(local, halfSize, radius);
        float d = box.x;
        vec2 gradient = box.yz;
        if (border > 0.0) {
            float centered = d + border * 0.5;
            d = abs(centered) - border * 0.5;
            if (centered < 0.0) gradient = -gradient;
        }

        if (softness > 0.0) {
            // never sharper than the pixel grid, a tiny softness would alias like a hard edge
            float soft = max(softness, localPixel(gradient) * 0.5);
            coverage = 1.0 - smoothstep(-soft, soft, d);
            if (border < 0.0) coverage *= clamp(d / localPixel(gradient) + 0.5, 0.0, 1.0);
        } else {
            coverage = edge(d, gradient);
        }
    }

    float alpha = color.a * coverage * clip;
    if (alpha <= 0.0) {
        discard;
    }
    fragColor = vec4(color.rgb, alpha);
}
