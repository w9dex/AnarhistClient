package dev.ui.clickgui;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiPrefs;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import dev.boot.Ruhtles;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.render.RenderOverlayEvent;
import dev.core.module.Module;
import dev.features.visuals.screen.ClickGui;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.lib.Color;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

public final class RadialMenu {
    private static final int MAX_ITEMS = 8;
    private static final float RING = 78;
    private static final float BUBBLE = 21;
    private static final float PANEL = RING + 36;
    private static final float REACH = 60;
    private static final float DEAD_ZONE = 14;

    private static RadialMenu instance;

    private final ClickGui module;
    private final List<Module> items = new ArrayList<>();
    private final List<Animation> hovers = new ArrayList<>();
    private final Animation open = new Animation(0);
    private final Spring pick = new Spring(0);
    private final Animation arcShown = new Animation(0);
    private final Animation named = new Animation(0);
    private final TextSwap name = new TextSwap();
    private final TextSwap action = new TextSwap();
    private float arcAt = Float.NaN;
    private boolean held;
    private float pointerX;
    private float pointerY;
    private int selected = -1;
    private float time;
    private long lastFrame;

    private RadialMenu(ClickGui module) {
        this.module = module;
        for (int i = 0; i < MAX_ITEMS; i++) hovers.add(new Animation(0));
    }

    public static void install(ClickGui module) {
        if (instance != null) Ruhtles.EVENT_BUS.unsubscribe(instance);
        instance = new RadialMenu(module);
        Ruhtles.EVENT_BUS.subscribe(instance);
    }

    public static boolean capture(double dx, double dy) {
        RadialMenu menu = instance;
        if (menu == null || !menu.held) return false;
        float scale = 0.35f;
        menu.pointerX += (float) dx * scale;
        menu.pointerY += (float) dy * scale;
        float length = (float) Math.hypot(menu.pointerX, menu.pointerY);
        if (length > REACH) {
            menu.pointerX *= REACH / length;
            menu.pointerY *= REACH / length;
        }
        return true;
    }

