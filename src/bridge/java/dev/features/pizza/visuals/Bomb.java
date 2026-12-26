package dev.features.pizza.visuals;

import dev.core.event.game.TickEvent;
import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import dev.features.pizza.logic.CherryPlayers;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public class Bomb extends Module {
    private static final String BOMB_MODEL = "46682552054efb28";
    public static final float FUSE = 40;

    private final BooleanSetting marker = add(new BooleanSetting("Marker", "The bomb through walls with its timer", true));
    private final BooleanSetting box = add(new BooleanSetting("Box", "A box around the bomb", true));
    private final BooleanSetting chams = add(new BooleanSetting("Chams", "The bomb glows through walls", true));
    private final dev.core.module.setting.ColorSetting color = add(new dev.core.module.setting.ColorSetting("Color", "", 0xFFFFD25A));

    private @Nullable Entity bomb;
    private int bombId = -1;
    private long plantedAt;

    public Bomb() {
        super("Bomb", "CherryPizza: the planted bomb through walls and its 40 seconds, timer in the HUD", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        bomb = null;
        bombId = -1;
    }

    private static boolean isBomb(Entity entity) {
        if (!(entity instanceof Display.ItemDisplay display) || display.getVehicle() != null) return false;
        Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
        if (state == null) return false;
        Identifier model = state.itemStack().get(DataComponents.ITEM_MODEL);
        return model != null && BOMB_MODEL.equals(model.getPath());
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity found = null;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (isBomb(entity)) {
                found = entity;
                break;
            }
        }
        if (found != null && found.getId() != bombId) {
            bombId = found.getId();
            plantedAt = System.currentTimeMillis();
        }
        if (found == null) bombId = -1;
        bomb = found;
    }

    private float left() {
        return FUSE - (System.currentTimeMillis() - plantedAt) / 1000f;
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden()) return;
        Renderer2D r = event.renderer;
        if (bomb != null) {
            float left = Math.max(0, left());
            double meters = bomb.position().distanceTo(mc.player.position());
            int color = left > 10 ? 0xFFFFD25A : left > 5 ? 0xFFFF9A4A : 0xFFFF4A4A;
            if (box.isEnabled()) drawBox(r, bomb.getPosition(event.tickDelta));
            if (marker.isEnabled()) {
                float[] at = Projector.toScreen(bomb.getPosition(event.tickDelta).add(0, 0.6, 0));
                if (at != null) {
                    String text = String.format(Locale.ROOT, "C4  %.1fs  %.0fm", left, meters);
                    float w = Theme.MEDIUM.width(text, 8) + 12;
                    r.rect(at[0] - w / 2, at[1] - 8, w, 16, 4, 0xC0101014);
                    r.rect(at[0] - w / 2, at[1] + 7, w * left / FUSE, 1, color);
                    r.text(Theme.MEDIUM, text, at[0] - w / 2 + 6, Theme.textY(Theme.MEDIUM, 8, at[1]), 8, color);
                }
            }
        }
    }

    private void drawBox(Renderer2D r, Vec3 at) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] p = Projector.toScreen(at.add((i & 1) == 0 ? -0.3 : 0.3, (i & 2) == 0 ? 0 : 0.35, (i & 4) == 0 ? -0.3 : 0.3));
            if (p == null) return;
            left = Math.min(left, p[0]);
            top = Math.min(top, p[1]);
            right = Math.max(right, p[0]);
            bottom = Math.max(bottom, p[1]);
        }
        float w = right - left;
        float h = bottom - top;
        if (!(w >= 1 && h >= 1) || w > 2000) return;
        int c = color.getColor();
        edges(r, left - 1, top - 1, w + 2, h + 2, 1, 0xB4000000);
        edges(r, left, top, w, h, 2, c);
        if (w > 4 && h > 4) edges(r, left + 2, top + 2, w - 4, h - 4, 1, 0xB4000000);
    }

    private static void edges(Renderer2D r, float x, float y, float w, float h, float t, int c) {
        r.rect(x, y, t, h, c);
        r.rect(x + t, y, w - t * 2, t, c);
        r.rect(x + w - t, y, t, h, c);
        r.rect(x + t, y + h - t, w - t * 2, t, c);
    }

    public static int chamsColor(Entity entity) {
        Bomb module = instance();
        if (module == null || !module.chams.isEnabled() || module.bomb != entity) return 0;
        return 0xFF000000 | module.color.getColor();
    }

    private static Bomb instance() {
        Bomb module = dev.boot.Ruhtles.MODULES == null ? null : dev.boot.Ruhtles.MODULES.get(Bomb.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public static boolean planted() {
        Bomb module = instance();
        return module != null && module.bomb != null;
    }

    public static float secondsLeft() {
        Bomb module = instance();
        return module == null || module.bomb == null ? Bomb.FUSE : module.left();
    }

    public @Nullable Vec3 bombPosition() {
        return bomb == null ? null : bomb.position();
    }
}
