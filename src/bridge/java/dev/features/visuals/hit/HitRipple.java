package dev.features.visuals.hit;

import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;

import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.combat.CombatMemory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public class HitRipple extends Module {
    private static final float LIFE = 0.6f;

    private final NumberSetting strength = add(new NumberSetting("Strength", "How bright the wave is", 1, 0.2, 2.5, 0.05));
    private final NumberSetting size = add(new NumberSetting("Size", "How far the wave spreads", 1, 0.4, 2, 0.05));
    private final BooleanSetting ring = add(new BooleanSetting("Ring", "A thin ring of light spreads with the wave", true));
    private final BooleanSetting critOnly = add(new BooleanSetting("Crits Only", "Only critical hits send a wave", false));

    private record Ripple(Vec3 position, long start, float power) {
    }

    private final List<Ripple> ripples = new ArrayList<>();

    public HitRipple() {
        super("HitRipple", "A three-dimensional shock wave at the point of impact", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        ripples.clear();
    }

    private double radius(float t, float power) {
        float eased = 1 - (1 - t) * (1 - t) * (1 - t);
        return (0.3 + 2.2 * eased) * size.get() * (0.8 + 0.2 * power);
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!(event.entity instanceof LivingEntity target)) return;
        boolean crit = CombatMemory.isCrit();
        if (critOnly.isEnabled() && !crit) return;
        float power = crit ? 1.6f : 1;
        Vec3 center = target.getBoundingBox().getCenter();
        if (ripples.size() >= 4) ripples.removeFirst();
        ripples.add(new Ripple(center, System.currentTimeMillis(), power));
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        ripples.removeIf(r -> (now - r.start) / 1000f > LIFE);
        if (!ring.isEnabled() || ripples.isEmpty()) return;
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        for (Ripple ripple : ripples) {
            float t = (now - ripple.start) / 1000f / LIFE;
            double radius = radius(t, ripple.power);
            int color = Color.withAlpha(0xFFFFF0F5, (float) Math.min(1, 0.56 * strength.get() * (1 - t) * (1 - t)));
            JapanFx.waveShell(light, event.world.camera(), ripple.position, radius, color);
        }
        light.submit();
    }
}
