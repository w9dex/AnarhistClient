#version 330
#extension GL_ARB_separate_shader_objects : require

// One instance per primitive: the unit quad (Corner, per vertex) is stretched over the primitive here, so the CPU
// writes one 144 byte record per shape instead of four transformed vertices.

layout(std140) uniform Projection {
    mat4 ProjMat;
};

#define MODE_TEXT 2
#define MODE_ARC 4
#define MODE_SNOW 5
#define MODE_HAT 6
#define MODE_MSDF 9

// per vertex
layout(location = 0) in vec2 Corner;
// per instance
layout(location = 1) in vec4 Frame0;  // xy = center on screen (GUI units), zw = half size (local units)
layout(location = 2) in vec4 Frame1;  // xy = local x axis on screen, zw = local y axis on screen (GUI units per local unit)
layout(location = 3) in vec4 Radius;  // corners: top left, top right, bottom right, bottom left
layout(location = 4) in vec4 Params;  // x = border, y = softness, z = mode, w = text weight
layout(location = 5) in vec4 UV;      // texture rect u0 v0 u1 v1, for arcs: start, sweep (radians)
layout(location = 6) in vec4 Clip;       // clip rect on screen x0 y0 x1 y1 (GUI units)
layout(location = 7) in vec4 ClipRadius; // clip corners: top left, top right, bottom right, bottom left
layout(location = 8) in vec4 Extra;      // x = framebuffer pixels per GUI unit, y = triangle edges that get anti-aliased
layout(location = 9) in uvec4 Colors;    // 0xAARRGGBB: top left, top right, bottom right, bottom left

layout(location = 0) out vec4 localUv;              // xy = local position, zw = texture coordinate (arc angles)
layout(location = 1) out vec4 screen;               // xy = GUI position, zw = framebuffer uv
layout(location = 2) flat out vec4 shapeParams;     // xy = half size, z = border, w = softness
layout(location = 3) flat out vec4 radius;
layout(location = 4) flat out vec4 localPerPixel;   // inverse of the local -> framebuffer pixel jacobian, columns
layout(location = 5) flat out vec4 clipRect;
layout(location = 6) flat out vec4 misc;            // x = mode, y = weight, z = triangle edges, w = pixels per GUI unit
layout(location = 7) flat out uvec4 colors;
layout(location = 8) flat out vec4 clipRadius;

void main() {
    vec2 axisX = Frame1.xy;
    vec2 axisY = Frame1.zw;
    vec2 halfSize = Frame0.zw;
    float pixels = Extra.x;
    int mode = int(Params.z + 0.5);

    // jacobian local -> framebuffer pixels, its inverse turns screen space gradients back into local units
    mat2 toPixels = mat2(axisX, axisY) * pixels;
    float det = toPixels[0][0] * toPixels[1][1] - toPixels[1][0] * toPixels[0][1];
    mat2 inv = abs(det) > 1.0e-12 ? inverse(toPixels) : mat2(0.0);

    // anti-aliasing needs about a pixel outside the edge, measured in this primitive's own units, so shapes that
    // are scaled down hard by a transform keep their soft edge instead of being cut off at the quad
    vec2 pad = vec2(0.0);
    if (mode != MODE_TEXT && mode != MODE_MSDF) {
        // local extent of one framebuffer pixel, whatever the rotation or skew
        vec2 pixelInLocal = abs(inv[0]) + abs(inv[1]);
        pad = Params.yy + pixelInLocal * 1.25;
    }

    vec2 local = Corner * (halfSize + pad);
    vec2 position = Frame0.xy + axisX * local.x + axisY * local.y;
    gl_Position = ProjMat * vec4(position, 0.0, 1.0);

    vec2 t = local / max(halfSize, vec2(1.0e-6)) * 0.5 + 0.5;
    // arcs, snowflakes and hats read UV as plain numbers, the same over the whole quad
    vec2 uv = mode == MODE_ARC || mode == MODE_SNOW || mode == MODE_HAT ? UV.xy : mix(UV.xy, UV.zw, t);

    localUv = vec4(local, uv);
    // same mapping as the vanilla screenquad, so a copy of the screen lines up on every backend
    screen = vec4(position, gl_Position.xy / gl_Position.w * 0.5 + 0.5);
    shapeParams = vec4(halfSize, Params.xy);
    radius = Radius;
    localPerPixel = vec4(inv[0], inv[1]);
    clipRect = Clip;
    misc = vec4(Params.z, Params.w, Extra.y, pixels);
    clipRadius = ClipRadius;
    colors = Colors;
}
