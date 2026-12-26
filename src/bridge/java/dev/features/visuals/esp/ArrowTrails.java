package dev.features.visuals.esp;

import dev.core.event.game.WorldChangeEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.SakuraPetals;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class ArrowTrails extends Module {
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final NumberSetting length = add(new NumberSetting("Length", "How long the trail stays, in seconds", 0.8, 0.2, 3, 0.1));
    private final NumberSetting width = add(new NumberSetting("Width", "", 0.12, 0.03, 0.4, 0.01));
    private final BooleanSetting petals = add(new BooleanSetting("Petals", "Petals fall off the trail", true));
    private final BooleanSetting own = add(new BooleanSetting("Only Mine", "Only what you shoot or throw", false));

    private record Point(Vec3 position, long time) {
    }

    private final Map<Integer, ArrayDeque<Point>> trails = new HashMap<>();
    private final SakuraPetals sakura = new SakuraPetals();
    private final long start = System.currentTimeMillis();

    public ArrowTrails() {
        super("ArrowTrails", "Glowing trails behind arrows and everything thrown", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        trails.clear();
        sakura.clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        onDisable();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        onDisable();
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        long keep = (long) (length.get() * 1000);
        float time = (now - start) / 1000f;

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof Projectile projectile)) continue;
            if (own.isEnabled() && projectile.getOwner() != mc.player) continue;
            if (entity instanceof AbstractArrow arrow && arrow.getDeltaMovement().lengthSqr() < 1.0e-4) continue;
            ArrayDeque<Point> points = trails.computeIfAbsent(entity.getId(), id -> new ArrayDeque<>());
            Vec3 position = entity.getPosition(event.partialTicks).add(0, entity.getBbHeight() / 2, 0);
            Point last = points.peekLast();
            if (last == null || last.position.distanceToSqr(position) > 0.01) {
                points.addLast(new Point(position, now));
                if (petals.isEnabled() && last != null && Math.random() < 0.35) sakura.drop(position, position.y - 30);
            }
        }

        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (Iterator<Map.Entry<Integer, ArrayDeque<Point>>> iterator = trails.entrySet().iterator(); iterator.hasNext(); ) {
            ArrayDeque<Point> points = iterator.next().getValue();
            while (!points.isEmpty() && now - points.peekFirst().time > keep) points.removeFirst();
            if (points.isEmpty()) {
                iterator.remove();
                continue;
            }
            Point previous = null;
            int index = 0;
            int total = points.size();
            for (Point point : points) {
                if (previous != null) {
                    float fadeA = 1 - (now - previous.time) / (float) keep;
                    float fadeB = 1 - (now - point.time) / (float) keep;
                    int colorA = ColorFx.color(style, color, color2, (float) (index - 1) / total, time);
                    int colorB = ColorFx.color(style, color, color2, (float) index / total, time);
                    double w = width.get();
                    JapanFx.streak(light, camera, previous.position, point.position, w * 2.4 * (0.3 + 0.7 * fadeB),
                        Color.withAlpha(colorA, 0.3f * fadeA), Color.withAlpha(colorB, 0.3f * fadeB));
                    JapanFx.streak(light, camera, previous.position, point.position, w * 0.5 * (0.3 + 0.7 * fadeB),
                        Color.withAlpha(Color.lerp(colorA, 0xFFFFFFFF, 0.5f), fadeA), Color.withAlpha(Color.lerp(colorB, 0xFFFFFFFF, 0.5f), fadeB));
                }
                previous = point;
                index++;
            }
            {
                Point head = points.peekLast();
                float fade = 1 - (now - head.time) / (float) keep;
                JapanFx.glow(light, camera, head.position, width.get() * 2.5, Color.withAlpha(ColorFx.color(style, color, color2, 1, time), 0.5f * fade));
            }
        }
        light.submit();
        sakura.render(event.world, style.is("Sakura") ? 0 : ColorFx.color(style, color, color2, 0.5f, time), style.is("Sakura") ? 0 : 0.45f);
    }
}
