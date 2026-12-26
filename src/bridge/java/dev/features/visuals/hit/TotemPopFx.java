package dev.features.visuals.hit;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.misc.TotemPops;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** A golden burst, rings and a "POP ×N" label when someone's totem saves them. */
public class TotemPopFx extends Module {
    private static final float LIFE = 1.8f;
    private static final int GOLD = 0xFFFFD34D;
    private static final int GREEN = 0xFF7CFF6B;
    private static final int SPARKS = 36;

    private final ModeSetting style = add(new ModeSetting("Style", "Totem: gold and green like the totem itself. Or the shared palettes and your own colors",
        "Totem", withTotem()));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final BooleanSetting label = add(new BooleanSetting("Label", "A POP ×N label over the head", true));
    private final BooleanSetting self = add(new BooleanSetting("Self", "Show it for your own totems too", true));
    private final BooleanSetting players = add(new BooleanSetting("Only Players", "Ignore mobs that use totems", true));
    private final NumberSetting scale = add(new NumberSetting("Scale", "", 1, 0.5, 2, 0.05));

    private record Pop(int entity, Vec3 at, float height, long start, int count, long seed) {
    }

    private final List<Pop> pops = new ArrayList<>();
    private final Map<Integer, Integer> counts = new HashMap<>();
    private final long start = System.currentTimeMillis();

    public TotemPopFx() {
        super("TotemPopFx", "A golden burst and a POP ×N label when a totem saves someone", Category.RENDER);
    }

    private static List<String> withTotem() {
        List<String> styles = new ArrayList<>();
        styles.add("Totem");
        styles.addAll(ColorFx.STYLES);
        return styles;
    }