    private void collect() {
        items.clear();
        for (Module m : GuiPrefs.favorites()) {
            if (items.size() < MAX_ITEMS && Ruhtles.MODULES.available(m)) items.add(m);
        }
        if (items.isEmpty()) {
            for (Module m : GuiPrefs.recent()) {
                if (items.size() < MAX_ITEMS && Ruhtles.MODULES.available(m)) items.add(m);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onKey(KeyEvent event) {
        if (!module.radialKey.isBound() || !module.radialKey.matches(event.key)) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.action == KeyAction.Press && !held) {
            if (mc.gui.screen() != null || mc.level == null) return;
            collect();
            held = true;
            pointerX = 0;
            pointerY = 0;
            selected = -1;
            event.setCancelled(true);
        } else if (event.action == KeyAction.Release && held) {
            held = false;
            if (selected >= 0 && selected < items.size()) {
                Module chosen = items.get(selected);
                chosen.toggle();
                GuiPrefs.touch(chosen);
                pick.kick(8);
            }
            event.setCancelled(true);
        } else if (held) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onRender(RenderOverlayEvent event) {
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        time += delta;
        if (held && Minecraft.getInstance().gui.screen() != null) held = false;
        float speed = 22 * module.animationSpeed.getFloat();
        float shown = open.update(held ? 1 : 0, delta, speed * (held ? 0.55f : 0.9f));
        if (shown <= 0.01f) return;

        Renderer2D r = event.renderer;
        float scale = module.scale.getFloat() * 1.25f / Math.max(1, r.scale());
        float centerX = r.width() / 2;
        float centerY = r.height() / 2;
        int accent = Theme.accentNow();

        int count = items.size();
        if (held) {
            float length = (float) Math.hypot(pointerX, pointerY);
            if (length < DEAD_ZONE || count == 0) {
                selected = -1;
            } else {
                double angle = Math.toDegrees(Math.atan2(pointerX, -pointerY));
                double step = 360.0 / count;
                selected = (int) Math.floorMod(Math.round(angle / step), count);
            }
        }

        float eased = Animation.easeOutBack(shown);
        r.push();
        r.translate(centerX, centerY);
        r.scale(scale * (0.85f + 0.15f * eased), scale * (0.85f + 0.15f * eased));
        r.pushAlpha(Math.min(1, shown * 1.6f));

        r.shadow(-PANEL, -PANEL + 6, PANEL * 2, PANEL * 2, PANEL, 24, 0x99000000);
        r.circle(0, 0, PANEL, Color.multiplyAlpha(Theme.POPOVER, 0.88f));
        r.circleOutline(0, 0, PANEL, 1, Theme.CARD_BORDER);

        if (count == 0) {
            r.centeredText(Theme.MEDIUM, Lang.tr("Nothing here yet"), 0, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, -7), Theme.LABEL_SIZE, Theme.LABEL);
            r.centeredText(Theme.REGULAR, Lang.tr("Star modules in the menu"), 0, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, 8), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }

        float arc = arcShown.update(selected >= 0 && count > 0 ? 1 : 0, delta, speed * 1.2f);
        if (count > 0) {
            float step = 360f / count;
            if (selected >= 0) {
                float target = selected * step;
                if (Float.isNaN(arcAt) || arc <= 0.01f) arcAt = target;
                float diff = ((target - arcAt) % 360 + 540) % 360 - 180;
                arcAt += diff * (1 - (float) Math.exp(-speed * 1.1f * delta));
            }
            if (arc > 0.01f && !Float.isNaN(arcAt)) {
                float half = (step / 2 - 6) * (0.6f + 0.4f * Animation.easeOutBack(arc));
                Icons.arc(r, 0, 0, PANEL - 6, arcAt - half, arcAt + half, 1.5f, Color.multiplyAlpha(accent, 0.55f * arc));
            }
        }

        for (int i = 0; i < count; i++) {
            Module m = items.get(i);
            double angle = Math.toRadians(i * 360.0 / count);
            float in = Animation.easeOutBack(Animation.stagger(shown, 0.08f + i * 0.04f, 0.6f));
            float distance = RING * (0.7f + 0.3f * in);
            float x = (float) Math.sin(angle) * distance;
            float y = (float) -Math.cos(angle) * distance;
            float hover = hovers.get(i).update(i == selected ? 1 : 0, delta, speed * 1.3f);
            float radius = BUBBLE * in * (1 + hover * 0.06f);
            if (radius <= 0.1f) continue;

            r.circle(x, y, radius, Color.lerp(Theme.CARD, Color.multiplyAlpha(accent, 0.18f), hover));
            Icon icon = Icons.category(m.category);
            int iconColor = Color.lerp(Theme.LABEL, accent, hover);
            r.icon(icon, x, y - 1, 12 * in, iconColor);
            if (m.isEnabled()) r.circle(x + radius * 0.62f, y - radius * 0.62f, 2.2f, accent);

            String label = Theme.REGULAR.trim(m.name, Theme.HINT_SIZE, 64);
            r.centeredText(Theme.REGULAR, label, x, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, y + radius + 9), Theme.HINT_SIZE, Color.lerp(Theme.MUTED, Theme.TEXT, hover));
        }

        if (count > 0) {
            float bump = pick.update(0, delta, 400, 14);
            float picked = named.update(selected >= 0 ? 1 : 0, delta, speed * 1.1f);
            if (selected >= 0) {
                Module m = items.get(selected);
                name.update(m.name, delta);
                action.update(Lang.tr(m.isEnabled() ? "turns off" : "turns on"), delta);
            }
            if (picked > 0.01f) {
                r.pushAlpha(picked);
                float rise = (1 - Animation.easeOutCubic(picked)) * 4;
                name.draw(r, Theme.MEDIUM, 0, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, -6 - bump + rise), Theme.LABEL_SIZE, Theme.TEXT, 0.5f);
                action.draw(r, Theme.REGULAR, 0, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, 9 + rise), Theme.DESCRIPTION_SIZE, Theme.MUTED, 0.5f);
                r.popAlpha();
            }
            if (picked < 0.99f) {
                r.centeredText(Theme.REGULAR, Lang.tr("Move the mouse to pick"), 0, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, picked * -4), Theme.DESCRIPTION_SIZE,
                    Color.multiplyAlpha(Theme.MUTED, 1 - picked));
            }
        }

        r.popAlpha();
        r.pop();
    }
}
