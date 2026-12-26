package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A countdown over lit TNT and a pulsing sphere that shows how far the blast reaches. */
public class TNTTimer extends Module {
    private static final int GREEN = 0xFF52E07A;
    private static final int YELLOW = 0xFFFFD447;
    private static final int RED = 0xFFFF3B3B;
    private static final int LATITUDES = 7;
    private static final int MERIDIANS = 10;
    private static final int SEGMENTS = 48;
    private static final float TEXT = 9;

    private final ModeSetting radius = add(new ModeSetting("Radius", "Blast: where blocks break. Damage: how far the explosion still hurts players",
        "Damage", List.of("Blast", "Damage")));
    private final BooleanSetting sphere = add(new BooleanSetting("Sphere", "A glowing sphere that pulses faster as the fuse burns", true));
    private final BooleanSetting timer = add(new BooleanSetting("Timer", "Seconds left above the TNT", true));
    private final BooleanSetting warn = add(new BooleanSetting("Warn", "The sphere turns red and brighter when you stand inside it", true));
    private final NumberSetting range = add(new NumberSetting("Range", "How far away TNT is shown", 48, 8, 128, 4));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "", 0.7, 0.1, 1, 0.05));

    private record Lit(Vec3 position, float seconds, float progress) {
    }

    private final List<Lit> lit = new ArrayList<>();

    public TNTTimer() {
        super("TNTTimer", "A countdown and a blast sphere around lit TNT", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        lit.clear();
    }

    private double blastRadius() {
        return radius.is("Blast") ? 4 : 8;
    }

    /** Green while there is time, then yellow and red as the fuse runs out. */
    private static int fuseColor(float progress) {
        if (progress < 0.5f) return Color.lerp(GREEN, YELLOW, progress * 2);
        return Color.lerp(YELLOW, RED, (progress - 0.5f) * 2);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        lit.clear();
        if (mc.level == null || mc.player == null) return;
        double max = range.get() * range.get();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof PrimedTnt tnt) || tnt.distanceToSqr(mc.player) > max) continue;
            float ticks = Math.max(0, tnt.getFuse() - event.partialTicks);
            float progress = 1 - Math.clamp(ticks / PrimedTnt.DEFAULT_FUSE_TIME, 0, 1);
            Vec3 position = tnt.getPosition(event.partialTicks);
            lit.add(new Lit(position, ticks / 20f, progress));
        }
        if (lit.isEmpty() || !sphere.isEnabled()) return;

        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 eyes = mc.player.getEyePosition(event.partialTicks);
        double r = blastRadius();
        for (Lit tnt : lit) {
            Vec3 center = tnt.position.add(0, 0.5, 0);
            boolean inside = warn.isEnabled() && center.distanceToSqr(eyes) < r * r;
            int c = inside ? RED : fuseColor(tnt.progress);
            // the pulse quickens from once a second to six times a second
            double rate = 1 + tnt.progress * tnt.progress * 5;
            float pulse = (float) (0.5 + 0.5 * Math.sin(tnt.seconds * rate * Math.PI * 2));
            float alpha = opacity.getFloat() * (0.35f + 0.35f * pulse) * (inside ? 1.4f : 1);
            double grow = r * (0.94 + 0.06 * pulse);
            drawSphere(light, center, grow, c, Math.min(1, alpha));
            JapanFx.ring(light, tnt.position.add(0, 0.02, 0), grow, 0.12, ColorFx.withAlpha(c, Math.min(1, alpha * 1.3f)), SEGMENTS);
            JapanFx.glow(light, event.world.camera(), center, 0.9 + pulse * 0.4, ColorFx.withAlpha(c, 0.5f * opacity.getFloat()));
        }
        light.submit();
    }

    /** A wire sphere of glowing bands: rings of latitude and lines of longitude. */
    private static void drawSphere(World3D.Mesh mesh, Vec3 center, double radius, int color, float alpha) {
        int solid = ColorFx.withAlpha(color, alpha);
        int clear = ColorFx.withAlpha(color, 0);
        double width = 0.045;
        for (int l = 1; l < LATITUDES; l++) {
            double lat = Math.PI * l / LATITUDES - Math.PI / 2;
            double y = Math.sin(lat) * radius;
            double ring = Math.cos(lat) * radius;
            for (int i = 0; i < SEGMENTS; i++) {
                double a0 = Math.PI * 2 * i / SEGMENTS;
                double a1 = Math.PI * 2 * (i + 1) / SEGMENTS;
                Vec3 p0 = center.add(Math.cos(a0) * ring, y, Math.sin(a0) * ring);
                Vec3 p1 = center.add(Math.cos(a1) * ring, y, Math.sin(a1) * ring);
                mesh.quad(p0.add(0, -width, 0), clear, p1.add(0, -width, 0), clear, p1, solid, p0, solid);
                mesh.quad(p0, solid, p1, solid, p1.add(0, width, 0), clear, p0.add(0, width, 0), clear);
            }
        }
        for (int m = 0; m < MERIDIANS; m++) {
            double a = Math.PI * 2 * m / MERIDIANS;
            Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
            Vec3 side = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(width);
            for (int i = 0; i < SEGMENTS / 2; i++) {
                double l0 = Math.PI * i / (SEGMENTS / 2.0) - Math.PI / 2;
                double l1 = Math.PI * (i + 1) / (SEGMENTS / 2.0) - Math.PI / 2;
                Vec3 p0 = center.add(dir.scale(Math.cos(l0) * radius)).add(0, Math.sin(l0) * radius, 0);
                Vec3 p1 = center.add(dir.scale(Math.cos(l1) * radius)).add(0, Math.sin(l1) * radius, 0);
                mesh.quad(p0.subtract(side), clear, p1.subtract(side), clear, p1, solid, p0, solid);
                mesh.quad(p0, solid, p1, solid, p1.add(side), clear, p0.add(side), clear);
            }
        }
    }

    @EventHandler
    private void onRenderHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!timer.isEnabled() || lit.isEmpty() || mc.gui.hud.isHidden()) return;
        Renderer2D r = event.renderer;
        for (Lit tnt : lit) {
            float[] at = Projector.toScreen(tnt.position.add(0, 1.35, 0));
            if (at == null) continue;
            String text = String.format(Locale.ROOT, "%.1fs", tnt.seconds);
            float width = Theme.BOLD.width(text, TEXT) + 12;
            float height = TEXT + 7;
            float x = at[0] - width / 2;
            float y = at[1] - height / 2;
            int c = fuseColor(tnt.progress);
            boolean blink = tnt.seconds < 1 && ((int) (tnt.seconds * 8) & 1) == 0;
            r.shadow(x, y, width, height, height / 2, 8, Color.withAlpha(c, 0.35f));
            r.rect(x, y, width, height, height / 2, Color.withAlpha(0xFF101014, 0.82f));
            r.rect(x + 3, y + height - 2.5f, (width - 6) * (1 - tnt.progress), 1.5f, 0.75f, Color.withAlpha(c, 0.95f));
            r.text(Theme.BOLD, text, x + 6, Theme.textY(Theme.BOLD, TEXT, at[1] - 0.5f), TEXT, blink ? 0xFFFFFFFF : c);
        }
    }
}
