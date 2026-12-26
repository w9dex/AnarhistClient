package dev.ui.menu;

import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.render.RenderOverlayEvent;
import dev.features.visuals.screen.ClickGui;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.TextField;
import dev.ui.kit.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public abstract class GlassScreen extends Screen {
    protected static final float RADIUS = 10;
    protected static final int PLATE = 0xFF000000;
    protected static final int PLATE_HOVER = 0xFF111113;
    protected static final int GREEN = 0xFF5BD178;
    protected static final int YELLOW = 0xFFF2C94C;
    protected static final float ICON_WEIGHT = 0.07f;

    protected final @Nullable Screen parent;
    protected final Theme theme = new Theme();
    protected final GuiContext context = new GuiContext();
    protected final List<TextField> fields = new ArrayList<>();
    private final Map<String, Animation> hovers = new HashMap<>();
    private final Map<String, Spring> presses = new HashMap<>();
    private final List<Region> regions = new ArrayList<>();
    private List<Region> lastRegions = new ArrayList<>();
    protected float time;
    private long lastFrame;
    protected float delta;
    protected float mouseX;
    protected float mouseY;

    private record Region(float x, float y, float w, float h, @Nullable String key, Runnable action) {
    }

    protected GlassScreen(String title, @Nullable Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    protected abstract float contentWidth();

    protected abstract float contentHeight();

    protected abstract void draw(Renderer2D r, float x, float y);

    protected void submit(TextField field) {
    }

    @Override
    protected void init() {
        minecraft.textInputManager().startTextInput(this);
    }

    @Override
    public void added() {
        lastFrame = 0;
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    @Override
    public void removed() {
        Ruhtles.EVENT_BUS.unsubscribe(this);
        minecraft.textInputManager().stopTextInput(this);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        if (minecraft == null || minecraft.level == null) extractPanorama(graphics, a);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    protected float fit() {
        return Math.min(1, Math.min(height / (contentHeight() + 40), width / (contentWidth() + 32)));
    }

    protected float in(float delay) {
        return Animation.easeOutCubic(Animation.clamp01((time - delay) / 0.45f));
    }

    protected boolean over(float x, float y, float w, float h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    protected float hover(String key, boolean over) {
        float speed = theme.speed > 0 ? theme.speed : 22;
        return hovers.computeIfAbsent(key, k -> new Animation(0)).update(over ? 1 : 0, delta, speed * 1.2f);
    }

    protected float press(String key) {
        float speed = theme.speed > 0 ? theme.speed : 22;
        return presses.computeIfAbsent(key, k -> new Spring(0)).update(0, delta * speed / 14, 600, 14);
    }

    protected void region(float x, float y, float w, float h, @Nullable String key, Runnable action) {
        regions.add(new Region(x, y, w, h, key, action));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onRender(RenderOverlayEvent event) {
        if (minecraft == null || minecraft.gui.screen() != this) return;
        Renderer2D r = event.renderer;
        long now = System.nanoTime();
        delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        time += delta;
        try {
            if (Ruhtles.MODULES != null) theme.update(Ruhtles.MODULES.get(ClickGui.class));
        } catch (RuntimeException ignored) {
        }
        if (theme.speed <= 0) theme.speed = 22;
        float fit = fit();
        float sw = r.width();
        float sh = r.height();
        float w = sw / fit;
        float h = sh / fit;
        mouseX = (float) event.mouseX / fit;
        mouseY = (float) event.mouseY / fit;

        r.pushAlpha(Animation.easeOutCubic(Animation.clamp01(time * 2.5f)));
        r.blur(0, 0, sw, sh, 0, 5);
        r.verticalGradient(0, 0, sw, sh, 0, Color.withAlpha(Color.BLACK, 0.4f), Color.withAlpha(Color.BLACK, 0.8f));
        r.popAlpha();

        context.renderer = r;
        context.theme = theme;
        context.mouseX = mouseX;
        context.mouseY = mouseY;
        context.delta = delta;
        context.time = time;
        context.screenWidth = w;
        context.screenHeight = h;
        context.hoverAllowed = true;

        regions.clear();
        r.push();
        r.scale(fit, fit);
        float x = (float) Math.floor(w / 2 - contentWidth() / 2);
        float y = (float) Math.floor(Math.max(16, (h - contentHeight()) * 0.45f));
        draw(r, x, y);
        r.pop();
        lastRegions = new ArrayList<>(regions);
    }

    protected void header(Renderer2D r, Icon icon, String title, String subtitle, int subtitleColor, float x, float y) {
        float a = in(0);
        r.pushAlpha(a);
        r.push();
        r.translate(0, (1 - a) * -8);
        float breathe = 0.5f + 0.5f * (float) Math.sin(time * 1.4f);
        r.shadow(x - 6, y - 4, 44, 40, 20, 50, Color.multiplyAlpha(theme.accent, 0.25f + 0.08f * breathe));
        r.rect(x, y, 32, 32, RADIUS, PLATE);
        r.icon(icon, x + 16, y + 16, 15, Theme.icon(theme.accent), ICON_WEIGHT);
        r.text(Theme.BOLD, title, x + 44, Theme.textY(Theme.BOLD, 18, y + 9), 18, Color.WHITE);
        r.text(Theme.MEDIUM, subtitle, x + 44, Theme.textY(Theme.MEDIUM, 10, y + 25), 10, subtitleColor);
        r.pop();
        r.popAlpha();
    }

    protected void button(Renderer2D r, String key, float x, float y, float w, float h, @Nullable Icon icon, String label, int color,
                          boolean lit, float in, Runnable action) {
        if (in <= 0.01f) return;
        boolean over = in > 0.6f && over(x, y, w, h);
        float hv = hover(key, over);
        float p = press(key);
        float s = (0.92f + 0.08f * in) * (1 - p * 0.03f);
        float cx = x + w / 2;
        float cy = y + h / 2;
        r.push();
        r.translate(cx, cy + (1 - in) * 6);
        r.scale(s, s);
        r.translate(-cx, -cy);
        r.pushAlpha(Animation.clamp01(in));
        r.rect(x, y, w, h, RADIUS, Color.lerp(PLATE, PLATE_HOVER, hv));
        if (lit) r.outline(x, y, w, h, RADIUS, 1, Color.multiplyAlpha(color, 0.35f + 0.2f * hv));
        else if (hv > 0.01f) r.outline(x, y, w, h, RADIUS, 1, Color.withAlpha(Color.WHITE, 0.06f * hv));
        int iconColor = lit ? color : Color.lerp(Color.withAlpha(Color.WHITE, 0.55f), color, hv);
        float size = 10.5f;
        if (label.isEmpty()) {
            if (icon != null) r.icon(icon, cx, cy, 12, iconColor, ICON_WEIGHT);
        } else {
            float lw = Theme.MEDIUM.width(label, size);
            float total = lw + (icon != null ? 18 : 0);
            float lx = cx - total / 2;
            if (icon != null) {
                r.icon(icon, lx + 6, cy, 11, iconColor, ICON_WEIGHT);
                lx += 18;
            }
            int textColor = lit ? Color.lerp(color, Color.WHITE, 0.3f * hv) : Color.withAlpha(Color.WHITE, 0.75f + 0.25f * hv);
            r.text(Theme.MEDIUM, label, lx, Theme.textY(Theme.MEDIUM, size, cy), size, textColor);
        }
        r.popAlpha();
        r.pop();
        region(x, y, w, h, key, action);
    }

    protected void field(Renderer2D r, TextField field, float x, float y, float w, float h, float in) {
        if (in <= 0.01f) return;
        r.pushAlpha(in);
        field.render(context, r, x, y + (1 - in) * 6, w, h);
        r.popAlpha();
        region(x, y, w, h, null, () -> field.focused = true);
    }

    protected void caption(Renderer2D r, String text, float x, float y, float in) {
        r.text(Theme.MEDIUM, text, x + 2, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, y), Theme.HINT_SIZE, Color.multiplyAlpha(Theme.LABEL, in));
    }

    protected static String fitText(String text, float size, float width) {
        if (Theme.MEDIUM.width(text, size) <= width) return text;
        String s = text;
        while (s.length() > 1 && Theme.MEDIUM.width(s + "…", size) > width) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private float scrollTarget;
    private final Animation scroll = new Animation(0);
    private final Animation barShown = new Animation(0);
    private float lastScrollTime = -10;
    private float listX, listY, listW, listH, listContent;
    private boolean dragging;
    private float dragFrom, dragScroll;
    private final Map<String, Animation> presence = new HashMap<>();
    private List<String> displayed = new ArrayList<>();
    private static final float FADE = 14;

    protected float beginList(Renderer2D r, float x, float y, float w, float h, float content) {
        listX = x;
        listY = y;
        listW = w;
        listH = h;
        listContent = content;
        float max = Math.max(0, content - h);
        if (dragging) {
            float track = h - Math.max(18, h * h / Math.max(content, 1));
            scrollTarget = dragScroll + (mouseY - dragFrom) * (track > 0 ? max / track : 0);
        }
        scrollTarget = Math.clamp(scrollTarget, 0, max);
        float offset = scroll.update(scrollTarget, delta, theme.speed * 0.6f);
        r.pushClip(x - 4, y, w + 8, h);
        return offset;
    }

    protected float edgeFade(float y, float h) {
        float top = Animation.clamp01((y + h - listY) / FADE);
        float bottom = Animation.clamp01((listY + listH - y) / FADE);
        boolean scrollable = listContent > listH;
        return scrollable ? Math.min(top, bottom) : 1;
    }

    protected boolean overList() {
        return over(listX, listY, listW, listH);
    }

    protected void endList(Renderer2D r) {
        r.popClip();
        if (listContent <= listH) return;
        boolean overBar = over(listX + listW + 2, listY, 8, listH);
        float shown = barShown.update(dragging || overBar || time - lastScrollTime < 0.9f ? 1 : 0.0f, delta, theme.speed * 0.5f);
        if (shown < 0.01f) return;
        float thumb = Math.max(18, listH * listH / listContent);
        float t = scroll.get() / (listContent - listH);
        float ty = listY + (listH - thumb) * Animation.clamp01(t);
        float w = 2 + (overBar || dragging ? 1.5f : 0) * shown;
        r.rect(listX + listW + 5 - w / 2, listY, w, listH, w / 2, Color.withAlpha(Color.WHITE, 0.04f * shown));
        r.rect(listX + listW + 5 - w / 2, ty, w, thumb, w / 2, Color.multiplyAlpha(theme.accent, (dragging ? 0.9f : 0.6f) * shown));
    }

    protected void scrollTo(float rowTop, float rowHeight) {
        if (rowTop < scrollTarget) scrollTarget = rowTop;
        else if (rowTop + rowHeight > scrollTarget + listH) scrollTarget = rowTop + rowHeight - listH;
    }

    protected List<String> reconcile(List<String> keys) {
        List<String> out = new ArrayList<>(keys);
        for (int i = 0; i < displayed.size(); i++) {
            String k = displayed.get(i);
            if (!keys.contains(k)) {
                Animation a = presence.get(k);
                if (a != null && a.get() > 0.01f) out.add(Math.min(i, out.size()), k);
                else presence.remove(k);
            }
        }
        displayed = out;
        return out;
    }

    protected float presence(String key, boolean alive) {
        return Animation.easeInOutCubic(presence.computeIfAbsent(key, k -> new Animation(0)).update(alive ? 1 : 0, delta, theme.speed * 0.45f));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY != 0) {
            scrollTarget -= (float) scrollY * 34;
            lastScrollTime = time;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    private final Map<String, String[]> statusText = new HashMap<>();
    private final Map<String, int[]> statusColor = new HashMap<>();

    protected void status(Renderer2D r, String key, String text, int color, float x, float y, float size, float in, boolean centered) {
        String[] t = statusText.computeIfAbsent(key, k -> new String[] { text, "" });
        int[] c = statusColor.computeIfAbsent(key, k -> new int[] { color, color });
        Animation a = hovers.computeIfAbsent("status:" + key, k -> new Animation(1));
        if (!t[0].equals(text)) {
            t[1] = t[0];
            c[1] = c[0];
            t[0] = text;
            a.set(0);
        }
        c[0] = color;
        float p = Animation.easeOutCubic(a.update(1, delta, theme.speed * 0.5f));
        if (p < 0.999f && !t[1].isEmpty()) line(r, t[1], x, y - p * 6, size, Color.multiplyAlpha(c[1], (1 - p) * in), centered);
        if (!t[0].isEmpty()) line(r, t[0], x, y + (1 - p) * 6, size, Color.multiplyAlpha(c[0], p * in), centered);
    }

    private static void line(Renderer2D r, String text, float x, float y, float size, int color, boolean centered) {
        if (centered) r.centeredText(Theme.MEDIUM, text, x, Theme.textY(Theme.MEDIUM, size, y), size, color);
        else r.text(Theme.MEDIUM, text, x, Theme.textY(Theme.MEDIUM, size, y), size, color);
    }

    protected void toggle(Renderer2D r, String key, float x, float y, float w, float h, Icon icon, String label, boolean on, int color, float in, Runnable action) {
        if (in <= 0.01f) return;
        boolean over = in > 0.6f && over(x, y, w, h);
        float hv = hover(key, over);
        float knob = Animation.easeInOutCubic(hovers.computeIfAbsent("knob:" + key, k -> new Animation(on ? 1 : 0)).update(on ? 1 : 0, delta, theme.speed * 0.6f));
        float p = press(key);
        float s = (0.92f + 0.08f * in) * (1 - p * 0.03f);
        float cx = x + w / 2;
        float cy = y + h / 2;
        r.push();
        r.translate(cx, cy + (1 - in) * 6);
        r.scale(s, s);
        r.translate(-cx, -cy);
        r.pushAlpha(Animation.clamp01(in));
        r.rect(x, y, w, h, RADIUS, Color.lerp(PLATE, PLATE_HOVER, hv));
        r.outline(x, y, w, h, RADIUS, 1, Color.lerp(Color.withAlpha(Color.WHITE, 0.05f * hv), Color.multiplyAlpha(color, 0.35f), knob));
        r.icon(icon, x + 14, cy, 11, Color.lerp(Color.withAlpha(Color.WHITE, 0.55f + 0.2f * hv), color, knob), ICON_WEIGHT);
        r.text(Theme.MEDIUM, label, x + 26, Theme.textY(Theme.MEDIUM, 10.5f, cy), 10.5f, Color.withAlpha(Color.WHITE, 0.75f + 0.25f * Math.max(hv, knob)));
        float sw = 22, sh = 12;
        float sx = x + w - sw - 9;
        r.rect(sx, cy - sh / 2, sw, sh, sh / 2, Color.lerp(Theme.SWITCH_OFF, Color.multiplyAlpha(color, 0.85f), knob));
        float kx = sx + sh / 2 + (sw - sh) * knob;
        float squash = 1 + 0.25f * (float) Math.sin(knob * Math.PI);
        r.rect(kx - 4 * squash, cy - 4, 8 * squash, 8, 4, Color.lerp(Theme.KNOB_OFF, Color.WHITE, knob));
        r.popAlpha();
        r.pop();
        region(x, y, w, h, key, action);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        float fit = fit();
        float x = (float) event.x() / fit;
        float y = (float) event.y() / fit;
        for (TextField f : fields) f.focused = false;
        if (listContent > listH && x >= listX + listW + 1 && x < listX + listW + 10 && y >= listY && y < listY + listH) {
            float thumb = Math.max(18, listH * listH / listContent);
            float ty = listY + (listH - thumb) * Animation.clamp01(scroll.get() / (listContent - listH));
            if (y < ty || y > ty + thumb) scrollTarget = Math.clamp((y - listY - thumb / 2) / (listH - thumb), 0, 1) * (listContent - listH);
            dragging = true;
            dragFrom = y;
            dragScroll = scrollTarget;
            return true;
        }
        for (int i = lastRegions.size() - 1; i >= 0; i--) {
            Region g = lastRegions.get(i);
            if (x >= g.x && x < g.x + g.w && y >= g.y && y < g.y + g.h) {
                if (g.key != null) {
                    presses.computeIfAbsent(g.key, k -> new Spring(0)).kick(8);
                    minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
                }
                g.action.run();
                return true;
            }
        }
        return false;
    }

    protected @Nullable TextField focusedField() {
        for (TextField f : fields) if (f.focused) return f;
        return null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        TextField focused = focusedField();
        if (focused != null) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                submit(focused);
            } else if (key == InputConstants.KEY_TAB) {
                int i = fields.indexOf(focused);
                focused.focused = false;
                fields.get((i + (event.hasShiftDown() ? fields.size() - 1 : 1)) % fields.size()).focused = true;
            } else {
                focused.keyPressed(key, event.hasControlDownWithQuirk());
            }
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (key == InputConstants.KEY_TAB && !fields.isEmpty()) {
            fields.get(0).focused = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        TextField focused = focusedField();
        if (focused != null) focused.charTyped(event.codepoint());
        return focused != null;
    }

    protected static String tr(String s) {
        return Lang.tr(s);
    }
}
