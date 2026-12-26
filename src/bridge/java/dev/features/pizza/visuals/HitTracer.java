package dev.features.pizza.visuals;

import dev.core.event.pizza.CombatEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.features.pizza.logic.CherryCombat;
import net.minecraft.world.phys.Vec3;

public class HitTracer extends Module {
    private final NumberSetting time = add(new NumberSetting("Time", "How long a tracer stays, in seconds", 1.5, 0.3, 3, 0.1));
    private final BooleanSetting misses = add(new BooleanSetting("Misses", "Tracers of shots that hit nobody too", true));
    private final dev.core.module.setting.ModeSetting style = add(new dev.core.module.setting.ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", dev.gfx.world.ColorFx.STYLES));
    private final ColorSetting hitColor = add(new ColorSetting("Hit Color", "", 0xFF5AFF8A).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting hitColor2 = add(new ColorSetting("Hit Color 2", "", 0xFF7A5CFF).visibleWhen(() -> style.is("Gradient")));
    private final ColorSetting missColor = add(new ColorSetting("Miss Color", "", 0xFFFFFFFF).visibleWhen(this.misses::isEnabled));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "A soft glow around the tracer line", true));
    private final NumberSetting glowIntensity = add(new NumberSetting("Glow Intensity", "How bright the glow is", 0.5, 0.1, 1, 0.05).visibleWhen(this.glow::isEnabled));
    private final NumberSetting glowSize = add(new NumberSetting("Glow Size", "How wide the glow is, times the line", 4, 1.5, 10, 0.5).visibleWhen(this.glow::isEnabled));

    public HitTracer() {
        super("HitTracer", "CherryPizza: tracers to where your bullets really landed", Category.RENDER);
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        World3D.Mesh lines = event.world.mesh(World3D.Layer.FILL);
        World3D.Mesh light = glow.isEnabled() ? event.world.mesh(World3D.Layer.GLOW) : null;
        Vec3 camera = event.world.camera();
        boolean any = false;
        for (CombatEvent.Shot shot : CherryCombat.get().recentShots()) {
            if (shot.end == null || !shot.hit && !misses.isEnabled()) continue;
            float age = (now - shot.time) / 1000f;
            float life = time.getFloat();
            if (age > life) continue;
            float alpha = 1 - age / life;
            float time = (System.currentTimeMillis() % 1000000L) / 1000f;
            int near = shot.hit ? dev.gfx.world.ColorFx.color(style, hitColor, hitColor2, 0, time) : missColor.getColor();
            int far = shot.hit ? dev.gfx.world.ColorFx.color(style, hitColor, hitColor2, 0.5f, time) : missColor.getColor();
            Vec3 from = shot.from.add(shot.direction.scale(0.6)).add(0, -0.12, 0);
            JapanFx.streak(lines, camera, from, shot.end, 0.012, Color.multiplyAlpha(near, alpha), Color.multiplyAlpha(far, alpha));
            if (light != null) {
                float g = alpha * glowIntensity.getFloat();
                JapanFx.streak(light, camera, from, shot.end, 0.012 * glowSize.get(), Color.multiplyAlpha(near, g), Color.multiplyAlpha(far, g));
            }
            any = true;
        }
        if (any) {
            lines.submit();
            if (light != null) light.submit();
        }
    }
}
