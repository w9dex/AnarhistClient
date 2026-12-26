package dev.features.visuals.hit;

import dev.core.event.game.TickEvent;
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
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class KillEffect extends Module {
    private static final float LIFE = 2.2f;
    private static final String NO_SOUND = "Off";
    private static final String TEMPLE_BELL = "Temple Bell";
    private static final String ANGEL = "Angel";

    private static List<String> killSounds() {
        List<String> sounds = new ArrayList<>(List.of(NO_SOUND, TEMPLE_BELL, ANGEL));
        sounds.addAll(dev.features.pizza.visuals.HitMarker.SOUNDS);
        return sounds;
    }


    private final ModeSetting mode = add(new ModeSetting("Mode",
        "Light: a pillar, a ring and the soul. Bees: a jet bus flies in, bees carry the soul into it and it flies off. Angel: the target rises with wings and a halo, the light becomes a cross and it scatters into sparks",
        "Light", java.util.List.of("Light", "Bees", ANGEL)));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final BooleanSetting pillar = addLight(new BooleanSetting("Pillar", "A pillar of light into the sky", true));
    private final BooleanSetting soul = addLight(new BooleanSetting("Soul", "The soul rises in a spiral", true));
    private final BooleanSetting petals = addLight(new BooleanSetting("Petals", "Petals swirl up", true));
    private final ModeSetting sound = add(new ModeSetting("Sound", "A sound when your target dies", "Fatality", killSounds()));
    private final NumberSetting volume = add(new NumberSetting("Volume", "", 0.6, 0.05, 1, 0.05).visibleWhen(() -> !this.sound.is(NO_SOUND)));

    private final dev.gfx.world.BeeBus beeBus = new dev.gfx.world.BeeBus();
    private final dev.gfx.world.angel.AngelAscension angel = new dev.gfx.world.angel.AngelAscension();

    private BooleanSetting addLight(BooleanSetting setting) {
        return add(setting.visibleWhen(() -> mode.is("Light")));
    }

    private record Kill(Vec3 at, double height, long start) {
    }

    private final List<Kill> kills = new ArrayList<>();
    private final Map<Integer, Vec3> watched = new HashMap<>();
    private final Map<Integer, LivingEntity> lastSeen = new HashMap<>();
    private final SakuraPetals sakura = new SakuraPetals();
    private final long start = System.currentTimeMillis();

    public KillEffect() {
        super("KillEffect", "A pillar of light, a rising soul and a sound when your target dies", Category.RENDER);
        sound.onChange(picked -> previewSound());
    }

    @Override
    protected void onDisable() {
        kills.clear();
        watched.clear();
        beeBus.clear();
        angel.clear();
        lastSeen.clear();
        sakura.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        beeBus.tick();
        angel.tick();

        LivingEntity target = CombatMemory.get().target();
        if (target != null) watched.put(target.getId(), target.position());

        for (Iterator<Map.Entry<Integer, Vec3>> iterator = watched.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<Integer, Vec3> entry = iterator.next();
            Entity entity = mc.level.getEntity(entry.getKey());
            if (entity instanceof LivingEntity living && living.isAlive() && living.getHealth() > 0) {
                entry.setValue(living.position());
                lastSeen.put(living.getId(), living);
                if (!CombatMemory.get().wasHitRecently(living) && living != target) iterator.remove();
                continue;
            }
            double height = entity == null ? 1.8 : entity.getBbHeight();
            kill(mc, entry.getValue(), height, lastSeen.remove(entry.getKey()));
            iterator.remove();
        }
    }

    private void kill(Minecraft mc, Vec3 at, double height, LivingEntity victim) {
        if (mode.is(ANGEL)) {
            angel.start(at, height, victim);
            if (!sound.is(NO_SOUND)) dev.game.ClientSounds.play("angel", volume.getFloat());
            return;
        }
        if (mode.is("Bees")) {
            beeBus.start(at, height, victim);
            if (!sound.is(NO_SOUND)) mc.level.playLocalSound(at.x, at.y, at.z, SoundEvents.BEE_LOOP, SoundSource.PLAYERS, volume.getFloat(), 1.2f, false);
            if (!sound.is(TEMPLE_BELL)) playSound(mc, at);
            return;
        }
        kills.add(new Kill(at, height, System.currentTimeMillis()));
        if (petals.isEnabled()) sakura.burst(at.add(0, height * 0.5, 0), 36, 2.2, at.y);
        playSound(mc, at);
    }

    private void playSound(Minecraft mc, Vec3 at) {
        if (sound.is(NO_SOUND)) return;
        if (sound.is(TEMPLE_BELL)) mc.level.playLocalSound(at.x, at.y, at.z, SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, volume.getFloat(), 0.8f, false);
        else if (sound.is(ANGEL)) dev.game.ClientSounds.play("angel", volume.getFloat());
        else dev.game.ClientSounds.play(dev.features.pizza.visuals.HitMarker.file(sound.get()), volume.getFloat());
    }

    private void previewSound() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || dev.boot.Ruhtles.CONFIGS.isLoading()) return;
        playSound(mc, mc.player.position());
    }

    @EventHandler
    private void onHud(dev.core.event.render.RenderHudEvent event) {
        beeBus.hud(event.renderer, event.tickDelta);
        angel.hud(event.renderer);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        float time = (now - start) / 1000f;
        kills.removeIf(kill -> (now - kill.start) / 1000f > LIFE);
        beeBus.render(event.world);
        angel.render(event.world);

        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (Kill kill : kills) {
            float t = (now - kill.start) / 1000f / LIFE;
            int base = ColorFx.color(style, color, color2, t, time);
            Vec3 ground = kill.at.add(0, 0.03, 0);

            if (pillar.isEnabled()) {
                float grow = (float) (1 - Math.pow(1 - Math.min(1, t * 4), 3));
                float fade = t < 0.3f ? 1 : 1 - (t - 0.3f) / 0.7f;
                double radius = 0.5 * (1 - t * 0.6);
                JapanFx.beam(light, ground, 9 * grow, radius, Color.withAlpha(base, 0.55f * fade), 16);
                JapanFx.beam(light, ground, 12 * grow, radius * 0.35, Color.withAlpha(0xFFFFFFFF, 0.7f * fade), 12);
            }

            float roll = (float) (1 - Math.pow(1 - t, 3));
            JapanFx.ring(light, ground, 0.3 + 3.2 * roll, 0.18 * (1 - t), Color.withAlpha(base, 0.8f * (1 - t)), 64);
            JapanFx.ring(light, ground, 0.2 + 2.0 * roll, 0.1 * (1 - t), Color.withAlpha(0xFFFFFFFF, 0.5f * (1 - t)), 48);

            if (soul.isEnabled()) {
                Vec3[] trail = new Vec3[10];
                for (int i = 0; i < trail.length; i++) {
                    float tt = Math.max(0, t - i * 0.012f);
                    double rise = kill.height * 0.6 + tt * 6;
                    double angle = tt * 14;
                    trail[i] = kill.at.add(Math.cos(angle) * 0.4 * (1 - tt * 0.5), rise, Math.sin(angle) * 0.4 * (1 - tt * 0.5));
                }
                float soulFade = t < 0.8f ? 1 : 1 - (t - 0.8f) / 0.2f;
                JapanFx.soul(light, camera, trail, 0.16, Color.withAlpha(Color.lerp(base, 0xFFBFE8FF, 0.4f), soulFade));
            }
        }
        light.submit();
        sakura.render(event.world, style.is("Sakura") ? 0 : ColorFx.color(style, color, color2, 0.5f, time), style.is("Sakura") ? 0 : 0.45f);
    }
}
