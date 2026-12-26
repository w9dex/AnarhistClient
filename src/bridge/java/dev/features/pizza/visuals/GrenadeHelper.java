package dev.features.pizza.visuals;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class GrenadeHelper extends Module {
    private static final float SMOKE_SECONDS = 18;
    private static final float FIRE_SECONDS = 7;

    private final BooleanSetting smokeTimer = add(new BooleanSetting("Smoke Timer", "A SMOKE label with the time left over every smoke", true));
    private final BooleanSetting molotov = add(new BooleanSetting("Molotov", "Where a molotov burns, its radius and the time left", true));
    private final BooleanSetting fireRadius = add(new BooleanSetting("Fire Radius", "A circle on the ground as far as the fire reaches", true)
        .visibleWhen(this.molotov::isEnabled));
    private final ColorSetting fireColor = add(new ColorSetting("Fire Color", "", 0xFFFF7A2E).visibleWhen(this.molotov::isEnabled));

    private final Map<Integer, Long> puffSeen = new HashMap<>();

    private static final class Fire {
        final List<Vec3> flames = new ArrayList<>();
        double spread;
        long started;
        long lastSeen;
        Vec3 center = Vec3.ZERO;
        double radius;

        void add(Vec3 at, double extra, long now) {
            if (flames.size() < 400) flames.add(at);
            spread = Math.max(spread, extra);
            lastSeen = now;
            Vec3 sum = Vec3.ZERO;
            for (Vec3 f : flames) sum = sum.add(f);
            center = sum.scale(1.0 / flames.size());
            double r = 0;
            for (Vec3 f : flames) r = Math.max(r, Math.hypot(f.x - center.x, f.z - center.z));
            radius = r + spread;
        }
    }

    private final List<Fire> fires = new ArrayList<>();

    public GrenadeHelper() {
        super("GrenadeHelper", "CherryPizza: smoke timers, molotov fire with its radius and timer", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        puffSeen.clear();
        fires.clear();
    }

    private static GrenadeHelper active() {
        GrenadeHelper module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(GrenadeHelper.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public static void particles(ClientboundLevelParticlesPacket packet) {
        GrenadeHelper module = active();
        if (module == null || !module.molotov.isEnabled()) return;
        var type = packet.particle().getType();
        if (type != ParticleTypes.FLAME && type != ParticleTypes.SMALL_FLAME && type != ParticleTypes.LAVA && type != ParticleTypes.SOUL_FIRE_FLAME) return;
        Vec3 at = new Vec3(packet.x(), packet.y(), packet.z());
        double extra = Math.max(packet.xDist(), packet.zDist()) * 2;
        long now = System.currentTimeMillis();
        for (Fire fire : module.fires) {
            if (Math.hypot(fire.center.x - at.x, fire.center.z - at.z) < 5 && Math.abs(fire.center.y - at.y) < 3) {
                fire.add(at, extra, now);
                return;
            }
        }
        Fire fire = new Fire();
        fire.started = now;
        fire.add(at, extra, now);
        module.fires.add(fire);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = System.currentTimeMillis();
        Set<Integer> puffs = new HashSet<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Display.ItemDisplay display && NoCherry.smokePuff(display)) {
                puffs.add(entity.getId());
                puffSeen.putIfAbsent(entity.getId(), now);
            }
        }
        puffSeen.keySet().retainAll(puffs);
        fires.removeIf(f -> now - f.lastSeen > 1000);
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gui.hud.isHidden()) return;
        Renderer2D r = event.renderer;
        long now = System.currentTimeMillis();
        if (smokeTimer.isEnabled() && !puffSeen.isEmpty()) drawSmokes(r, event.tickDelta, now);
        if (molotov.isEnabled()) {
            for (Fire fire : fires) {
                float left = Math.max(0, FIRE_SECONDS - (now - fire.started) / 1000f);
                int color = fireColor.getColor();
                if (fireRadius.isEnabled()) circle(r, fire.center, Math.max(fire.radius, 1), color);
                label(r, fire.center.add(0, 1, 0), String.format(Locale.ROOT, "FIRE %.1fs", left), left / FIRE_SECONDS, color);
            }
        }
    }

    private static void circle(Renderer2D r, Vec3 center, double radius, int color) {
        int steps = 48;
        float[] last = null;
        int dark = Color.withAlpha(0xFF000000, 0.45f);
        for (int i = 0; i <= steps; i++) {
            double a = Math.PI * 2 * i / steps;
            float[] p = Projector.toScreen(center.add(Math.cos(a) * radius, 0.05, Math.sin(a) * radius));
            if (p != null && last != null) {
                r.line(last[0], last[1], p[0], p[1], 3, dark);
                r.line(last[0], last[1], p[0], p[1], 1.5f, color);
            }
            last = p;
        }
    }

    private static void label(Renderer2D r, Vec3 at, String text, float share, int color) {
        float[] screen = Projector.toScreen(at);
        if (screen == null) return;
        float size = 8;
        float w = Theme.MEDIUM.width(text, size) + 10;
        r.rect(screen[0] - w / 2, screen[1] - 7, w, 14, 4, 0xB0101014);
        r.rect(screen[0] - w / 2, screen[1] + 6, w * Math.clamp(share, 0, 1), 1, color);
        r.text(Theme.MEDIUM, text, screen[0] - w / 2 + 5, Theme.textY(Theme.MEDIUM, size, screen[1]), size, color);
    }

    private void drawSmokes(Renderer2D r, float tickDelta, long now) {
        Minecraft mc = Minecraft.getInstance();
        List<double[]> clouds = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            Long seen = puffSeen.get(entity.getId());
            if (seen == null) continue;
            Vec3 pos = entity.getPosition(tickDelta);
            if (entity instanceof Display display && display.renderState() != null) {
                var t = display.renderState().transformation().get(1).translation();
                pos = pos.add(t.x(), t.y(), t.z());
            }
            double[] cloud = null;
            for (double[] c : clouds) {
                if (Math.pow(c[0] / c[4] - pos.x, 2) + Math.pow(c[2] / c[4] - pos.z, 2) < 25) {
                    cloud = c;
                    break;
                }
            }
            if (cloud == null) clouds.add(cloud = new double[] { 0, 0, 0, Double.MAX_VALUE, 0 });
            cloud[0] += pos.x;
            cloud[1] += pos.y;
            cloud[2] += pos.z;
            cloud[3] = Math.min(cloud[3], seen);
            cloud[4]++;
        }
        for (double[] c : clouds) {
            float left = SMOKE_SECONDS - (now - (long) c[3]) / 1000f;
            if (left <= 0) continue;
            label(r, new Vec3(c[0] / c[4], c[1] / c[4] + 1, c[2] / c[4]), String.format(Locale.ROOT, "SMOKE %.1fs", left), left / SMOKE_SECONDS, 0xFFFFFFFF);
        }
    }
}