    @Override
    protected void onDisable() {
        pops.clear();
        counts.clear();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        pops.clear();
        counts.clear();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        pops.clear();
        counts.clear();
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundEntityEventPacket packet)) return;
        byte id = packet.getEventId();
        if (id != EntityEvent.PROTECTED_FROM_DEATH && id != EntityEvent.DEATH) return;
        Minecraft.getInstance().execute(() -> handle(packet, id));
    }

    private void handle(ClientboundEntityEventPacket packet, byte id) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc.level == null || mc.player == null) return;
        Entity entity = packet.getEntity(mc.level);
        if (!(entity instanceof LivingEntity living)) return;
        if (id == EntityEvent.DEATH) {
            counts.remove(living.getId());
            return;
        }
        pop(living);
    }

    /** Starts the effect on an entity; also used by the game tests. */
    public void pop(LivingEntity living) {
        Minecraft mc = Minecraft.getInstance();
        if (living == mc.player && !self.isEnabled()) return;
        if (players.isEnabled() && !(living instanceof Player)) return;
        int count = counts.merge(living.getId(), 1, Integer::sum);
        TotemPops tracker = Ruhtles.MODULES.get(TotemPops.class);
        if (tracker.isEnabled() && living instanceof Player player) {
            Integer tracked = tracker.counts().get(player.getGameProfile().name());
            if (tracked != null) count = Math.max(count, tracked);
        }
        pops.add(new Pop(living.getId(), living.position(), living.getBbHeight(), System.currentTimeMillis(), count, living.getId() * 7919L + count));
    }

    private int tint(float position, float time) {
        if (style.is("Totem")) {
            float wave = 0.5f + 0.5f * (float) Math.sin((position + time * 0.4f) * Math.PI * 2);
            return Color.lerp(GOLD, GREEN, wave * 0.55f);
        }
        return ColorFx.color(style, color, color2, position, time);
    }

    private Vec3 anchor(Pop pop, float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        Entity entity = mc.level == null ? null : mc.level.getEntity(pop.entity);
        return entity != null ? entity.getPosition(partialTicks) : pop.at;
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        if (pops.isEmpty()) return;
        long now = System.currentTimeMillis();
        float time = (now - start) / 1000f;
        Vec3 camera = event.world.camera();
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        double s = scale.get();
        for (Iterator<Pop> iterator = pops.iterator(); iterator.hasNext(); ) {
            Pop pop = iterator.next();
            float t = (now - pop.start) / 1000f / LIFE;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            Vec3 feet = anchor(pop, event.partialTicks);
            Vec3 chest = feet.add(0, pop.height * 0.55, 0);
            float fade = 1 - t;

            // the flash at the moment of the pop
            float flash = Math.max(0, 1 - t * 5);
            JapanFx.glow(light, camera, chest, (0.6 + 1.6 * (1 - flash)) * s, ColorFx.withAlpha(Color.lerp(tint(0, time), 0xFFFFFFFF, 0.5f), flash * 0.9f));

            // two rings run out along the ground, the second a moment later
            for (int r = 0; r < 2; r++) {
                float rt = Math.clamp((t - r * 0.12f) / 0.7f, 0, 1);
                if (rt <= 0 || rt >= 1) continue;
                double eased = 1 - Math.pow(1 - rt, 3);
                JapanFx.ring(light, feet.add(0, 0.03, 0), (0.3 + 2.4 * eased) * s, 0.09 * s, ColorFx.withAlpha(tint(r * 0.5f, time), (1 - rt) * 0.9f), 64);
            }

            // a ring climbs up the body and widens
            float climb = Math.clamp(t / 0.6f, 0, 1);
            if (climb < 1) {
                double eased = 1 - Math.pow(1 - climb, 2);
                JapanFx.ring(light, feet.add(0, pop.height * eased * 1.15, 0), (0.45 + 0.35 * eased) * s, 0.06 * s,
                    ColorFx.withAlpha(tint(0.25f, time), (1 - climb) * 0.95f), 48);
            }

            // sparks burst out and fall back down
            java.util.Random random = new java.util.Random(pop.seed);
            float seconds = t * LIFE;
            for (int i = 0; i < SPARKS; i++) {
                double a = random.nextDouble() * Math.PI * 2;
                double out = (1.4 + random.nextDouble() * 2.2) * s;
                double up = (2.8 + random.nextDouble() * 3.2) * s;
                double delay = random.nextDouble() * 0.12;
                double st = Math.max(0, seconds - delay);
                if (st <= 0) continue;
                double drag = (1 - Math.exp(-st * 2.2)) / 2.2;
                Vec3 p = chest.add(Math.cos(a) * out * drag, up * drag - 4.5 * st * st * 0.5 * s, Math.sin(a) * out * drag);
                double pt = Math.max(0, st - 0.05);
                double pdrag = (1 - Math.exp(-pt * 2.2)) / 2.2;
                Vec3 q = chest.add(Math.cos(a) * out * pdrag, up * pdrag - 4.5 * pt * pt * 0.5 * s, Math.sin(a) * out * pdrag);
                int c = tint(i / (float) SPARKS, time);
                JapanFx.streak(light, camera, q, p, 0.05 * s, ColorFx.withAlpha(c, 0), ColorFx.withAlpha(c, fade));
            }
        }
        light.submit();
    }

    @EventHandler
    private void onRenderHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!label.isEnabled() || pops.isEmpty() || mc.gui.hud.isHidden()) return;
        long now = System.currentTimeMillis();
        float time = (now - start) / 1000f;
        Renderer2D r = event.renderer;
        for (Pop pop : pops) {
            float t = (now - pop.start) / 1000f / LIFE;
            Vec3 feet = anchor(pop, event.tickDelta);
            float[] at = Projector.toScreen(feet.add(0, pop.height + 0.45 + t * 0.6, 0));
            if (at == null) continue;
            // pops in big, settles, then fades
            float pop01 = Math.min(1, t * LIFE / 0.18f);
            float bounce = pop01 < 1 ? 0.4f + 1.0f * (float) Math.sin(pop01 * Math.PI * 0.75) : 1;
            float alpha = t > 0.7f ? 1 - (t - 0.7f) / 0.3f : 1;
            float size = 13 * scale.getFloat() * bounce;
            String text = "POP ×" + pop.count;
            float width = Theme.BOLD.width(text, size);
            float x = at[0] - width / 2;
            float y = Theme.textY(Theme.BOLD, size, at[1]);
            int c = tint(0, time);
            r.shadow(at[0] - width / 2 - 6, at[1] - size * 0.7f, width + 12, size * 1.4f, size * 0.7f, 10, Color.withAlpha(c, 0.3f * alpha));
            r.text(Theme.BOLD, text, x, y, size, Color.withAlpha(0xFF1A1206, alpha), 0.22f, 0);
            r.text(Theme.BOLD, text, x, y, size, Color.withAlpha(c, alpha));
        }
    }
}
