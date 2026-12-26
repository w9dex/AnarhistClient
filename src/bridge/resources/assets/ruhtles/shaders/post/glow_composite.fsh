#version 330
#extension GL_ARB_separate_shader_objects : require

// Puts the shader ESP together, the result is laid over the world by the game like the vanilla outline:
//   a crisp bright edge on the silhouette,
//   a close glow and a wide soft glow around it, strongest right at the edge,
//   a faint fill of the body in its color, with a brighter rim just inside the edge.
// Strength, reach, fill and edge come from the params texture the Glow module writes.

uniform sampler2D MaskSampler;
uniform sampler2D SmallSampler;
uniform sampler2D WideSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 MaskSize;
    vec2 SmallSize;
    vec2 WideSize;
    vec2 ParamsSize;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec4 p = texelFetch(ParamsSampler, ivec2(0, 0), 0);
    float strength = p.r * 2.0;
    float fill = p.b;
    float edgeAmount = p.a;

    vec2 texel = 1.0 / MaskSize;
    vec4 mask = texture(MaskSampler, texCoord);
    float inside = mask.a;
    // the edge: where the coverage changes between neighbours, two texels wide
    float around = 0.0;
    vec3 edgeColor = mask.rgb * mask.a;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec4 s = texture(MaskSampler, texCoord + vec2(x, y) * texel * 1.5);
            around += s.a;
            edgeColor += s.rgb * s.a;
        }
    }
    around /= 9.0;
    float edge = clamp(abs(inside - around) * 4.0, 0.0, 1.0);
    edgeColor = around > 1e-3 ? edgeColor / (around * 9.0 + inside) : vec3(1.0);

    vec4 small = texture(SmallSampler, texCoord);
    vec4 wide = texture(WideSampler, texCoord);
    vec3 glowColor = small.a + wide.a > 1e-4 ? (small.rgb * small.a + wide.rgb * wide.a) / (small.a + wide.a) : edgeColor;
    // outside the body the glow falls off from the edge; inside it is held back so the body stays readable
    float outside = 1.0 - inside;
    float glow = (pow(small.a, 0.7) * 0.9 + pow(wide.a, 0.8) * 0.75) * strength;
    float glowOut = glow * outside;
    // an inner rim: the part of the body close to its edge
    float rim = clamp((1.0 - small.a) * inside * 2.2, 0.0, 1.0);

    vec3 color = glowColor;
    float alpha = clamp(glowOut, 0.0, 1.0);
    // the fill and the rim inside the body
    float body = inside * (fill * 0.6 + rim * 0.55 * strength);
    alpha = max(alpha, body);
    // the crisp edge on top, a little whiter than the color
    float line = edge * edgeAmount;
    color = mix(color, mix(edgeColor, vec3(1.0), 0.35), line);
    alpha = max(alpha, line);
    fragColor = vec4(color, clamp(alpha, 0.0, 1.0));
}
