package dev.features.visuals.esp;

import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class BlockHighlight extends Module {
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final BooleanSetting smooth = add(new BooleanSetting("Smooth", "Soft edges, and the outline glides over to the next block", true));
    private final BooleanSetting fill = add(new BooleanSetting("Fill", "A faint wash over the faces", true));

    private BlockPos current;
    private long changedAt;
    private final long start = System.currentTimeMillis();

    public BlockHighlight() {
        super("BlockHighlight", "A glowing brush outline on the block you look at", Category.RENDER);
    }

    private Vec3 glide = Vec3.ZERO;
    private long lastFrame;

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            current = null;
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir()) return;
        if (!pos.equals(current)) {
            if (current != null && smooth.isEnabled() && current.distSqr(pos) <= 9) {
                glide = glide.add(Vec3.atLowerCornerOf(current.subtract(pos)));
            } else {
                glide = Vec3.ZERO;
                changedAt = System.currentTimeMillis();
            }
            current = pos;
        }
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        glide = glide.scale(smooth.isEnabled() ? Math.exp(-delta * 18) : 0);

        float time = (System.currentTimeMillis() - start) / 1000f;
        float drawn = Math.min(1, (System.currentTimeMillis() - changedAt) / 250f);
        drawn = 1 - (1 - drawn) * (1 - drawn) * (1 - drawn);
        float breath = (float) (0.75 + 0.25 * Math.sin(time * 3));

        List<AABB> boxes = state.getShape(mc.level, pos).toAabbs();
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        World3D.Mesh wash = event.world.mesh(World3D.Layer.FILL);
        Vec3 camera = event.world.camera();
        for (AABB local : boxes) {
            AABB box = local.move(pos).move(glide).inflate(0.003);
            Vec3[] c = {
                new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
                new Vec3(box.maxX, box.minY, box.maxZ), new Vec3(box.minX, box.minY, box.maxZ),
                new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ),
                new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ),
            };
            int[][] edges = { {0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7} };
            for (int i = 0; i < edges.length; i++) {
                Vec3 from = c[edges[i][0]];
                Vec3 to = c[edges[i][1]];
                Vec3 end = from.add(to.subtract(from).scale(drawn));
                int edgeColor = ColorFx.color(style, color, color2, i / 12f, time);
                int core = Color.lerp(edgeColor, 0xFFFFFFFF, 0.5f);
                if (smooth.isEnabled()) {
                    double[] widths = { 0.09, 0.065, 0.045, 0.03 };
                    for (int k = 0; k < widths.length; k++) {
                        int glow = Color.withAlpha(edgeColor, (0.08f + k * 0.05f) * breath);
                        JapanFx.streak(light, camera, from, end, widths[k], glow, glow);
                    }
                    int halo = Color.withAlpha(core, 0.4f * breath);
                    JapanFx.streak(light, camera, from, end, 0.024, halo, halo);
                    JapanFx.streak(light, camera, from, end, 0.012, Color.withAlpha(core, breath), Color.withAlpha(core, breath));
                    if (drawn < 0.999f) {
                        cap(light, camera, end, 0.024, halo);
                        cap(light, camera, end, 0.012, Color.withAlpha(core, breath));
                    }
                } else {
                    JapanFx.streak(light, camera, from, end, 0.07, Color.withAlpha(edgeColor, 0.35f * breath), Color.withAlpha(edgeColor, 0.35f * breath));
                    JapanFx.streak(light, camera, from, end, 0.018, Color.withAlpha(core, breath), Color.withAlpha(core, breath));
                }
            }
            if (smooth.isEnabled() && drawn >= 0.999f) {
                for (int i = 0; i < c.length; i++) {
                    int edgeColor = ColorFx.color(style, color, color2, i / 8f, time);
                    int core = Color.lerp(edgeColor, 0xFFFFFFFF, 0.5f);
                    cap(light, camera, c[i], 0.024, Color.withAlpha(core, 0.4f * breath));
                    cap(light, camera, c[i], 0.012, Color.withAlpha(core, breath));
                }
            }
            if (fill.isEnabled()) {
                int faceColor = Color.withAlpha(ColorFx.color(style, color, color2, 0.5f, time), 0.07f * breath * drawn);
                int[][] faces = { {0, 1, 2, 3}, {4, 7, 6, 5}, {0, 4, 5, 1}, {1, 5, 6, 2}, {2, 6, 7, 3}, {3, 7, 4, 0} };
                for (int[] f : faces) wash.quad(c[f[0]], faceColor, c[f[1]], faceColor, c[f[2]], faceColor, c[f[3]], faceColor);
            }
        }
        wash.submit();
        light.submit();
    }

    private static void cap(World3D.Mesh mesh, Vec3 camera, Vec3 at, double width, int color) {
        Vec3 view = at.subtract(camera);
        if (view.lengthSqr() < 1.0e-8) return;
        view = view.normalize();
        Vec3 a = view.cross(Math.abs(view.y) > 0.99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 b = a.cross(view).normalize();
        double radius = width / 2 * 1.25;
        int clear = Color.withAlpha(color, 0);
        JapanFx.disc(mesh, at, a, b, radius * 0.45, color, color, 12);
        Vec3 previous = null;
        for (int i = 0; i <= 12; i++) {
            double angle = Math.PI * 2 * i / 12;
            Vec3 dir = a.scale(Math.cos(angle)).add(b.scale(Math.sin(angle)));
            if (previous != null) {
                mesh.quad(at.add(previous.scale(radius * 0.45)), color, at.add(dir.scale(radius * 0.45)), color,
                    at.add(dir.scale(radius)), clear, at.add(previous.scale(radius)), clear);
            }
            previous = dir;
        }
    }
}
