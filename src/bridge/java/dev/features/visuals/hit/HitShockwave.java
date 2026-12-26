package dev.features.visuals.hit;

import dev.features.visuals.world.DynamicLights;
import dev.features.visuals.world.PostFxModule;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.gfx.world.JapanFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.core.event.render.WorldRenderEvent;
import dev.game.combat.CombatMemory;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

public class HitShockwave extends PostFxModule {
    private final ColorSetting color = add(new ColorSetting("Color", "The color of the wave", 0xFF8FD8FF));
    private final ColorSetting critColor = add(new ColorSetting("Crit Color", "The color of a critical hit's wave", 0xFFFF5A7A));
    private final NumberSetting size = add(new NumberSetting("Size", "How far the wave goes, in blocks", 6, 2, 16, 0.5));
    private final NumberSetting duration = add(new NumberSetting("Duration", "How long the wave lasts, in seconds", 0.7, 0.2, 2, 0.05));
    private final NumberSetting strength = add(new NumberSetting("Strength", "How bright the wave is", 1, 0.1, 3, 0.05));
    private final BooleanSetting distortion = add(new BooleanSetting("Distortion", "Draws a lit 3D shell around the impact", true));
    private final BooleanSetting critOnly = add(new BooleanSetting("Crit Only", "Waves only from critical hits", false));

    private record Wave(Vec3 center, long start, boolean crit) {
    }

    private final Deque<Wave> waves = new ArrayDeque<>();

    public HitShockwave() {
        super("HitShockwave", "A glowing shockwave out of every hit that lights up the blocks it passes", 60, "fx_shockwave", 6);
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        waves.clear();
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!(event.entity instanceof LivingEntity target)) return;
        boolean crit = CombatMemory.isCrit();
        if (critOnly.isEnabled() && !crit) return;
        Vec3 center = target.getBoundingBox().getCenter();
        if (waves.size() >= 4) waves.removeFirst();
        waves.addLast(new Wave(center, System.currentTimeMillis(), crit));
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        if (!distortion.isEnabled() || waves.isEmpty()) return;
        var mesh = event.world.mesh(World3D.Layer.GLOW);
        long now = System.currentTimeMillis();
        for (Wave wave : waves) {
            float t = Math.clamp((now - wave.start) / (duration.getFloat() * 1000), 0, 1);
            if (t >= 1) continue;
            float power = wave.crit ? 1.5f : 1;
            double radius = 0.25 + size.get() * power * (1 - Math.pow(1 - t, 3)) * 0.58;
            float fade = (float) Math.min(1, strength.get() * (1 - t) * (1 - t) * 0.58);
            JapanFx.waveShell(mesh, event.world.camera(), wave.center, radius,
                Color.withAlpha(wave.crit ? critColor.getColor() : color.getColor(), fade));
        }
        mesh.submit();
    }
    @Override
    protected void write(float partialTicks) {
        long now = System.currentTimeMillis();
        float life = duration.getFloat() * 1000;
        waves.removeIf(w -> now - w.start > life);
        Vec3 eye = Projector.cameraPos();
        int i = 0;
        for (Wave wave : waves) {
            float t = (now - wave.start) / life;
            float power = wave.crit ? 1.5f : 1;
            float grow = 1 - (1 - t) * (1 - t) * (1 - t);
            Vec3 at = wave.center.subtract(eye);
            slot(i * 8, (float) at.x);
            slot(i * 8 + 1, (float) at.y);
            slot(i * 8 + 2, (float) at.z);
            slot(i * 8 + 3, (float) (size.get() * power * grow));
            slot(i * 8 + 4, strength.getFloat() * (1 - t) * (1 - t) * power);
            slotColor(i * 8 + 5, wave.crit ? critColor.getColor() : color.getColor());
            if (t < 0.25f) DynamicLights.add(wave.center, wave.crit ? critColor.getColor() : color.getColor(), 7 * power, (1 - t * 4) * power);
            i++;
        }
        for (; i < 4; i++) slot(i * 8 + 4, 0);
    }

    @Override
    protected boolean wanted() {
        return !waves.isEmpty();
    }
}
