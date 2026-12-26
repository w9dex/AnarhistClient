package dev.gfx.canvas;

import dev.lib.Color;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.boot.Ruhtles;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.RenderOverlayEvent;
import dev.gfx.canvas.font.Font;
import dev.gfx.canvas.font.IconFont;
import dev.gfx.canvas.font.GlyphBitmap;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public final class Renderer2D {
    private static final int INSTANCE_SIZE = Pipelines.INSTANCE_FORMAT.getVertexSize();

    private static final float DARKEN_UNTIL = 16;
    private static final float DARKEN_FADE = 8;
    private static final float DARKEN_PIXELS = 0.12f;
    private static final float SDF_UNITS_PER_PIXEL = 4;
    private static final float MODE_SHAPE = 0;
    private static final float MODE_TEXTURE = 1;
    private static final float MODE_TEXT = 2;
    private static final float MODE_BLUR = 3;
    private static final float MODE_ARC = 4;
    private static final float MODE_SNOW = 5;
    private static final float MODE_HAT = 6;
    private static final float MODE_TRIANGLE = 7;
    private static final float MODE_TRIANGLE_TEXTURE = 8;
    private static final float MODE_MSDF = 9;
    public static final int EDGE_AB = 1;
    public static final int EDGE_BC = 2;
    public static final int EDGE_CA = 4;
    public static final int EDGES_ALL = EDGE_AB | EDGE_BC | EDGE_CA;

    private static @Nullable Renderer2D instance;

    private ByteBuffer instances = MemoryUtil.memAlloc(INSTANCE_SIZE * 2048);
    private int instanceCount;
    private final List<Batch> batches = new ArrayList<>();
    private int batchCount;
    private final List<BlurCapture> captures = new ArrayList<>();
    private int captureCount;
    private @Nullable Batch batch;
    private boolean drewSinceCapture;
    private float dirtyX0, dirtyY0, dirtyX1, dirtyY1;
    private float glassX0, glassY0, glassX1, glassY1;
    private int blurChains;

    private boolean drawing;
    private float width;
    private float height;
    private float scale;
    private int framebufferWidth;
    private int framebufferHeight;

    private final Matrix3x2f transform = new Matrix3x2f();
    private final Matrix3x2f scratch = new Matrix3x2f();
    private float[] transformStack = new float[6 * 32];
    private int transformDepth;

    private float alpha = 1;
    private final FloatArrayList alphas = new FloatArrayList();

    private float clipX0;
    private float clipY0;
    private float clipX1;
    private float clipY1;
    private float clipTopLeft;
    private float clipTopRight;
    private float clipBottomRight;
    private float clipBottomLeft;
    private boolean clipEmpty;
    private static final int CLIP_ENTRY = 8;
    private float[] clipStack = new float[CLIP_ENTRY * 16];
    private int clipDepth;

    public boolean textShadow;
    private final Vector2f point = new Vector2f();

    private float glyphSize;
    private int glyphColor;
    private float glyphWeight;
    private float glyphSoftness;
    private final Font.GlyphConsumer glyphSink = this::glyph;

    private int lastInstances;
    private int lastDrawCalls;
    private int lastCulled;
    private int culled;

    private final int[][] passStats = new int[2][4];
    private boolean hudPass;

    private final Projection projection = new Projection();
    private final BlurEffect blur = new BlurEffect();
    private @Nullable ProjectionMatrixBuffer projectionBuffer;
    private @Nullable GpuTexture whiteTexture;
    private @Nullable GpuTextureView whiteView;
    private @Nullable GpuBuffer cornerBuffer;

    private Renderer2D() {
    }

    public static Renderer2D get() {
        if (instance == null) instance = new Renderer2D();
        return instance;
    }

    public void renderHud() {
        renderPass(RenderHudEvent.class, true);
    }

    public void renderOverlay() {
        renderPass(RenderOverlayEvent.class, false);
    }

    private void renderPass(Class<?> eventClass, boolean hud) {
        if (dev.features.misc.ScreenshotHelper.skipPass(hud)) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.isGameLoadFinished() || !Ruhtles.EVENT_BUS.isListening(eventClass)) return;

        RenderTarget target = minecraft.gameRenderer.mainRenderTarget();
        GpuTextureView color = target.getColorTextureView();
        if (color == null) return;

        hudPass = hud;
        begin(target.width, target.height, minecraft.getWindow().getGuiScale());
        try {
            double mouseX = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
            double mouseY = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
            float tickDelta = dev.gfx.world.Projector.partialTicks(minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            if (hud) Ruhtles.EVENT_BUS.post(RenderHudEvent.get(this, tickDelta, mouseX, mouseY));
            else Ruhtles.EVENT_BUS.post(RenderOverlayEvent.get(this, tickDelta, mouseX, mouseY));
            flush(color);
        } finally {
            end();
        }
    }

    public float width() {
        return width;
    }

    public float height() {
        return height;
    }

    public float scale() {
        return scale;
    }

    public float pixelScale() {
        return scale * (float) Math.hypot(transform.m00, transform.m01);
    }

    public int lastInstances() {
        return lastInstances;
    }

    public int lastDrawCalls() {
        return lastDrawCalls;
    }

    public int[] passStats(boolean hud) {
        return passStats[hud ? 0 : 1];
    }

    public int lastCulled() {
        return lastCulled;
    }

    public void rect(float x, float y, float width, float height, int color) {
        rect(x, y, width, height, 0, color);
    }

    public void rect(float x, float y, float width, float height, float radius, int color) {
        rect(x, y, width, height, radius, radius, radius, radius, color);
    }

    public void rect(float x, float y, float width, float height, float topLeft, float topRight, float bottomRight, float bottomLeft, int color) {
        shape(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft, 0, 0, color, color, color, color);
    }

    public void gradient(float x, float y, float width, float height, float radius, int topLeft, int topRight, int bottomRight, int bottomLeft) {
        shape(x, y, width, height, radius, radius, radius, radius, 0, 0, topLeft, topRight, bottomRight, bottomLeft);
    }

    public void gradient(float x, float y, float width, float height, float radiusTopLeft, float radiusTopRight, float radiusBottomRight, float radiusBottomLeft, int topLeft, int topRight, int bottomRight, int bottomLeft) {
        shape(x, y, width, height, radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft, 0, 0, topLeft, topRight, bottomRight, bottomLeft);
    }

    public void horizontalGradient(float x, float y, float width, float height, float radius, int left, int right) {
        gradient(x, y, width, height, radius, left, right, right, left);
    }

    public void verticalGradient(float x, float y, float width, float height, float radius, int top, int bottom) {
        gradient(x, y, width, height, radius, top, top, bottom, bottom);
    }

    public void outline(float x, float y, float width, float height, float radius, float thickness, int color) {
        if (thickness <= 0) return;
        float pixel = 1 / Math.max(pixelScale(), 1.0e-4f);
        if (thickness < pixel) {
            color = Color.multiplyAlpha(color, thickness / pixel);
            thickness = pixel;
        }
        shape(x, y, width, height, radius, radius, radius, radius, thickness, 0, color, color, color, color);
    }

    public void shadow(float x, float y, float width, float height, float radius, float softness, int color) {
        shape(x, y, width, height, radius, radius, radius, radius, 0, Math.max(softness, 0.01f), color, color, color, color);
    }

    public void outerShadow(float x, float y, float width, float height, float radius, float softness, int color) {
        shape(x, y, width, height, radius, radius, radius, radius, -1, Math.max(softness, 0.01f), color, color, color, color);
    }

    public void circle(float centerX, float centerY, float radius, int color) {
        rect(centerX - radius, centerY - radius, radius * 2, radius * 2, radius, color);
    }

    public void circleOutline(float centerX, float centerY, float radius, float thickness, int color) {
        outline(centerX - radius, centerY - radius, radius * 2, radius * 2, radius, thickness, color);
    }

    public void arc(float centerX, float centerY, float radius, float start, float end, float thickness, int color) {
        if (clipEmpty || thickness <= 0 || radius <= 0) return;
        float sweep = end - start;
        if (Math.abs(sweep) < 0.01f) return;
        if (sweep < 0) {
            start = end;
            sweep = -sweep;
        }
        float pixel = 1 / Math.max(pixelScale(), 1.0e-4f);
        if (thickness < pixel) {
            color = Color.multiplyAlpha(color, thickness / pixel);
            thickness = pixel;
        }

        float outer = radius + thickness / 2;
        int c = applyAlpha(color);
        transform.transformPosition(centerX, centerY, point);
        useShapeBatch();
        emit(point.x, point.y, outer, outer, transform.m00, transform.m01, transform.m10, transform.m11,
            0, 0, 0, 0, thickness, 0, MODE_ARC, 0,
            (float) Math.toRadians(start), (float) Math.toRadians(Math.min(sweep, 360)), 0, 0, c, c, c, c);
    }

    public void snowflake(float centerX, float centerY, float radius, float rotation, float seed, float blur, float glint, float facet, int color) {
        if (clipEmpty || radius <= 0.02f) return;
        float grow = glint > 0.01f ? 1.6f : 1;
        effect(centerX, centerY, radius * grow, radius * grow, rotation, MODE_SNOW, seed, blur, Math.max(glint, 0), facet, color, 1 / grow);
    }

    public void santaHat(float centerX, float centerY, float size, float rotation, float sway, int cloth) {
        if (clipEmpty || size <= 0.1f) return;
        effect(centerX, centerY, size / 2, size / 2, rotation, MODE_HAT, sway, 0, 0, 0, cloth, 1);
    }

    private void effect(float centerX, float centerY, float halfWidth, float halfHeight, float rotation, float mode, float u, float v, float r0, float r1, int color, float shrink) {
        float radians = (float) Math.toRadians(rotation);
        float cos = (float) Math.cos(radians);
        float sin = (float) Math.sin(radians);
        float axisXx = transform.m00 * cos + transform.m10 * sin;
        float axisXy = transform.m01 * cos + transform.m11 * sin;
        float axisYx = -transform.m00 * sin + transform.m10 * cos;
        float axisYy = -transform.m01 * sin + transform.m11 * cos;
        transform.transformPosition(centerX, centerY, point);
        int c = applyAlpha(color);
        useShapeBatch();
        emit(point.x, point.y, halfWidth, halfHeight, axisXx, axisXy, axisYx, axisYy,
            r0, r1, shrink, 0, 0, 0, mode, 0, u, v, 0, 0, c, c, c, c);
    }

    public void line(float x1, float y1, float x2, float y2, float thickness, int color) {
        if (clipEmpty) return;
        float dx = x2 - x1;
        float dy = y2 - y1;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 1.0e-4f || thickness <= 0) return;

        float pixel = 1 / Math.max(pixelScale(), 1.0e-4f);
        if (thickness < pixel) {
            color = Color.multiplyAlpha(color, thickness / pixel);
            thickness = pixel;
        }

        float half = thickness / 2;
        float halfLength = length / 2 + half;
        float ux = dx / length;
        float uy = dy / length;
        int c = applyAlpha(color);

        float m00 = transform.m00, m01 = transform.m01, m10 = transform.m10, m11 = transform.m11;
        transform.transformPosition((x1 + x2) / 2, (y1 + y2) / 2, point);
        useShapeBatch();
        emit(point.x, point.y, halfLength, half,
            m00 * ux + m10 * uy, m01 * ux + m11 * uy, m00 * -uy + m10 * ux, m01 * -uy + m11 * ux,
            half, half, half, half, 0, 0, MODE_SHAPE, 0, 0, 0, 0, 0, c, c, c, c);
    }

    public void texture(Identifier id, float x, float y, float width, float height, float radius, int color) {
        texture(id, x, y, width, height, 0, 0, 1, 1, radius, color, true);
    }

    public void texture(Identifier id, float x, float y, float width, float height, float u0, float v0, float u1, float v1, float radius, int color, boolean smooth) {
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(id);
        texture(texture.getTextureView(), smooth ? linearSampler() : texture.getSampler(), x, y, width, height, u0, v0, u1, v1, radius, color);
    }

    public void texture(GpuTextureView view, GpuSampler sampler, float x, float y, float width, float height, float u0, float v0, float u1, float v1, float radius, int color) {
        texture(view, sampler, x, y, width, height, u0, v0, u1, v1, radius, radius, radius, radius, color);
    }

    public void msdf(Identifier atlas, float x, float y, float width, float height, float u0, float v0, float u1, float v1, float pixelRange, int color) {
        if (width <= 0 || height <= 0 || clipEmpty) return;
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(atlas);
        useBatch(texture.getTextureView(), linearSampler(), -1);
        emitRect(x, y, width, height, 0, 0, 0, 0, 0, 0, MODE_MSDF, pixelRange, u0, v0, u1, v1, color, color, color, color);
    }

    public void texture(Identifier id, float x, float y, float width, float height, float topLeft, float topRight, float bottomRight, float bottomLeft, int color) {
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(id);
        texture(texture.getTextureView(), linearSampler(), x, y, width, height, 0, 0, 1, 1, topLeft, topRight, bottomRight, bottomLeft, color);
    }

    public void texture(GpuTextureView view, GpuSampler sampler, float x, float y, float width, float height, float u0, float v0, float u1, float v1,
                        float topLeft, float topRight, float bottomRight, float bottomLeft, int color) {
        if (width <= 0 || height <= 0 || clipEmpty) return;
        useBatch(view, sampler, -1);
        emitRect(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft, 0, 0, MODE_TEXTURE, 0, u0, v0, u1, v1, color, color, color, color);
    }

    public void triangle(float ax, float ay, float bx, float by, float cx, float cy, int edges, int color) {
        if (clipEmpty) return;
        useShapeBatch();
        emitTriangle(ax, ay, bx, by, cx, cy, edges, MODE_TRIANGLE, 0, 0, 0, 0, 0, 0, 0, 0, color);
    }

    public void triangle(GpuTextureView view, GpuSampler sampler, float ax, float ay, float bx, float by, float cx, float cy, int edges,
                         float mapX, float mapY, float mapWidth, float mapHeight, int color) {
        if (clipEmpty || mapWidth <= 0 || mapHeight <= 0) return;
        useBatch(view, sampler, -1);
        emitTriangle(ax, ay, bx, by, cx, cy, edges, MODE_TRIANGLE_TEXTURE, mapX, mapY, mapWidth, mapHeight, 0, 0, 1, 1, color);
    }

    public void triangle(Identifier texture, float ax, float ay, float bx, float by, float cx, float cy, int edges,
                         float mapX, float mapY, float mapWidth, float mapHeight, int color) {
        AbstractTexture source = Minecraft.getInstance().getTextureManager().getTexture(texture);
        triangle(source.getTextureView(), linearSampler(), ax, ay, bx, by, cx, cy, edges, mapX, mapY, mapWidth, mapHeight, color);
    }

    public void polygon(float[] points, int count, int color) {
        for (int i = 1; i + 1 < count; i++) {
            triangle(points[0], points[1], points[i * 2], points[i * 2 + 1], points[i * 2 + 2], points[i * 2 + 3], fanEdges(i, count), color);
        }
    }

    public void polygon(Identifier texture, float[] points, int count, float mapX, float mapY, float mapWidth, float mapHeight, int color) {
        AbstractTexture source = Minecraft.getInstance().getTextureManager().getTexture(texture);
        polygon(source.getTextureView(), linearSampler(), points, count, mapX, mapY, mapWidth, mapHeight, color);
    }

    public void polygon(GpuTextureView view, GpuSampler sampler, float[] points, int count, float mapX, float mapY, float mapWidth, float mapHeight, int color) {
        for (int i = 1; i + 1 < count; i++) {
            triangle(view, sampler, points[0], points[1], points[i * 2], points[i * 2 + 1], points[i * 2 + 2], points[i * 2 + 3], fanEdges(i, count),
                mapX, mapY, mapWidth, mapHeight, color);
        }
    }

    private static int fanEdges(int i, int count) {
        int edges = EDGE_BC;
        if (i == 1) edges |= EDGE_AB;
        if (i == count - 2) edges |= EDGE_CA;
        return edges;
    }

    private void emitTriangle(float ax, float ay, float bx, float by, float cx, float cy, int edges, float mode,
                              float mapX, float mapY, float mapWidth, float mapHeight, float u0, float v0, float u1, float v1, int color) {
        float minX = Math.min(ax, Math.min(bx, cx));
        float maxX = Math.max(ax, Math.max(bx, cx));
        float minY = Math.min(ay, Math.min(by, cy));
        float maxY = Math.max(ay, Math.max(by, cy));
        float halfWidth = Math.max((maxX - minX) / 2, 1.0e-3f);
        float halfHeight = Math.max((maxY - minY) / 2, 1.0e-3f);
        float midX = (minX + maxX) / 2;
        float midY = (minY + maxY) / 2;
        float tu0 = 0, tv0 = 0, tu1 = 0, tv1 = 0;
        if (mode == MODE_TRIANGLE_TEXTURE) {
            tu0 = u0 + (minX - mapX) / mapWidth * (u1 - u0);
            tu1 = u0 + (maxX - mapX) / mapWidth * (u1 - u0);
            tv0 = v0 + (minY - mapY) / mapHeight * (v1 - v0);
            tv1 = v0 + (maxY - mapY) / mapHeight * (v1 - v0);
        }
        transform.transformPosition(midX, midY, point);
        int c = applyAlpha(color);
        emit(point.x, point.y, halfWidth, halfHeight, transform.m00, transform.m01, transform.m10, transform.m11,
            ax - midX, ay - midY, bx - midX, by - midY, cx - midX, 0, mode, cy - midY, tu0, tv0, tu1, tv1, c, c, c, c, edges);
    }

    public void blur(float x, float y, float width, float height, float radius, float strength) {
        blur(x, y, width, height, radius, strength, Color.WHITE);
    }

    public void blur(float x, float y, float width, float height, float radius, float strength, int tint) {
        blur(x, y, width, height, radius, radius, radius, radius, strength, tint);
    }

    public void blur(float x, float y, float width, float height, float topLeft, float topRight, float bottomRight, float bottomLeft, float strength, int tint) {
        if (width <= 0 || height <= 0 || strength <= 0 || clipEmpty) return;

        strength = Math.min(strength, BlurEffect.MAX_ITERATIONS);
        transform.transformPosition(x + width / 2, y + height / 2, point);
        float reachX = Math.abs(transform.m00) * width / 2 + Math.abs(transform.m10) * height / 2;
        float reachY = Math.abs(transform.m01) * width / 2 + Math.abs(transform.m11) * height / 2;
        float x0 = point.x - reachX, y0 = point.y - reachY, x1 = point.x + reachX, y1 = point.y + reachY;

        if (captureCount == 0 || captures.get(captureCount - 1).strength != strength || backdropChanged(x0, y0, x1, y1)) {
            if (captureCount == captures.size()) captures.add(new BlurCapture());
            captures.get(captureCount++).start(strength);
            resetDirty();
        }
        captures.get(captureCount - 1).cover(x0, y0, x1, y1, scale);
        glassX0 = Math.min(glassX0, x0);
        glassY0 = Math.min(glassY0, y0);
        glassX1 = Math.max(glassX1, x1);
        glassY1 = Math.max(glassY1, y1);

        useBatch(null, linearSampler(), captureCount - 1);
        emitRect(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft, 0, 0, MODE_BLUR, 0, 0, 0, 0, 0, tint, tint, tint, tint);
    }

    private boolean backdropChanged(float x0, float y0, float x1, float y1) {
        if (!drewSinceCapture) return false;
        BlurCapture capture = captures.get(captureCount - 1);
        float spread = (2 << capture.iterations()) * capture.offset() / scale;
        x0 -= spread;
        y0 -= spread;
        x1 += spread;
        y1 += spread;
        boolean drawnOver = x0 < dirtyX1 && x1 > dirtyX0 && y0 < dirtyY1 && y1 > dirtyY0;
        boolean glassUnder = x0 < glassX1 && x1 > glassX0 && y0 < glassY1 && y1 > glassY0;
        return drawnOver || glassUnder;
    }

    private void resetDirty() {
        drewSinceCapture = false;
        dirtyX0 = dirtyY0 = glassX0 = glassY0 = Float.MAX_VALUE;
        dirtyX1 = dirtyY1 = glassX1 = glassY1 = -Float.MAX_VALUE;
    }

    public static java.util.function.@org.jspecify.annotations.Nullable UnaryOperator<String> textFilter;

    public void text(Font font, String text, float x, float y, float size, int color) {
        text(font, text, x, y, size, color, 0, 0);
    }

    public void text(Font font, String text, float x, float y, float size, int color, float weight, float softness) {
        if (textFilter != null) text = textFilter.apply(text);
        if (text.isEmpty() || size <= 0 || clipEmpty) return;
        if (textShadow && softness == 0 && Color.alpha(color) > 8) {
            float offset = Math.max(size * 0.06f, 0.5f);
            textShadow = false;
            text(font, text, x + offset, y + offset, size, Color.withAlpha(0, Color.alpha(color) * 0.55f / 255f), weight, 0);
            textShadow = true;
        }

        float transformScale = (float) Math.sqrt(Math.abs(transform.determinant()));
        float pixelSize = size * scale * transformScale;

        if (transform.m01() == 0 && transform.m10() == 0 && transform.m11() > 0) {
            float baseline = (transform.m11() * (y + font.ascent(size)) + transform.m21()) * scale;
            y += (Math.round(baseline) - baseline) / (scale * transform.m11());
        }

        glyphSize = size;
        glyphColor = applyAlpha(color);
        glyphWeight = weight + smallTextDarkening(pixelSize);
        glyphSoftness = softness;
        font.layout(text, x, y, size, pixelSize, glyphSink);
    }

    private static float smallTextDarkening(float pixelSize) {
        float small = Math.clamp((DARKEN_UNTIL - pixelSize) / DARKEN_FADE, 0, 1);
        return SDF_UNITS_PER_PIXEL / Math.max(pixelSize, 1) * DARKEN_PIXELS * small;
    }

    public void icon(Icon icon, float centerX, float centerY, float size, int color) {
        icon(icon, centerX, centerY, size, color, 0);
    }

    public void icon(Icon icon, float centerX, float centerY, float size, int color, float weight) {
        Font font = IconFont.FONT;
        float x = centerX - icon.centerX(font) * size;
        float baseline = centerY + icon.centerY(font) * size;
        boolean shadow = textShadow;
        textShadow = false;
        text(font, icon.text(), x, baseline - font.ascent(size), size, color, weight, 0);
        textShadow = shadow;
    }

    public void textWithShadow(Font font, String text, float x, float y, float size, int color) {
        float offset = Math.max(size * 0.06f, 0.5f);
        text(font, text, x + offset, y + offset, size, Color.withAlpha(0, Color.alpha(color) * 0.6f / 255f), 0.04f, 0.12f);
        text(font, text, x, y, size, color);
    }

    public void centeredText(Font font, String text, float centerX, float y, float size, int color) {
        text(font, text, centerX - font.width(text, size) / 2, y, size, color);
    }

    private void glyph(GlyphBitmap glyph, float x, float y) {
        float halfWidth = glyph.width * glyphSize / 2;
        float halfHeight = glyph.height * glyphSize / 2;
        transform.transformPosition(x + halfWidth, y + halfHeight, point);
        useBatch(glyph.texture(), linearSampler(), -1);
        int c = glyphColor;
        emit(point.x, point.y, halfWidth, halfHeight, transform.m00, transform.m01, transform.m10, transform.m11,
            0, 0, 0, 0, 0, glyphSoftness, MODE_TEXT, glyphWeight, glyph.u0, glyph.v0, glyph.u1, glyph.v1, c, c, c, c);
    }

    public void push() {
        if (transformDepth * 6 + 6 > transformStack.length) transformStack = Arrays.copyOf(transformStack, transformStack.length * 2);
        int i = transformDepth++ * 6;
        transformStack[i] = transform.m00;
        transformStack[i + 1] = transform.m01;
        transformStack[i + 2] = transform.m10;
        transformStack[i + 3] = transform.m11;
        transformStack[i + 4] = transform.m20;
        transformStack[i + 5] = transform.m21;
    }

    public void pop() {
        if (transformDepth == 0) throw new IllegalStateException("pop() without push()");
        int i = --transformDepth * 6;
        transform.set(transformStack[i], transformStack[i + 1], transformStack[i + 2], transformStack[i + 3], transformStack[i + 4], transformStack[i + 5]);
    }

    public void translate(float x, float y) {
        transform.translate(x, y);
    }

    public void scale(float x, float y) {
        transform.scale(x, y);
    }

    public void transform(float m00, float m01, float m10, float m11, float m20, float m21) {
        transform.mul(scratch.set(m00, m01, m10, m11, m20, m21));
    }

    public void rotate(float degrees, float pivotX, float pivotY) {
        transform.translate(pivotX, pivotY).rotate((float) Math.toRadians(degrees)).translate(-pivotX, -pivotY);
    }

    public void pushAlpha(float alpha) {
        alphas.add(this.alpha);
        this.alpha *= Math.clamp(alpha, 0, 1);
    }

    public void popAlpha() {
        if (alphas.isEmpty()) throw new IllegalStateException("popAlpha() without pushAlpha()");
        alpha = alphas.removeFloat(alphas.size() - 1);
    }

    public void pushClip(float x, float y, float width, float height) {
        pushClip(x, y, width, height, 0);
    }

    public void pushClip(float x, float y, float width, float height, float radius) {
        pushClip(x, y, width, height, radius, radius, radius, radius);
    }

    public void pushClip(float x, float y, float width, float height, float topLeft, float topRight, float bottomRight, float bottomLeft) {
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;

        for (int corner = 0; corner < 4; corner++) {
            transform.transformPosition(corner % 3 == 0 ? x : x + width, corner < 2 ? y : y + height, point);
            minX = Math.min(minX, point.x);
            minY = Math.min(minY, point.y);
            maxX = Math.max(maxX, point.x);
            maxY = Math.max(maxY, point.y);
        }

        if ((clipDepth + 1) * CLIP_ENTRY > clipStack.length) clipStack = Arrays.copyOf(clipStack, clipStack.length * 2);
        int i = clipDepth++ * CLIP_ENTRY;
        clipStack[i] = clipX0;
        clipStack[i + 1] = clipY0;
        clipStack[i + 2] = clipX1;
        clipStack[i + 3] = clipY1;
        clipStack[i + 4] = clipTopLeft;
        clipStack[i + 5] = clipTopRight;
        clipStack[i + 6] = clipBottomRight;
        clipStack[i + 7] = clipBottomLeft;

        float radiusScale = (float) Math.sqrt(Math.abs(transform.determinant()));
        boolean left = minX <= clipX0, top = minY <= clipY0, right = maxX >= clipX1, bottom = maxY >= clipY1;
        float tl = Math.max(topLeft, 0) * radiusScale;
        float tr = Math.max(topRight, 0) * radiusScale;
        float br = Math.max(bottomRight, 0) * radiusScale;
        float bl = Math.max(bottomLeft, 0) * radiusScale;
        if (left && top) tl = Math.max(tl, clipTopLeft);
        if (right && top) tr = Math.max(tr, clipTopRight);
        if (right && bottom) br = Math.max(br, clipBottomRight);
        if (left && bottom) bl = Math.max(bl, clipBottomLeft);

        clipX0 = Math.max(minX, clipX0);
        clipY0 = Math.max(minY, clipY0);
        clipX1 = Math.max(clipX0, Math.min(maxX, clipX1));
        clipY1 = Math.max(clipY0, Math.min(maxY, clipY1));
        clipTopLeft = tl;
        clipTopRight = tr;
        clipBottomRight = br;
        clipBottomLeft = bl;
        clipEmpty = clipX1 - clipX0 <= 0 || clipY1 - clipY0 <= 0;
    }

    public void popClip() {
        if (clipDepth == 0) throw new IllegalStateException("popClip() without pushClip()");
        int i = --clipDepth * CLIP_ENTRY;
        clipX0 = clipStack[i];
        clipY0 = clipStack[i + 1];
        clipX1 = clipStack[i + 2];
        clipY1 = clipStack[i + 3];
        clipTopLeft = clipStack[i + 4];
        clipTopRight = clipStack[i + 5];
        clipBottomRight = clipStack[i + 6];
        clipBottomLeft = clipStack[i + 7];
        clipEmpty = clipX1 - clipX0 <= 0 || clipY1 - clipY0 <= 0;
    }

    private void shape(float x, float y, float width, float height, float topLeft, float topRight, float bottomRight, float bottomLeft, float border, float softness, int c0, int c1, int c2, int c3) {
        if (width <= 0 || height <= 0 || clipEmpty) return;
        useShapeBatch();
        emitRect(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft, border, softness, MODE_SHAPE, 0, 0, 0, 0, 0, c0, c1, c2, c3);
    }

    private void emitRect(float x, float y, float width, float height, float topLeft, float topRight, float bottomRight, float bottomLeft, float border, float softness, float mode, float weight, float u0, float v0, float u1, float v1, int c0, int c1, int c2, int c3) {
        float halfWidth = width / 2;
        float halfHeight = height / 2;
        float maxRadius = Math.min(halfWidth, halfHeight);
        transform.transformPosition(x + halfWidth, y + halfHeight, point);
        emit(point.x, point.y, halfWidth, halfHeight, transform.m00, transform.m01, transform.m10, transform.m11,
            Math.clamp(topLeft, 0, maxRadius), Math.clamp(topRight, 0, maxRadius), Math.clamp(bottomRight, 0, maxRadius), Math.clamp(bottomLeft, 0, maxRadius),
            border, softness, mode, weight, u0, v0, u1, v1, applyAlpha(c0), applyAlpha(c1), applyAlpha(c2), applyAlpha(c3));
    }

    private void emit(float centerX, float centerY, float halfWidth, float halfHeight, float axisXx, float axisXy, float axisYx, float axisYy,
                      float r0, float r1, float r2, float r3, float border, float softness, float mode, float weight,
                      float u0, float v0, float u1, float v1, int c0, int c1, int c2, int c3) {
        emit(centerX, centerY, halfWidth, halfHeight, axisXx, axisXy, axisYx, axisYy, r0, r1, r2, r3, border, softness, mode, weight,
            u0, v0, u1, v1, c0, c1, c2, c3, 0);
    }

    private void emit(float centerX, float centerY, float halfWidth, float halfHeight, float axisXx, float axisXy, float axisYx, float axisYy,
                      float r0, float r1, float r2, float r3, float border, float softness, float mode, float weight,
                      float u0, float v0, float u1, float v1, int c0, int c1, int c2, int c3, float edges) {
        float reachX = halfWidth + softness;
        float reachY = halfHeight + softness;
        float ex = Math.abs(axisXx) * reachX + Math.abs(axisYx) * reachY + 1;
        float ey = Math.abs(axisXy) * reachX + Math.abs(axisYy) * reachY + 1;
        if (centerX + ex < clipX0 || centerX - ex > clipX1 || centerY + ey < clipY0 || centerY - ey > clipY1) {
            culled++;
            return;
        }
        if (mode != MODE_BLUR) {
            drewSinceCapture = true;
            dirtyX0 = Math.min(dirtyX0, Math.max(centerX - ex, clipX0));
            dirtyY0 = Math.min(dirtyY0, Math.max(centerY - ey, clipY0));
            dirtyX1 = Math.max(dirtyX1, Math.min(centerX + ex, clipX1));
            dirtyY1 = Math.max(dirtyY1, Math.min(centerY + ey, clipY1));
        }

        ensureCapacity(instanceCount + 1);
        long a = MemoryUtil.memAddress(instances) + (long) instanceCount * INSTANCE_SIZE;

        MemoryUtil.memPutFloat(a, centerX);
        MemoryUtil.memPutFloat(a + 4, centerY);
        MemoryUtil.memPutFloat(a + 8, halfWidth);
        MemoryUtil.memPutFloat(a + 12, halfHeight);
        MemoryUtil.memPutFloat(a + 16, axisXx);
        MemoryUtil.memPutFloat(a + 20, axisXy);
        MemoryUtil.memPutFloat(a + 24, axisYx);
        MemoryUtil.memPutFloat(a + 28, axisYy);
        MemoryUtil.memPutFloat(a + 32, r0);
        MemoryUtil.memPutFloat(a + 36, r1);
        MemoryUtil.memPutFloat(a + 40, r2);
        MemoryUtil.memPutFloat(a + 44, r3);
        MemoryUtil.memPutFloat(a + 48, border);
        MemoryUtil.memPutFloat(a + 52, softness);
        MemoryUtil.memPutFloat(a + 56, mode);
        MemoryUtil.memPutFloat(a + 60, weight);
        MemoryUtil.memPutFloat(a + 64, u0);
        MemoryUtil.memPutFloat(a + 68, v0);
        MemoryUtil.memPutFloat(a + 72, u1);
        MemoryUtil.memPutFloat(a + 76, v1);
        MemoryUtil.memPutFloat(a + 80, clipX0);
        MemoryUtil.memPutFloat(a + 84, clipY0);
        MemoryUtil.memPutFloat(a + 88, clipX1);
        MemoryUtil.memPutFloat(a + 92, clipY1);
        MemoryUtil.memPutFloat(a + 96, clipTopLeft);
        MemoryUtil.memPutFloat(a + 100, clipTopRight);
        MemoryUtil.memPutFloat(a + 104, clipBottomRight);
        MemoryUtil.memPutFloat(a + 108, clipBottomLeft);
        MemoryUtil.memPutFloat(a + 112, scale);
        MemoryUtil.memPutFloat(a + 116, edges);
        MemoryUtil.memPutFloat(a + 120, 0);
        MemoryUtil.memPutFloat(a + 124, 0);
        MemoryUtil.memPutInt(a + 128, c0);
        MemoryUtil.memPutInt(a + 132, c1);
        MemoryUtil.memPutInt(a + 136, c2);
        MemoryUtil.memPutInt(a + 140, c3);

        instanceCount++;
        if (batch != null) batch.count++;
    }

    private void ensureCapacity(int count) {
        if ((long) count * INSTANCE_SIZE > instances.capacity()) {
            instances = MemoryUtil.memRealloc(instances, Math.max(instances.capacity() * 2, count * INSTANCE_SIZE));
        }
    }

    private void useShapeBatch() {
        checkDrawing();
        Batch batch = this.batch;
        if (batch != null && batch.texture != null && batch.capture == -1) return;
        useBatch(white(), linearSampler(), -1);
    }

    private void useBatch(@Nullable GpuTextureView texture, GpuSampler sampler, int capture) {
        checkDrawing();
        Batch batch = this.batch;
        if (batch != null && batch.texture == texture && batch.sampler == sampler && batch.capture == capture) return;

        if (batchCount == batches.size()) batches.add(new Batch());
        batch = batches.get(batchCount++);
        batch.texture = texture;
        batch.sampler = sampler;
        batch.capture = capture;
        batch.first = instanceCount;
        batch.count = 0;
        this.batch = batch;
    }

    private int applyAlpha(int color) {
        return alpha >= 1 ? color : Color.multiplyAlpha(color, alpha);
    }

    private void checkDrawing() {
        if (!drawing) throw new IllegalStateException("Renderer2D can only be used during RenderHudEvent or RenderOverlayEvent");
    }

    private void begin(int framebufferWidth, int framebufferHeight, int guiScale) {
        this.framebufferWidth = framebufferWidth;
        this.framebufferHeight = framebufferHeight;
        scale = Math.max(guiScale, 1);
        width = framebufferWidth / scale;
        height = framebufferHeight / scale;
        projection.setupOrtho(-1, 1, width, height, true);
        clipX0 = -1;
        clipY0 = -1;
        clipX1 = width + 1;
        clipY1 = height + 1;
        clipTopLeft = clipTopRight = clipBottomRight = clipBottomLeft = 0;
        clipEmpty = false;
        culled = 0;
        resetDirty();
        drawing = true;
    }

    private void end() {
        drawing = false;
        lastInstances = instanceCount;
        lastCulled = culled;
        int[] stats = passStats[hudPass ? 0 : 1];
        stats[0] = lastInstances;
        stats[1] = lastCulled;
        stats[2] = lastDrawCalls;
        stats[3] = blurChains;
        instanceCount = 0;
        batchCount = 0;
        captureCount = 0;
        batch = null;
        resetDirty();
        transform.identity();
        transformDepth = 0;
        alpha = 1;
        alphas.clear();
        clipDepth = 0;
    }

    private void flush(GpuTextureView target) {
        lastDrawCalls = 0;
        blurChains = 0;
        if (batchCount == 0 || instanceCount == 0) return;

        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        ByteBuffer data = MemoryUtil.memByteBuffer(MemoryUtil.memAddress(instances), instanceCount * INSTANCE_SIZE);
        GpuBufferSlice instanceBuffer = encoder.transientMemory().uploadGpu(data, 16, GpuBuffer.USAGE_VERTEX);
        GpuBufferSlice corners = cornerBuffer().slice();
        GpuBufferSlice projectionMatrix = projectionBuffer().getBuffer(projection);
        CompiledRenderPipeline pipeline = RenderSystem.getCompiledPipeline(Pipelines.SHAPE);

        RenderPass pass = null;
        int blurredCapture = -1;
        GpuTextureView blurred = null;

        try {
            for (int i = 0; i < batchCount; i++) {
                Batch batch = batches.get(i);
                if (batch.count == 0) continue;

                if (batch.capture != -1 && batch.capture != blurredCapture) {
                    if (pass != null) {
                        pass.close();
                        pass = null;
                    }

                    BlurCapture capture = captures.get(batch.capture);
                    blurred = blur.process(target, framebufferWidth, framebufferHeight, capture.iterations(), capture.offset(),
                        capture.areas, capture.areaCount, scale, capture.spread());
                    blurredCapture = batch.capture;
                    blurChains++;
                }

                if (pass == null) {
                    pass = encoder.createRenderPass(() -> "ruhtles overlay", target, Optional.empty());
                    pass.setPipeline(pipeline);
                    pass.setUniform("Projection", projectionMatrix);
                    pass.setVertexBuffer(0, corners);
                }

                pass.setUniform("Sampler0", batch.capture != -1 ? blurred : batch.texture, batch.sampler);
                pass.setVertexBuffer(1, instanceBuffer.slice((long) batch.first * INSTANCE_SIZE, (long) batch.count * INSTANCE_SIZE));
                pass.draw(6, batch.count, 0, 0);
                lastDrawCalls++;
            }
        } finally {
            if (pass != null) pass.close();
        }
    }

    private GpuTextureView white() {
        if (whiteView == null) {
            GpuDevice device = RenderSystem.getDevice();
            whiteTexture = device.createTexture(() -> "ruhtles white", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, 1, 1, 1, 1);
            whiteView = device.createTextureView(whiteTexture);

            try (NativeImage image = new NativeImage(1, 1, false)) {
                image.setPixel(0, 0, Color.WHITE);
                device.createCommandEncoder().writeToTexture(whiteTexture, image);
            }
        }

        return whiteView;
    }

    private static GpuSampler linearSampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    private ProjectionMatrixBuffer projectionBuffer() {
        if (projectionBuffer == null) projectionBuffer = new ProjectionMatrixBuffer("ruhtles overlay");
        return projectionBuffer;
    }

    private GpuBuffer cornerBuffer() {
        if (cornerBuffer == null) {
            float[] corners = { -1, -1, -1, 1, 1, 1, 1, 1, 1, -1, -1, -1 };
            ByteBuffer data = MemoryUtil.memAlloc(corners.length * Float.BYTES);
            try {
                for (float corner : corners) data.putFloat(corner);
                cornerBuffer = RenderSystem.getDevice().createBuffer(() -> "ruhtles quad corners", GpuBuffer.USAGE_VERTEX, data.flip());
            } finally {
                MemoryUtil.memFree(data);
            }
        }

        return cornerBuffer;
    }

    private static final class Batch {
        @Nullable GpuTextureView texture;
        GpuSampler sampler;
        int capture;
        int first;
        int count;
    }

    private static final class BlurCapture {
        static final int MAX_AREAS = 8;

        float strength;
        final float[] areas = new float[MAX_AREAS * 4];
        int areaCount;

        void start(float strength) {
            this.strength = strength;
            areaCount = 0;
        }

        int spread() {
            return (int) Math.ceil((offset() + 1) * (4 << iterations()));
        }

        void cover(float x0, float y0, float x1, float y1, float scale) {
            float reach = 2 * spread() / scale;
            for (int i = 0; i < areaCount; ) {
                int a = i * 4;
                boolean apart = x0 - reach > areas[a + 2] || x1 + reach < areas[a] || y0 - reach > areas[a + 3] || y1 + reach < areas[a + 1];
                if (apart && areaCount < MAX_AREAS) {
                    i++;
                    continue;
                }
                x0 = Math.min(x0, areas[a]);
                y0 = Math.min(y0, areas[a + 1]);
                x1 = Math.max(x1, areas[a + 2]);
                y1 = Math.max(y1, areas[a + 3]);
                System.arraycopy(areas, (areaCount - 1) * 4, areas, a, 4);
                areaCount--;
                i = 0;
            }
            int a = areaCount++ * 4;
            areas[a] = x0;
            areas[a + 1] = y0;
            areas[a + 2] = x1;
            areas[a + 3] = y1;
        }

        int iterations() {
            return Math.max(1, (int) Math.ceil(strength));
        }

        float offset() {
            return 0.5f + strength / iterations();
        }
    }
}
