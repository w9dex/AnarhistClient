package dev.features.visuals.self;

import dev.core.event.bus.EventHandler;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.world.BodyPose;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Glowing orbs with trails that circle around your head, like a mage holding three elements. */
public class InvokerSpheres extends Module {
    private static final int TRAIL = 14;
    /** Ice, storm and fire. */
    private static final int[] ELEMENTS = { 0xFF4FC3FF, 0xFFC86BFF, 0xFFFF8A2B };

    private final ModeSetting style = add(new ModeSetting("Style", "Elements: ice, storm and fire. Or the shared palettes and your own colors",
        "Elements", withElements()));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final NumberSetting count = add(new NumberSetting("Count", "How many orbs", 3, 1, 6, 1));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far the orbs circle from your head", 0.65, 0.3, 1.5, 0.05));
    private final NumberSetting speed = add(new NumberSetting("Speed", "Turns per second", 0.45, 0.05, 2, 0.05));
    private final NumberSetting orbSize = add(new NumberSetting("Size", "", 1, 0.4, 2.5, 0.05));
    private final BooleanSetting core = add(new BooleanSetting("Core", "A small spinning glyph inside each orb", true));
    private final BooleanSetting others = add(new BooleanSetting("Others", "Orbs on other players too", false));

    private final long start = System.currentTimeMillis();

    public InvokerSpheres() {
        super("InvokerSpheres", "Glowing elemental orbs with trails circle your head", Category.RENDER);
    }

    private static List<String> withElements() {
        List<String> styles = new ArrayList<>();
        styles.add("Elements");
        styles.addAll(ColorFx.STYLES);
        return styles;
    }

    private int orbColor(int index, int total, float time) {
        if (style.is("Elements")) return ELEMENTS[index % ELEMENTS.length];
        return ColorFx.color(style, color, color2, index / (float) total, time);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        float time = (System.currentTimeMillis() - start) / 1000f;
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (AbstractClientPlayer player : mc.level.players()) {
            boolean self = player == mc.player;
            if (!self && !others.isEnabled() && !dev.features.combat.FriendsModule.visualsFor(player)) continue;
            if (player.isInvisible() || player.isSpectator()) continue;
            if (self && mc.options.getCameraType().isFirstPerson()) continue;
            drawOrbs(light, camera, player, event.partialTicks, time);
        }
        light.submit();
    }

    private void drawOrbs(World3D.Mesh light, Vec3 camera, AbstractClientPlayer player, float partialTicks, float time) {
        BodyPose pose = BodyPose.of(player, partialTicks);
        float scale = player.getScale();
        Vec3 head = pose.headTop.subtract(pose.up.scale(0.12 * scale));
        int total = count.getInt();
        double r = radius.get() * scale;
        double turn = speed.get() * Math.PI * 2;
        double size = 0.06 * orbSize.get() * scale;

        for (int k = 0; k < total; k++) {
            double phase = Math.PI * 2 * k / total + player.getId() * 0.7;
            Vec3[] trail = new Vec3[TRAIL];
            for (int i = 0; i < TRAIL; i++) {
                double t = time - i * 0.03;
                double a = t * turn + phase;
                // a tilted orbit that slowly wobbles, so the orbs weave above and below the head
                double tilt = 0.35 * Math.sin(t * 0.9 + phase);
                double y = Math.sin(a) * tilt * r + 0.08 * Math.sin(t * 2.6 + phase * 2) * scale;
                Vec3 offset = pose.right.scale(Math.cos(a) * r).add(pose.forward.scale(Math.sin(a) * r)).add(pose.up.scale(y));
                trail[i] = head.add(offset);
            }
            int c = Color.withAlpha(orbColor(k, total, time), 255);
            JapanFx.soul(light, camera, trail, size, c);
            if (core.isEnabled()) glyph(light, camera, trail[0], size * 1.6, time * 3 + phase, c);
        }
    }

    /** A thin spinning six-pointed star at the centre of an orb. */
    private static void glyph(World3D.Mesh light, Vec3 camera, Vec3 at, double size, double spin, int color) {
        Vec3[] axes = JapanFx.billboard(camera, at);
        int bright = ColorFx.withAlpha(Color.lerp(color, 0xFFFFFFFF, 0.6f), 0.85f);
        int clear = Color.withAlpha(bright, 0);
        for (int i = 0; i < 6; i++) {
            double a = spin + i * Math.PI / 3;
            Vec3 tip = at.add(axes[0].scale(Math.cos(a) * size)).add(axes[1].scale(Math.sin(a) * size));
            JapanFx.streak(light, camera, at, tip, size * 0.22, bright, clear);
        }
    }
}
