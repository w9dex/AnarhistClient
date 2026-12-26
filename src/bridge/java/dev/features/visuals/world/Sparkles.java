package dev.features.visuals.world;

import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.BodyPose;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class Sparkles extends Module {
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFEAF0FF));
    private final NumberSetting amount = add(new NumberSetting("Amount", "Stars per second", 14, 2, 60, 1));

    private record Star(Vec3 position, Vec3 drift, long start, float life, float size, float spin) {
    }

    private final List<Star> stars = new ArrayList<>();
    private double pending;
    private long lastNanos;
    private final long start = System.currentTimeMillis();

    public Sparkles() {
        super("Sparkles", "Twinkling stars around you", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        stars.clear();
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        long nanos = System.nanoTime();
        double delta = lastNanos == 0 ? 0 : Math.min((nanos - lastNanos) / 1.0e9, 0.05);
        lastNanos = nanos;
        long now = System.currentTimeMillis();
        float time = (now - start) / 1000f;
        boolean visible = !mc.options.getCameraType().isFirstPerson() && !player.isInvisible();
        BodyPose pose = BodyPose.of(player, event.partialTicks);

        pending += delta * amount.get();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        while (pending >= 1 && visible) {
            pending--;
            Vec3 at;
            if (random.nextInt(3) == 0) {
                at = (random.nextBoolean() ? pose.leftHand : pose.rightHand).add(random.nextGaussian() * 0.15, random.nextGaussian() * 0.15, random.nextGaussian() * 0.15);
            } else {
                double a = random.nextDouble() * Math.PI * 2;
                double r = 0.45 + random.nextDouble() * 0.5;
                at = player.getPosition(event.partialTicks).add(Math.cos(a) * r, random.nextDouble() * player.getBbHeight() * 1.1, Math.sin(a) * r);
            }
            Vec3 drift = new Vec3(random.nextGaussian() * 0.05, 0.12 + random.nextDouble() * 0.18, random.nextGaussian() * 0.05);
            stars.add(new Star(at, drift, now, 0.9f + random.nextFloat() * 0.8f, 0.04f + random.nextFloat() * 0.05f, random.nextFloat() * 6.28f));
        }

        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        int c = Color.withAlpha(color.getColor(), 255);
        for (Iterator<Star> iterator = stars.iterator(); iterator.hasNext(); ) {
            Star star = iterator.next();
            float t = (now - star.start) / 1000f / star.life;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            float alpha = Math.min(1, t * 6) * (1 - t) * (0.6f + 0.4f * (float) Math.sin(time * 14 + star.spin * 5));
            Vec3 at = star.position.add(star.drift.scale(t * star.life));
            drawStar(light, camera, at, star.size * (0.6 + 0.6 * alpha), star.spin + time * 0.8, Color.multiplyAlpha(c, alpha));
        }
        light.submit();
    }

    private static void drawStar(World3D.Mesh light, Vec3 camera, Vec3 at, double size, double spin, int color) {
        Vec3[] axes = JapanFx.billboard(camera, at);
        Vec3 a = axes[0].scale(Math.cos(spin)).add(axes[1].scale(Math.sin(spin)));
        Vec3 b = axes[1].scale(Math.cos(spin)).subtract(axes[0].scale(Math.sin(spin)));
        int clear = Color.withAlpha(color, 0);
        JapanFx.streak(light, camera, at.subtract(a.scale(size)), at, size * 0.18, clear, color);
        JapanFx.streak(light, camera, at, at.add(a.scale(size)), size * 0.18, color, clear);
        JapanFx.streak(light, camera, at.subtract(b.scale(size)), at, size * 0.18, clear, color);
        JapanFx.streak(light, camera, at, at.add(b.scale(size)), size * 0.18, color, clear);
        JapanFx.glow(light, camera, at, size * 0.5, color);
    }
}
