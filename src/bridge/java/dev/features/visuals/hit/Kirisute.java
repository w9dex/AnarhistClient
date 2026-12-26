package dev.features.visuals.hit;

import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.InkDrops;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.ClientSounds;
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class Kirisute extends Module {
    private static final int VERMILION = 0xFFE8343F;

    private final BooleanSetting everyHit = add(new BooleanSetting("Every Hit", "Cut on every hit, not only critical ones", false));
    private final BooleanSetting ink = add(new BooleanSetting("Ink", "Ink bursts out of the cut", true));
    private final BooleanSetting screen = add(new BooleanSetting("Screen Stroke", "A white stroke crosses the screen", true));
    private final BooleanSetting sound = add(new BooleanSetting("Sound", "The blade rings", true));

    private record Cut(Vec3 center, Vec3 along, Vec3 across, double length, long start) {
    }

    private final List<Cut> cuts = new ArrayList<>();
    private final InkDrops drops = new InkDrops();
    private long strokeAt;
    private float strokeAngle;

    public Kirisute() {
        super("Kirisute", "A crit cuts the target in two with a blade of light and ink", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        cuts.clear();
        drops.clear();
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(event.entity instanceof LivingEntity target)) return;
        if (!everyHit.isEnabled() && !CombatMemory.isCrit()) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 look = mc.player.getLookAngle();
        Vec3 right = look.cross(JapanFx.UP);
        right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look).normalize();
        double tilt = Math.toRadians(20 + random.nextDouble() * 35) * (random.nextBoolean() ? 1 : -1);
        Vec3 along = right.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt)));
        Vec3 across = up.scale(Math.cos(tilt)).subtract(right.scale(Math.sin(tilt)));
        double length = Math.max(1.6, target.getBbHeight() * 1.9);
        cuts.add(new Cut(center.subtract(look.scale(target.getBbWidth() * 0.55)), along, across, length, System.currentTimeMillis()));
        if (ink.isEnabled()) {
            drops.burst(center, across, 26, 4.5, true, InkDrops.INK);
            drops.burst(center, across, 8, 3.5, true, 0xFF8A1018);
            drops.splat(center.add(look.scale(target.getBbWidth() * 0.6)), target.getBbHeight() * 0.45, 1.1f, InkDrops.INK);
        }
        strokeAt = System.currentTimeMillis();
        strokeAngle = (float) Math.toDegrees(-tilt);
        if (sound.isEnabled()) ClientSounds.play(ClientSounds.Sound.KIRISUTE, 0.8f);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        World3D.Mesh core = event.world.mesh(World3D.Layer.FILL);
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (Iterator<Cut> iterator = cuts.iterator(); iterator.hasNext(); ) {
            Cut cut = iterator.next();
            float t = (now - cut.start) / 650f;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            float drawn = Math.min(1, t / 0.1f);
            float fade = t < 0.25f ? 1 : 1 - (t - 0.25f) / 0.75f;
            double half = cut.length / 2;
            Vec3 from = cut.center.subtract(cut.along.scale(half));
            Vec3 to = from.add(cut.along.scale(cut.length * drawn));
            int white = Color.withAlpha(0xFFFFFFFF, fade);
            int red = Color.withAlpha(VERMILION, 0.85f * fade);
            JapanFx.streak(light, camera, from, to, 0.5 * fade, Color.withAlpha(VERMILION, 0.18f * fade), Color.withAlpha(VERMILION, 0.18f * fade));
            JapanFx.streak(light, camera, from, to, 0.14, red, red);
            JapanFx.streak(core, camera, from, to, 0.035 * (0.4 + fade), white, white);
            double gap = 0.03 + 0.22 * Math.max(0, t - 0.1);
            for (int side = -1; side <= 1; side += 2) {
                Vec3 offset = cut.across.scale(gap * side);
                int edge = Color.withAlpha(0xFFFFE0E6, 0.6f * fade * Math.min(1, t * 6));
                JapanFx.streak(light, camera, from.add(offset), to.add(offset), 0.02, edge, edge);
            }
            JapanFx.glow(light, camera, cut.center, 0.9 * fade, Color.withAlpha(0xFFFFFFFF, 0.4f * fade * (1 - drawn * 0.5f)));
        }
        core.submit();
        light.submit();
        drops.render(event.world);
    }

    @EventHandler
    private void onRender(RenderHudEvent event) {
        if (!screen.isEnabled()) return;
        float t = (System.currentTimeMillis() - strokeAt) / 260f;
        if (t >= 1 || Minecraft.getInstance().gui.screen() != null) return;
        Renderer2D r = event.renderer;
        float w = r.width();
        float h = r.height();
        float cx = w / 2;
        float cy = h / 2;
        float length = (float) Math.hypot(w, h);
        float head = Math.min(1, t * 2.2f);
        float tail = Math.max(0, t * 1.6f - 0.6f);
        double a = Math.toRadians(strokeAngle);
        float dx = (float) Math.cos(a);
        float dy = (float) Math.sin(a);
        float x0 = cx + dx * length * (tail - 0.5f);
        float y0 = cy + dy * length * (tail - 0.5f);
        float x1 = cx + dx * length * (head - 0.5f);
        float y1 = cy + dy * length * (head - 0.5f);
        float alpha = 1 - t;
        r.line(x0, y0, x1, y1, 6 * alpha, Color.withAlpha(VERMILION, 0.25f * alpha));
        r.line(x0, y0, x1, y1, 1.6f * alpha + 0.4f, Color.withAlpha(0xFFFFFFFF, 0.9f * alpha));
    }
}
