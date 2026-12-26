package dev.features.visuals.hit;

import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.render.Render3DEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.ClientSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.OptionalDouble;

public class ComboKanji extends Module {
    private static final String[] DIGITS = { "", "一", "二", "三", "四", "五", "六", "七", "八", "九" };

    private final NumberSetting window = add(new NumberSetting("Window", "Seconds between hits before the chain breaks", 1.6, 0.6, 4, 0.1));
    private final BooleanSetting sound = add(new BooleanSetting("Sound", "A koto note climbs with every hit", true));
    private final BooleanSetting rings = add(new BooleanSetting("Rings", "A ring flashes around the target with every hit", true));

    private record Popup(LivingEntity target, String text, int combo, long start) {
    }

    private record Flash(Vec3 center, double radius, int combo, long start) {
    }

    private final List<Popup> popups = new ArrayList<>();
    private final List<Flash> flashes = new ArrayList<>();
    private LivingEntity last;
    private long lastHit;
    private int combo;

    public ComboKanji() {
        super("ComboKanji", "Hit chains count up in kanji over the target", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        popups.clear();
        flashes.clear();
        combo = 0;
        last = null;
    }

    static String kanji(int n) {
        if (n <= 0) return "零";
        if (n >= 100) return String.valueOf(n);
        int tens = n / 10;
        int ones = n % 10;
        String text = tens == 0 ? "" : (tens == 1 ? "十" : DIGITS[tens] + "十");
        return text + DIGITS[ones];
    }

    private static int heat(int combo) {
        float t = Math.min(1, (combo - 1) / 9f);
        return Color.lerp(Color.lerp(0xFFFFFFFF, 0xFFFFB0CB, Math.min(1, t * 2)), 0xFFFF3040, Math.max(0, t * 2 - 1));
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!(event.entity instanceof LivingEntity target)) return;
        long now = System.currentTimeMillis();
        combo = target == last && now - lastHit < window.get() * 1000 ? combo + 1 : 1;
        last = target;
        lastHit = now;
        String text = kanji(combo) + (combo >= 3 ? " 連撃" : "");
        popups.removeIf(p -> p.target != target);
        popups.add(new Popup(target, text, combo, now));
        if (rings.isEnabled()) flashes.add(new Flash(target.getBoundingBox().getCenter(), Math.max(0.6, target.getBbWidth()), combo, now));
        if (sound.isEnabled()) ClientSounds.play(ClientSounds.Sound.combo((combo - 1) % 8), 0.7f);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        long now = System.currentTimeMillis();
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        int newest = popups.isEmpty() ? -1 : popups.size() - 1;
        for (int i = 0; i < popups.size(); i++) {
            Popup popup = popups.get(i);
            float t = (now - popup.start) / 1000f;
            boolean current = i == newest;
            float life = current ? window.getFloat() + 0.3f : 0.45f;
            if (t > life) continue;
            float pop = t < 0.14f ? 1.8f - 0.8f * t / 0.14f : 1;
            float rise = current ? Math.min(t, 0.3f) * 0.6f : 0.18f + t * 1.2f;
            float alpha = current ? (t > life - 0.3f ? (life - t) / 0.3f : 1) : 1 - t / life;
            Vec3 head = popup.target.getPosition(partial).add(0, popup.target.getBbHeight() + 0.75 + rise, 0);
            float scale = (0.45f + Math.min(0.35f, popup.combo * 0.03f)) * pop;
            int color = Color.withAlpha(heat(popup.combo), Math.clamp(alpha, 0, 1));
            Gizmos.billboardText(popup.text, head, new TextGizmo.Style(color, scale, OptionalDouble.empty()));
        }
        popups.removeIf(p -> (now - p.start) / 1000f > window.get() + 0.4f);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (Iterator<Flash> iterator = flashes.iterator(); iterator.hasNext(); ) {
            Flash flash = iterator.next();
            float t = (now - flash.start) / 450f;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            float eased = 1 - (1 - t) * (1 - t);
            int color = Color.withAlpha(heat(flash.combo), 0.8f * (1 - t));
            Vec3[] axes = JapanFx.billboard(camera, flash.center);
            double radius = flash.radius * (0.6 + 0.9 * eased);
            int segments = 40;
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2 * i / segments;
                double a1 = Math.PI * 2 * (i + 1) / segments;
                Vec3 p0 = flash.center.add(axes[0].scale(Math.cos(a0) * radius)).add(axes[1].scale(Math.sin(a0) * radius));
                Vec3 p1 = flash.center.add(axes[0].scale(Math.cos(a1) * radius)).add(axes[1].scale(Math.sin(a1) * radius));
                JapanFx.streak(light, camera, p0, p1, 0.05 * (1 - t) + 0.01, color, color);
            }
        }
        light.submit();
    }
}
