#version 330
#extension GL_ARB_separate_shader_objects : require

// Waves that bend the picture: up to six rings, standing in the air or lying on the ground (an ellipse on screen).
// Each ring takes two pixels of the params texture: x and y in two channels each for precision, then the radius
// (in screen heights over 1.25), the strength, the ellipse (height over width) and the lens amount, see RippleFx.
//  - lens 0: a ripple, the picture is pushed out in front of the ring and pulled in behind it
//  - lens > 0: a heavy glass lens, the inside is magnified, the border breaks the picture hard and the outside is
//    dragged towards the ring

uniform sampler2D InSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 ParamsSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float aspect = OutSize.x / OutSize.y;
    vec2 offset = vec2(0.0);
    // how far the colors split, a ripple splits with its whole offset, a lens only a little
    vec2 split = vec2(0.0);
    float light = 0.0;
    for (int i = 0; i < 6; i++) {
        vec4 a = texelFetch(ParamsSampler, ivec2(i * 2, 0), 0);
        vec4 b = texelFetch(ParamsSampler, ivec2(i * 2 + 1, 0), 0);
        float strength = b.g;
        if (strength <= 0.001) continue;
        // stored as (uv + 1) / 3, so a center below or beside the picture still fits
        vec2 center = vec2(a.r + a.g / 255.0, a.b + a.a / 255.0) * 3.0 - 1.0;
        float radius = max(b.r * 1.25, 1.0e-4);
        float ratio = max(b.b, 0.02);
        float lens = b.a * 2.0;
        // in screen heights, the ellipse stretched back into a circle
        vec2 delta = (texCoord - center) * vec2(aspect, 1.0);
        vec2 circle = vec2(delta.x, delta.y / ratio);
        float dist = length(circle);
        // outwards on screen, back in the ellipse
        vec2 dir = dist > 1e-5 ? vec2(circle.x, circle.y * ratio) / dist : vec2(0.0);

        if (lens > 0.001) {
            float d = dist / radius;
            // inside: a magnifying lens, every pixel reads from closer to the middle
            float inside = d < 1.0 ? (1.0 - d * d) : 0.0;
            float magnify = -dist * inside * 0.55;
            // the border: a hard fold, the picture is torn outwards just inside it and inwards just outside
            float x = (d - 1.0) / 0.18;
            float fold = -x * exp(-x * x) * radius * 0.42;
            // outside: dragged towards the ring, fading with the distance
            float outside = d > 1.0 ? -exp(-(d - 1.0) * 2.2) * (d - 1.0) * radius * 0.5 : 0.0;
            float amount = (magnify + fold + outside) * lens * strength;
            vec2 shift = dir / vec2(aspect, 1.0) * amount;
            offset += shift;
            split += shift * 0.22 + dir / vec2(aspect, 1.0) * exp(-x * x) * radius * 0.02 * lens * strength;
            light += exp(-x * x) * strength * 0.7;
        } else {
            float width = 0.012 + radius * 0.16;
            float x = (dist - radius) / width;
            // pushed out in front of the ring, pulled in behind it
            float wave = -x * exp(-x * x);
            vec2 shift = dir / vec2(aspect, 1.0) * wave * strength * (0.012 + radius * 0.05);
            offset += shift;
            split += shift * 0.3;
            light += exp(-x * x) * strength;
        }
    }
    vec3 color;
    color.r = texture(InSampler, texCoord + offset + split).r;
    color.g = texture(InSampler, texCoord + offset).g;
    color.b = texture(InSampler, texCoord + offset - split).b;
    color += light * 0.05;
    fragColor = vec4(color, 1.0);
}
