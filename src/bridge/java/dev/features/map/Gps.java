package dev.features.map;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import dev.ui.hud.Notifications;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public class Gps extends Module {
    private final NumberSetting arrive = add(new NumberSetting("Arrive", "Clears the mark this close, 0 never", 3, 0, 20, 0.5));

    private static final float ICON = 11;
    private static final float TEXT = 8.5f;
    private static final int CARD = 0xFF09090A;

    private static volatile @Nullable Gps instance;
    private @Nullable Vec3 target;
    private boolean findGround;
    private @Nullable String follow;
    private String name = "";
    private long setAt;
    private long arrivedAt;
    private final Animation appear = new Animation(0);
    private long lastFrame;

    public Gps() {
        super("GPS", "The .gps mark: a glowing pin with the distance over the place, seen through walls", Category.RENDER);
        instance = this;
    }

    public static Gps get() {
        return instance;
    }

    public void set(double x, @Nullable Double y, double z, String label) {
        Minecraft mc = Minecraft.getInstance();
        double height = y != null ? y : mc.player != null ? mc.player.getY() : 64;
        target = new Vec3(x, height, z);
        findGround = y == null;
        follow = null;
        name = label;
        mark();
    }

    public void follow(Player player) {
        follow = player.getGameProfile().name();
        target = player.position();
        findGround = false;
        name = follow;
        mark();
    }

    private void mark() {
        setAt = System.currentTimeMillis();
        arrivedAt = 0;
        appear.set(0);
        if (!isEnabled()) setEnabled(true);
    }

    public void clear() {
        target = null;
        follow = null;
    }

    public @Nullable Vec3 target() {
        return target;
    }

    public String label() {
        return name;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || target == null) return;
        if (follow != null) {
            for (Player player : mc.level.players()) {
                if (player.getGameProfile().name().equalsIgnoreCase(follow)) target = player.position();
            }
        }
        if (findGround) {
            int x = (int) Math.floor(target.x);
            int z = (int) Math.floor(target.z);
            if (mc.level.hasChunkAt(new BlockPos(x, (int) mc.player.getY(), z))) {
                target = new Vec3(target.x, mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), target.z);
                findGround = false;
            }
        }
        double reach = arrive.get();
        if (reach > 0 && arrivedAt == 0 && System.currentTimeMillis() - setAt > 1500) {
            Vec3 feet = mc.player.position();
            double dx = feet.x - target.x;
            double dz = feet.z - target.z;
            if (dx * dx + dz * dz < reach * reach && Math.abs(feet.y - target.y) < 6) {
                arrivedAt = System.currentTimeMillis();
                Notifications.push("GPS", name.isEmpty() ? dev.ui.kit.Lang.tr("You have arrived") : dev.ui.kit.Lang.format("You have arrived at %s", name), Notifications.Kind.INFO, null);
            }
        }
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null || mc.player == null || mc.gui.hud.isHidden()) return;
        long nano = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((nano - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = nano;

        float out = arrivedAt == 0 ? 0 : Math.min(1, (System.currentTimeMillis() - arrivedAt) / 350f);
        if (out >= 1) {
            target = null;
            arrivedAt = 0;
            return;
        }
        float in = appear.update(1, delta, 9);
        float scale = Animation.easeOutBack(in) * (1 - Animation.easeInOutCubic(out));
        if (scale <= 0.01f) return;

        float[] screen = Projector.toScreen(target.add(0, 1.2, 0));
        if (screen == null) return;
        Renderer2D r = event.renderer;
        double distance = target.distanceTo(mc.player.position());
        String text = distance >= 1000 ? String.format(Locale.ROOT, "%.1fkm", distance / 1000) : Math.round(distance) + "m";

        float textWidth = Theme.MEDIUM.width(text, TEXT);
        float width = Math.max(ICON + 12, textWidth + 12);
        float height = 34;
        float cx = screen[0];
        float cy = screen[1];
        r.push();
        r.translate(cx, cy);
        r.scale(scale, scale);
        r.translate(-cx, -cy);
        r.pushAlpha(Math.min(1, in * 1.6f) * (1 - out));
        float left = cx - width / 2;
        float top = cy - height / 2;
        r.rect(left, top, width, height, 7, CARD);
        int accent = Theme.accentNow();
        float iconY = top + 12;
        r.shadow(cx - 4, iconY - 4, 8, 8, 4, 7, Color.withAlpha(accent, 0.55f));
        r.icon(IconFont.LUM_PIN, cx, iconY, ICON, accent);
        r.text(Theme.MEDIUM, text, cx - textWidth / 2, Theme.textY(Theme.MEDIUM, TEXT, top + 26), TEXT, 0xFFFFFFFF);
        r.popAlpha();
        r.pop();
    }
}
