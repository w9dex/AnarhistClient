package dev.features.pizza.visuals;

import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.event.world.PlaySoundEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SoundESP extends Module {
    private enum Kind { STEP, SHOT, RELOAD, LAND, OTHER }

    private final NumberSetting range = add(new NumberSetting("Range", "Sounds farther than this are skipped, in blocks", 40, 5, 120, 1));
    private final NumberSetting lifetime = add(new NumberSetting("Lifetime", "How long a ring stays, in seconds", 1.5, 0.3, 5, 0.1));
    private final NumberSetting ignore = add(new NumberSetting("Ignore Near", "Sounds closer than this are yours", 1.5, 0, 5, 0.1));
    private final BooleanSetting steps = add(new BooleanSetting("Steps", "Footsteps", true));
    private final BooleanSetting shots = add(new BooleanSetting("Shots", "Gunshots", true));
    private final BooleanSetting reloads = add(new BooleanSetting("Reloads", "Reloads", true));
    private final BooleanSetting landings = add(new BooleanSetting("Landings", "Landings after a jump or fall", true));
    private final BooleanSetting others = add(new BooleanSetting("Other Sounds", "Every other sound of the world", false));
    private final BooleanSetting arrows = add(new BooleanSetting("Arrows", "Arrows around the crosshair to sounds out of view", true));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "Rings show through walls", true));
    private final ColorSetting stepColor = add(new ColorSetting("Step Color", "", 0xFF7AD8FF));
    private final ColorSetting shotColor = add(new ColorSetting("Shot Color", "", 0xFFFF5050));
    private final ColorSetting otherColor = add(new ColorSetting("Other Color", "", 0xFFFFD25A));

    private record Heard(Vec3 at, long time, Kind kind) {
    }

    private final List<Heard> heard = new ArrayList<>();

    public SoundESP() {
        super("SoundESP", "CherryPizza: rings where steps, shots and reloads of others sound", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        heard.clear();
    }

    private static Kind kindOf(String id) {
        if (id.contains("step")) return Kind.STEP;
        if (id.contains("reload") || id.contains("clip") || id.contains("mag")) return Kind.RELOAD;
        if (id.contains("land") || id.contains("fall")) return Kind.LAND;
        if (id.contains("shoot") || id.contains("shot") || id.contains("fire") || id.contains("gun") || id.contains("explode")) return Kind.SHOT;
        return Kind.OTHER;
    }

    private boolean shown(Kind kind) {
        return switch (kind) {
            case STEP -> steps.isEnabled();
            case SHOT -> shots.isEnabled();
            case RELOAD -> reloads.isEnabled();
            case LAND -> landings.isEnabled();
            case OTHER -> others.isEnabled();
        };
    }

    private int colorOf(Kind kind) {
        return switch (kind) {
            case STEP, LAND -> stepColor.getColor();
            case SHOT -> shotColor.getColor();
            default -> otherColor.getColor();
        };
    }

    @EventHandler
    private void onSound(PlaySoundEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        SoundInstance sound = event.sound;
        if (player == null || sound == null || sound.isRelative() || sound.getAttenuation() == SoundInstance.Attenuation.NONE) return;
        Vec3 at = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        double distance = at.distanceTo(player.position());
        if (distance < ignore.get() || distance > range.get()) return;
        Kind kind = kindOf(String.valueOf(sound.getIdentifier()).toLowerCase(Locale.ROOT));
        if (!shown(kind)) return;
        long now = System.currentTimeMillis();
        for (Heard h : heard) {
            if (h.kind == kind && now - h.time < 120 && h.at.distanceToSqr(at) < 0.5) return;
        }
        if (heard.size() > 200) heard.removeFirst();
        heard.add(new Heard(at, now, kind));
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        long life = (long) (lifetime.get() * 1000);
        heard.removeIf(h -> now - h.time > life);
        if (heard.isEmpty()) return;
        World3D.Mesh mesh = event.world.mesh(throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        for (Heard h : heard) {
            float t = (now - h.time) / (float) life;
            int color = Color.multiplyAlpha(colorOf(h.kind), 1 - t);
            double size = h.kind == Kind.SHOT ? 1.6 : 0.9;
            Vec3 at = h.at.add(0, 0.05, 0);
            JapanFx.ring(mesh, at, 0.15 + size * t, 0.07, color, 32);
            if (t > 0.25) JapanFx.ring(mesh, at, 0.15 + size * (t - 0.25), 0.05, Color.multiplyAlpha(color, 0.6f), 32);
            JapanFx.glow(mesh, event.world.camera(), at.add(0, 0.1, 0), 0.15, Color.multiplyAlpha(color, 0.8f));
        }
        mesh.submit();
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!arrows.isEnabled() || player == null || heard.isEmpty() || mc.gui.hud.isHidden()) return;
        Renderer2D r = event.renderer;
        float w = r.width(), hgt = r.height();
        float cx = w / 2, cy = hgt / 2;
        float radius = Math.min(w, hgt) * 0.22f;
        long now = System.currentTimeMillis();
        long life = (long) (lifetime.get() * 1000);
        for (Heard h : heard) {
            float[] screen = Projector.toScreen(h.at);
            if (screen != null && screen[0] > 0 && screen[0] < w && screen[1] > 0 && screen[1] < hgt) continue;
            double dx = h.at.x - player.getX(), dz = h.at.z - player.getZ();
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float rel = (float) Math.toRadians(Mth.wrapDegrees(yaw - player.getYRot()));
            float sin = (float) Math.sin(rel), cos = (float) Math.cos(rel);
            float x = cx + sin * radius, y = cy - cos * radius;
            int color = Color.multiplyAlpha(colorOf(h.kind), 1 - (now - h.time) / (float) life);
            float tipX = x + sin * 7, tipY = y - cos * 7;
            float sideX = cos * 4, sideY = sin * 4;
            r.line(x + sideX, y + sideY, tipX, tipY, 2, color);
            r.line(x - sideX, y - sideY, tipX, tipY, 2, color);
            r.circle(x, y, 1.5f, color);
        }
    }
}
