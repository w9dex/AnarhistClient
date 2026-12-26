package dev.features.browser;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Keys;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import com.mojang.blaze3d.platform.InputConstants;
import dev.features.browser.Chromium;
import dev.features.browser.WebView;
import dev.core.config.Profile;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class BrowserPanel {
    static final float SIDEBAR = 63;
    static final float MAIN = 665;
    static final float WIDTH = SIDEBAR + MAIN;
    static final float HEIGHT = 491;
    private static final float RADIUS = 15;
    private static final float[] ICON_TABS = { 190, 236, 282 };
    private static final float ICON_MODULES = 346;
    private static final float AVATAR_Y = 459;
    private static final float BAR_Y = 25;
    private static final float BAR_HEIGHT = 32;
    private static final float BUTTON_GAP = 38;
    private static final float PILL_X = 24 + BUTTON_GAP * 3;
    private static final float PILL_WIDTH = MAIN - 24 - PILL_X;
    private static final float VIEW_Y = 70;
    private static final float VIEW_HEIGHT = HEIGHT - VIEW_Y;
    private static final int MAX_TABS = 3;
    private static final String HOME = "https://www.google.com/";
    private static final String SEARCH = "https://www.google.com/search?q=";
    private static final float CSS_PER_UNIT = 1.5f;

    public static final int NONE = 0;
    static final int HANDLED = 1;
    public static final int BACK = 2;
    public static final int DRAG = 3;

    private static final int BUTTONS = 10;
    private static final int B_BACK = 0;
    private static final int B_FORWARD = 1;
    private static final int B_RELOAD = 2;
    private static final int B_ADDRESS = 3;
    private static final int B_MODULES = 4;
    private static final int B_TAB = 5;
    private static final int B_NEW = 8;
    private static final int B_RETRY = 9;

    private static final class Tab {
        String url;
        @Nullable WebView view;
        final Animation shown = new Animation(0);
        final Animation spin = new Animation(0);

        Tab(String url) {
            this.url = url;
        }

        String currentUrl() {
            return view != null ? view.url() : url;
        }
    }

    private static final List<Tab> TABS = new ArrayList<>();
    private static int selected;

    private final Animation[] hovers = new Animation[BUTTONS];
    private final Spring[] presses = new Spring[BUTTONS];
    private final Spring blob = new Spring(ICON_TABS[0]);
    private final Spring iconBounce = new Spring(0);
    private final Spring newTabSlot = new Spring(ICON_TABS[1]);
    private final Animation pageIn = new Animation(1);
    private final Animation loadBar = new Animation(0);
    private final Animation loadShown = new Animation(0);
    private final Animation setupBar = new Animation(0);
    private final Animation setupShown = new Animation(1);
    private final Animation errorShown = new Animation(0);
    private final Animation addressFocus = new Animation(0);
    private final Animation addressClearHover = new Animation(0);
    private final Animation reloadSpin = new Animation(1);
    private final Animation stopShown = new Animation(0);
    private final Animation pageFocusShown = new Animation(0);
    private final Spring addressWiggle = new Spring(0);
    private final Spring typedBump = new Spring(0);
    private final TextSwap stageText = new TextSwap();
    private int direction = 1;
    private String address = "";
    private boolean addressFocused;
    private boolean selectAll;
    private boolean pageFocused;
    private int pendingWidth;
    private int pendingHeight;
    private int pendingFrames;
    private float x;
    private float y;

    public BrowserPanel() {
        for (int i = 0; i < BUTTONS; i++) {
            hovers[i] = new Animation(0);
            presses[i] = new Spring(0);
        }
        if (TABS.isEmpty()) TABS.add(new Tab(HOME));
        selected = Math.clamp(selected, 0, TABS.size() - 1);
        blob.set(ICON_TABS[selected]);
        newTabSlot.set(ICON_TABS[Math.min(TABS.size(), MAX_TABS - 1)]);
        for (Tab tab : TABS) tab.shown.set(1);
    }

    float x() {
        return x;
    }

    float y() {
        return y;
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + HEIGHT;
    }

    public void popIcon() {
        iconBounce.set(0);
        iconBounce.kick(10);
    }

    private Tab current() {
        return TABS.get(selected);
    }

    private @Nullable WebView view() {
        return current().view;
    }

    private static boolean enabled() {
        return dev.boot.Ruhtles.MODULES.get(dev.features.visuals.screen.ClickGui.class).browser.isEnabled();
    }

    public static void closeViews() {
        for (Tab tab : TABS) {
            if (tab.view == null) continue;
            tab.view.close();
            tab.view = null;
        }
        dev.features.browser.Chromium.shutdown();
    }

    private void createViews() {
        if (!Chromium.ready()) return;
        for (Tab tab : TABS) {
            if (tab.view != null) continue;
            try {
                WebView view = new WebView(tab.url);
                view.popupHandler(this::openPopup);
                tab.view = view;
            } catch (RuntimeException e) {
                return;
            }
        }
    }

    private void openPopup(String url) {
        if (TABS.size() < MAX_TABS) openTab(url);
        else if (view() != null) view().load(url);
    }

    private void openTab(String url) {
        if (TABS.size() >= MAX_TABS) {
            presses[B_NEW].kick(-6);
            return;
        }
        TABS.add(new Tab(url));
        selectTab(TABS.size() - 1);
        presses[B_NEW].kick(6);
    }

    private void closeTab(int index) {
        if (index < 0 || index >= TABS.size()) return;
        Tab tab = TABS.remove(index);
        if (tab.view != null) tab.view.close();
        if (TABS.isEmpty()) TABS.add(new Tab(HOME));
        if (selected >= TABS.size() || selected > index) selected = Math.max(0, selected - 1);
        else if (selected == index) selected = Math.min(index, TABS.size() - 1);
        direction = -1;
        pageIn.set(0);
        pageFocused = false;
        iconBounce.kick(6);
    }

    private void selectTab(int index) {
        if (index == selected) {
            iconBounce.kick(6);
            return;
        }
        direction = Integer.compare(index, selected);
        if (view() != null) view().focus(false);
        selected = index;
        pageIn.set(0);
        pageFocused = false;
        addressFocused = false;
        iconBounce.set(0);
        iconBounce.kick(10);
        presses[B_TAB + index].kick(6);
    }

    public void renderPreview(GuiContext context, float x, float y) {
        render(context, x, y, 1, 0, false);
    }

    public void render(GuiContext context, float x, float y, float appear, float fade) {
        render(context, x, y, appear, fade, true);
    }

    private void render(GuiContext context, float x, float y, float appear, float fade, boolean live) {
        this.x = x;
        this.y = y;
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        if (live && enabled()) {
            if (Chromium.stage() == Chromium.Stage.IDLE) Chromium.start();
            createViews();
        }
        int hovered = context.hoverAllowed ? buttonAt(context.mouseX, context.mouseY) : -1;

        r.outerShadow(x, y, WIDTH, HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Theme.GLASS_SHADOW);
        if (theme.glass && fade > 0.02f) r.blur(x, y, SIDEBAR + RADIUS, HEIGHT, RADIUS, Theme.GLASS_BLUR * fade);

        renderMain(context, r, theme, appear, fade, hovered);

        int sidebar = theme.glass ? Theme.GLASS : 0xFF0B0B0D;
        r.rect(x, y, SIDEBAR, HEIGHT, RADIUS, 0, 0, RADIUS, sidebar);
        renderSidebar(context, r, theme, appear, hovered);
    }

    private void renderSidebar(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        float logoIn = Animation.easeOutBack(Animation.stagger(appear, 0.05f, 0.6f));
        r.push();
        float logoX = x + 32;
        float logoY = y + 33;
        r.translate(logoX, logoY);
        r.scale(logoIn, logoIn);
        r.translate(-logoX, -logoY);
        Icons.logo(r, logoX, logoY, 20, Color.WHITE);
        r.pop();

        float centerX = x + SIDEBAR / 2;
        float bounce = context.spring(iconBounce, 0, 420, 14);
        float blobY = context.spring(blob, ICON_TABS[selected], 260, 22);
        float stretch = Math.min(Math.abs(blob.velocity()) * 0.02f, 10);
        float blobIn = Animation.easeOutBack(Animation.stagger(appear, 0.1f, 0.5f));
        if (blobIn > 0.01f) r.rect(centerX - 18 * blobIn, y + blobY - 18 * blobIn - stretch / 2, 36 * blobIn, 36 * blobIn + stretch, 11, 0x14FFFFFF);

        for (int i = 0; i < TABS.size(); i++) {
            Tab tab = TABS.get(i);
            int index = B_TAB + i;
            float iconY = y + ICON_TABS[i];
            float born = Animation.easeOutBack(context.animate(tab.shown, 1, 1.2f));
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.12f + i * 0.05f, 0.5f)) * born;
            float hover = context.animate(hovers[index], hovered == index ? 1 : 0, 1.3f);
            float press = context.spring(presses[index], 0, 600, 14);
            float sel = Animation.clamp01(1 - Math.abs(blobY - ICON_TABS[i]) / 46);
            float tilt = i == selected ? bounce : 0;
            float size = 13 * in * (1 + hover * 0.1f - press * 0.08f + tilt * 0.05f);
            if (size < 0.01f) continue;
            int color = Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.58f * Math.max(sel, hover * 0.8f)));
            WebView view = tab.view;
            String letter = letter(tab.currentUrl());
            r.push();
            r.rotate(tilt * 2.5f, centerX, iconY);
            if (letter.isEmpty()) {
                r.icon(IconFont.FILL_GLOBE, centerX, iconY, size, color);
            } else {
                float textSize = size * 1.08f;
                r.centeredText(Theme.BOLD, letter, centerX, Theme.textY(Theme.BOLD, textSize, iconY), textSize, color);
            }
            r.pop();
            float spin = context.animate(tab.spin, view != null && view.loading() ? 1 : 0, 1.4f);
            if (spin > 0.01f) {
                float start = (context.time * 360 + i * 120) % 360;
                Icons.arc(r, centerX, iconY, 12.5f * in, start, start + 100 * spin, 1.4f, Color.multiplyAlpha(theme.accent, 0.9f * spin));
            }
            if (hovered == index) {
                String title = view != null && !view.title().isEmpty() ? view.title() : pretty(tab.currentUrl());
                context.tooltip(Theme.MEDIUM.trim(title, Theme.LABEL_SIZE, 260), Lang.tr("Middle click closes the tab"));
            }
        }

        boolean room = TABS.size() < MAX_TABS;
        float slotY = context.spring(newTabSlot, ICON_TABS[Math.min(TABS.size(), MAX_TABS - 1)], 300, 20);
        float plusHover = context.animate(hovers[B_NEW], hovered == B_NEW ? 1 : 0, 1.3f);
        float plusPress = context.spring(presses[B_NEW], 0, 600, 14);
        float plusShown = room ? Animation.easeOutBack(Animation.stagger(appear, 0.2f, 0.5f)) : 0;
        if (plusShown > 0.01f) {
            float s = 13 * plusShown * (1 + plusHover * 0.12f - plusPress * 0.1f);
            float cy = y + slotY;
            if (plusHover > 0.01f) r.circle(centerX, cy, 15 * plusShown, Color.withAlpha(Color.WHITE, 0.05f * plusHover));
            r.push();
            r.rotate(plusHover * 90, centerX, cy);
            Icons.plus(r, centerX, cy, s * 0.6f, Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.45f * plusHover)));
            r.pop();
            if (hovered == B_NEW) context.tooltip(Lang.tr("New tab"), Lang.tr("Ctrl T, up to three tabs"));
        }

        float lineIn = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        r.rect(centerX - 10 * lineIn, y + (ICON_TABS[2] + ICON_MODULES) / 2, 20 * lineIn, 1, 0.5f, 0x14FFFFFF);

        float hover = context.animate(hovers[B_MODULES], hovered == B_MODULES ? 1 : 0, 1.3f);
        float press = context.spring(presses[B_MODULES], 0, 600, 14);
        float modulesIn = Animation.easeOutBack(Animation.stagger(appear, 0.18f, 0.5f));
        float size = 13 * modulesIn * (1 + hover * 0.1f - press * 0.08f);
        if (size > 0.01f) Icons.grid(r, centerX, y + ICON_MODULES, size * 0.85f, Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.45f * hover)));
        if (hovered == B_MODULES) context.tooltip(Lang.tr("Modules"), Lang.tr("Back to the menu, or swipe down outside the window"));

        float avatarIn = Animation.easeOutBack(Animation.stagger(appear, 0.3f, 0.6f));
        float radius = 16 * avatarIn;
        if (radius > 0.1f) {
            r.texture(Profile.get().avatar(), centerX - radius, y + AVATAR_Y - radius, radius * 2, radius * 2, radius, Color.WHITE);
            r.circleOutline(centerX, y + AVATAR_Y, radius, 1, 0x1FFFFFFF);
        }
    }

    private void renderMain(GuiContext context, Renderer2D r, Theme theme, float appear, float fade, int hovered) {
        float mainX = x + SIDEBAR;
        r.rect(mainX - 1, y, MAIN + 1, HEIGHT, 0, RADIUS, RADIUS, 0, Color.BLACK);
        r.pushClip(mainX, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0);
        renderBar(context, r, theme, appear, hovered);
        renderPage(context, r, theme, appear, fade, hovered);
        r.popClip();
    }

    private void renderBar(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        float barIn = Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f));
        r.pushAlpha(barIn);
        r.push();
        r.translate(0, (1 - barIn) * -8);
        WebView view = view();
        boolean ready = view != null;
        float centerY = y + BAR_Y + BAR_HEIGHT / 2;
        for (int i = B_BACK; i <= B_RELOAD; i++) {
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.18f + i * 0.05f, 0.5f));
            if (in <= 0.01f) continue;
            boolean enabled = ready && switch (i) {
                case B_BACK -> view.canGoBack();
                case B_FORWARD -> view.canGoForward();
                default -> true;
            };
            float hover = context.animate(hovers[i], hovered == i && enabled ? 1 : 0, 1.3f);
            float press = context.spring(presses[i], 0, 600, 14);
            float cx = x + SIDEBAR + 24 + BAR_HEIGHT / 2 + i * BUTTON_GAP;
            float radius = BAR_HEIGHT / 2 * in * (1 + hover * 0.05f - press * 0.08f);
            r.circle(cx, centerY, radius, Color.lerp(Theme.FIELD, 0x12FFFFFF, hover * 0.6f));
            int color = Color.multiplyAlpha(Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(hover, enabled ? 0.45f : 0)), enabled ? 1 : 0.55f);
            if (i == B_RELOAD) {
                float stop = context.animate(stopShown, ready && view.loading() ? 1 : 0, 1.4f);
                float spin = Animation.easeOutCubic(context.animate(reloadSpin, 1, 0.9f));
                if (stop < 0.99f) {
                    r.pushAlpha(1 - stop);
                    r.push();
                    r.rotate(spin * 360 + press * 40, cx, centerY);
                    r.icon(IconFont.LUM_REFRESH, cx, centerY, 14 * in * (1 - stop * 0.3f), color);
                    r.pop();
                    r.popAlpha();
                }
                if (stop > 0.01f) {
                    r.pushAlpha(stop);
                    Icons.cross(r, cx, centerY, 7 * in * (0.7f + stop * 0.3f), color);
                    r.popAlpha();
                }
            } else {
                float nudge = (i == B_BACK ? -1 : 1) * press * 3;
                Icons.arrow(r, cx + nudge, centerY, 11 * in, i == B_BACK, color);
            }
        }
        if (hovered == B_BACK) context.tooltip(Lang.tr("Back"), Lang.tr("Alt Left or the side button of the mouse"));
        else if (hovered == B_FORWARD) context.tooltip(Lang.tr("Forward"), Lang.tr("Alt Right"));
        else if (hovered == B_RELOAD) context.tooltip(Lang.tr(ready && view.loading() ? "Stop" : "Reload"), Lang.tr("Ctrl R or F5"));

        renderAddress(context, r, theme, x + SIDEBAR + PILL_X, y + BAR_Y, view, hovered == B_ADDRESS);
        r.pop();
        r.popAlpha();
    }

    private void renderAddress(GuiContext context, Renderer2D r, Theme theme, float px, float py, @Nullable WebView view, boolean over) {
        float focus = context.animate(addressFocus, addressFocused ? 1 : 0, 1.2f);
        float hover = context.animate(hovers[B_ADDRESS], over ? 1 : 0, 1.2f);
        float wiggle = context.spring(addressWiggle, 0, 500, 12);
        float bump = context.spring(typedBump, 0, 700, 18);
        float radius = BAR_HEIGHT / 2;
        float centerY = py + BAR_HEIGHT / 2;
        if (focus > 0.01f) r.shadow(px, py, PILL_WIDTH, BAR_HEIGHT, radius, 8, Color.multiplyAlpha(theme.accent, 0.08f * focus));
        r.rect(px, py, PILL_WIDTH, BAR_HEIGHT, radius, Color.lerp(Theme.FIELD, 0x12FFFFFF, Math.max(hover * 0.6f, focus)));

        float iconX = px + 17;
        boolean loading = view != null && view.loading();
        r.push();
        r.rotate(wiggle * 12, iconX, centerY);
        if (addressFocused || view == null) {
            Icons.search(r, iconX - 0.5f, centerY - 0.5f, 3.6f, Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(focus, hover * 0.5f)));
        } else {
            r.icon(IconFont.FILL_GLOBE, iconX, centerY, 12, Color.lerp(Theme.MUTED, Theme.TEXT, hover * 0.5f));
            if (loading) {
                float start = (context.time * 420) % 360;
                Icons.arc(r, iconX, centerY, 8.5f, start, start + 110, 1.3f, Color.multiplyAlpha(theme.accent, 0.9f));
            }
        }
        r.pop();

        float textX = px + 31;
        float textY = Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY);
        float available = PILL_WIDTH - 31 - 40;
        r.pushClip(px + 27, py, PILL_WIDTH - 60, BAR_HEIGHT);
        float caretX = textX;
        if (addressFocused) {
            if (address.isEmpty()) {
                r.text(Theme.REGULAR, Lang.tr("Search or type a link"), textX + 4 * focus, textY, Theme.LABEL_SIZE, Color.multiplyAlpha(Theme.MUTED, 0.65f));
            } else {
                String shown = address;
                while (shown.length() > 1 && Theme.MEDIUM.width(shown, Theme.LABEL_SIZE) > available) shown = shown.substring(shown.offsetByCodePoints(0, 1));
                float width = Theme.MEDIUM.width(shown, Theme.LABEL_SIZE);
                if (selectAll) r.rect(textX - 2, centerY - 8, width + 4, 16, 4, Color.multiplyAlpha(theme.accent, 0.35f));
                r.text(Theme.MEDIUM, shown, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY) - bump, Theme.LABEL_SIZE, Theme.TEXT);
                caretX = textX + width + 1;
            }
            float blink = (float) (0.5 + 0.5 * Math.cos(context.time * 7));
            if (!selectAll) r.rect(caretX, centerY - 5.5f, 1, 11, 0.5f, Color.withAlpha(Color.WHITE, 0.85f * blink * focus));
        } else {
            String url = TABS.isEmpty() ? "" : current().currentUrl();
            String pretty = pretty(url);
            String host = host(url);
            if (pretty.isEmpty()) {
                r.text(Theme.REGULAR, Lang.tr("Search or type a link"), textX, textY, Theme.LABEL_SIZE, Theme.MUTED);
            } else {
                int split = !host.isEmpty() && pretty.startsWith(host) ? host.length() : pretty.length();
                String head = Theme.MEDIUM.trim(pretty.substring(0, split), Theme.LABEL_SIZE, available);
                r.text(Theme.MEDIUM, head, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, Theme.TEXT_80);
                float headWidth = Theme.MEDIUM.width(head, Theme.LABEL_SIZE);
                if (split < pretty.length() && headWidth < available - 10) {
                    String tail = Theme.REGULAR.trim(pretty.substring(split), Theme.LABEL_SIZE, available - headWidth);
                    r.text(Theme.REGULAR, tail, textX + headWidth, textY, Theme.LABEL_SIZE, Theme.MUTED);
                }
            }
        }
        r.popClip();

        float right = px + PILL_WIDTH - 9;
        if (addressFocused && !address.isEmpty()) {
            boolean overClear = context.isHovered(px + PILL_WIDTH - 28, py, 28, BAR_HEIGHT);
            float clear = context.animate(addressClearHover, overClear ? 1 : 0, 1.4f);
            float cx = right - 7;
            r.circle(cx, centerY, 7, Color.lerp(0x14FFFFFF, 0x2EFFFFFF, clear));
            r.push();
            r.rotate(clear * 90, cx, centerY);
            Icons.cross(r, cx, centerY, 5, Color.lerp(Theme.LABEL, Theme.TEXT, clear));
            r.pop();
        } else {
            String hint = addressFocused ? "Esc" : "Ctrl L";
            float capWidth = Theme.MEDIUM.width(hint, Theme.HINT_SIZE) + 10;
            float capX = right - capWidth;
            r.rect(capX, centerY - 8, capWidth, 16, 5, 0x0AFFFFFF);
            r.text(Theme.MEDIUM, hint, capX + 5, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, centerY), Theme.HINT_SIZE, Theme.MUTED);
        }
        if (over && !addressFocused) context.tooltip(Lang.tr("Address"), Lang.tr("A link or what to search for, Ctrl L"));
    }

    private void renderPage(GuiContext context, Renderer2D r, Theme theme, float appear, float fade, int hovered) {
        float viewX = x + SIDEBAR;
        float viewY = y + VIEW_Y;
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.6f));
        WebView view = view();

        if (view != null) {
            updateSize(r, view, fade);
            forwardMouse(context, view, viewX, viewY);
        }

        float shown = Animation.easeOutCubic(context.animate(pageIn, 1, 1.1f));
        Identifier texture = view != null ? view.upload() : null;
        r.pushAlpha(in);
        r.push();
        r.translate((1 - shown) * 22 * direction, (1 - in) * 10);
        r.pushAlpha(shown);
        if (texture != null && view.painted()) {
            r.texture(texture, viewX, viewY, MAIN, VIEW_HEIGHT, 0, 0, RADIUS, 0, Color.WHITE);
        } else {
            r.rect(viewX, viewY, MAIN, VIEW_HEIGHT, 0, 0, RADIUS, 0, 0xFF0B0B0D);
            if (view != null) spinner(context, r, theme, viewX + MAIN / 2, viewY + VIEW_HEIGHT / 2, 1);
        }
        r.popAlpha();
        r.pop();
        r.popAlpha();

        boolean loading = view != null && view.loading();
        float target = loading ? 0.08f + 0.82f * (1 - (float) Math.exp(-view.loadingFor() * 0.9f)) : 1;
        float bar = context.animate(loadBar, target, loading ? 1.2f : 2.2f);
        float barShown = context.animate(loadShown, loading ? 1 : 0, loading ? 3 : 0.8f);
        if (!loading && barShown < 0.02f) loadBar.set(0);
        if (barShown > 0.01f) {
            r.rect(viewX, viewY, MAIN * bar, 2, 1, Color.multiplyAlpha(theme.accent, barShown));
            r.shadow(viewX, viewY - 1, MAIN * bar, 3, 1.5f, 8, Color.multiplyAlpha(theme.accent, 0.5f * barShown));
        }

        float focusRim = context.animate(pageFocusShown, pageFocused ? 1 : 0, 1.2f);
        if (focusRim > 0.01f) r.rect(viewX, viewY, MAIN, 1, 0, Color.multiplyAlpha(theme.accent, 0.35f * focusRim * (1 - barShown)));

        renderSetup(context, r, theme, viewX, viewY, in, hovered);
        renderError(context, r, theme, view, viewX, viewY, in, hovered);
    }

    private void spinner(GuiContext context, Renderer2D r, Theme theme, float cx, float cy, float alpha) {
        float start = (context.time * 300) % 360;
        float sweep = 90 + 60 * (float) Math.sin(context.time * 2.4f);
        r.circleOutline(cx, cy, 14, 2, Color.multiplyAlpha(0x14FFFFFF, alpha));
        Icons.arc(r, cx, cy, 14, start, start + sweep, 2, Color.multiplyAlpha(theme.accent, alpha));
    }

    private void renderSetup(GuiContext context, Renderer2D r, Theme theme, float viewX, float viewY, float in, int hovered) {
        Chromium.Stage stage = Chromium.stage();
        boolean off = !enabled();
        boolean setup = stage != Chromium.Stage.READY || off;
        float shown = context.animate(setupShown, setup ? 1 : 0, 1.0f);
        if (shown <= 0.01f) return;
        float alpha = in * shown;
        r.pushAlpha(alpha);
        r.rect(viewX, viewY, MAIN, VIEW_HEIGHT, 0, 0, RADIUS, 0, 0xFF070708);
        float cx = viewX + MAIN / 2;
        float cy = viewY + VIEW_HEIGHT / 2 - 28 + (1 - shown) * 10;
        if (off) {
            r.circle(cx, cy - 30, 22, 0xFF141417);
            r.icon(IconFont.FILL_GLOBE, cx, cy - 30, 20, Theme.MUTED);
            r.centeredText(Theme.BOLD, Lang.tr("The browser is off"), cx, Theme.textY(Theme.BOLD, 14, cy + 10), 14, Theme.TEXT);
            r.centeredText(Theme.REGULAR, Lang.tr("Turn on Browser in the settings of the menu"), cx, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 30), Theme.LABEL_SIZE, Theme.MUTED);
            r.popAlpha();
            return;
        }

        boolean failed = stage == Chromium.Stage.FAILED;
        if (failed) {
            float pulse = 1 + 0.04f * (float) Math.sin(context.time * 3);
            r.circle(cx, cy - 30, 24 * pulse, Color.withAlpha(Theme.ERROR, 0.10f));
            r.icon(IconFont.FILL_GLOBE, cx, cy - 30, 22, Theme.ERROR);
            r.centeredText(Theme.BOLD, Lang.tr("The browser could not start"), cx, Theme.textY(Theme.BOLD, 14, cy + 10), 14, Theme.TEXT);
            String error = Chromium.error();
            r.centeredText(Theme.REGULAR, Lang.tr(error == null ? "Something went wrong" : error), cx, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 30), Theme.LABEL_SIZE, Theme.MUTED);
            retryButton(context, r, theme, cx, cy + 62, hovered);
            r.popAlpha();
            return;
        }

        for (int k = 0; k < 3; k++) {
            float t = (float) ((context.time * 0.45f + k / 3f) % 1.0);
            r.circleOutline(cx, cy - 30, 22 + t * 26, 1.2f, Color.multiplyAlpha(theme.accent, 0.30f * (1 - t)));
        }
        r.circle(cx, cy - 30, 22, 0xFF141417);
        r.push();
        r.rotate((float) Math.sin(context.time * 1.3f) * 8, cx, cy - 30);
        r.icon(IconFont.FILL_GLOBE, cx, cy - 30, 20, Theme.TEXT);
        r.pop();

        String text = switch (stage) {
            case DOWNLOADING -> "Downloading Chromium";
            case EXTRACTING -> "Unpacking Chromium";
            case INSTALLING -> "Installing Chromium";
            case INITIALIZING -> "Starting Chromium";
            default -> "Looking for Chromium";
        };
        stageText.draw(r, Theme.BOLD, Lang.tr(text), cx, Theme.textY(Theme.BOLD, 14, cy + 12), 14, Theme.TEXT, 0.5f, context.delta);

        float progress = Chromium.progress();
        float barWidth = 260;
        float barX = cx - barWidth / 2;
        float barY = cy + 32;
        r.rect(barX, barY, barWidth, 4, 2, Theme.TRACK);
        if (progress >= 0) {
            float fill = context.animate(setupBar, progress, 1.4f);
            if (fill > 0.005f) {
                r.rect(barX, barY, Math.max(4, barWidth * fill), 4, 2, theme.accent);
                r.circle(barX + Math.max(4, barWidth * fill) - 2, barY + 2, 5, Color.multiplyAlpha(theme.accent, 0.25f));
            }
            String percent = String.format(Locale.ROOT, "%d%%", Math.round(fill * 100));
            r.centeredText(Theme.MEDIUM, percent, cx, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, barY + 16), Theme.HINT_SIZE, Theme.LABEL);
        } else {
            float t = (float) ((context.time * 0.7f) % 1.0);
            float piece = 70;
            float px = barX - piece + (barWidth + piece) * Animation.easeInOutCubic(t);
            r.pushClip(barX, barY - 1, barWidth, 6);
            r.rect(px, barY, piece, 4, 2, theme.accent);
            r.popClip();
        }
        String hint = stage == Chromium.Stage.DOWNLOADING || stage == Chromium.Stage.LOCATING
            ? "Chromium is downloaded once, about 150 MB" : "Almost there, this happens once per game start";
        r.centeredText(Theme.REGULAR, Lang.tr(hint), cx, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, barY + 34), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        r.popAlpha();
    }

    private void renderError(GuiContext context, Renderer2D r, Theme theme, @Nullable WebView view, float viewX, float viewY, float in, int hovered) {
        String error = view != null && Chromium.ready() ? view.error() : null;
        float shown = context.animate(errorShown, error != null ? 1 : 0, 1.2f);
        if (shown <= 0.01f || view == null) return;
        r.pushAlpha(in * shown);
        r.rect(viewX, viewY, MAIN, VIEW_HEIGHT, 0, 0, RADIUS, 0, 0xF2070708);
        float cx = viewX + MAIN / 2;
        float cy = viewY + VIEW_HEIGHT / 2 - 30 + (1 - shown) * 10;
        float wobble = (float) Math.sin(context.time * 2) * 4;
        r.circle(cx, cy - 26, 22, Color.withAlpha(Theme.ERROR, 0.10f));
        r.push();
        r.rotate(wobble, cx, cy - 26);
        r.icon(IconFont.FILL_GLOBE, cx, cy - 26, 20, Theme.ERROR);
        r.pop();
        r.centeredText(Theme.BOLD, Lang.tr("This page could not be opened"), cx, Theme.textY(Theme.BOLD, 14, cy + 12), 14, Theme.TEXT);
        String reason = error == null ? "" : describe(error);
        r.centeredText(Theme.REGULAR, Lang.tr(reason), cx, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 31), Theme.LABEL_SIZE, Theme.LABEL);
        String where = Theme.REGULAR.trim(pretty(view.url()), Theme.DESCRIPTION_SIZE, MAIN - 120);
        r.centeredText(Theme.REGULAR, where, cx, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, cy + 47), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        if (error != null) retryButton(context, r, theme, cx, cy + 78, hovered);
        r.popAlpha();
    }

    private static String describe(String code) {
        return switch (code) {
            case "ERR_INTERNET_DISCONNECTED" -> "No internet connection";
            case "ERR_NAME_NOT_RESOLVED" -> "This address could not be found";
            case "ERR_CONNECTION_REFUSED", "ERR_CONNECTION_RESET", "ERR_CONNECTION_CLOSED" -> "The site refused the connection";
            case "ERR_CONNECTION_TIMED_OUT", "ERR_TIMED_OUT" -> "The site took too long to answer";
            case "ERR_CERT_AUTHORITY_INVALID", "ERR_CERT_COMMON_NAME_INVALID", "ERR_CERT_DATE_INVALID" -> "The connection to this site is not safe";
            default -> "Something went wrong while loading";
        };
    }

    private void retryButton(GuiContext context, Renderer2D r, Theme theme, float cx, float cy, int hovered) {
        float hover = context.animate(hovers[B_RETRY], hovered == B_RETRY ? 1 : 0, 1.3f);
        float press = context.spring(presses[B_RETRY], 0, 600, 14);
        String label = Lang.tr("Try again");
        float width = Theme.MEDIUM.width(label, Theme.LABEL_SIZE) + 44;
        float s = 1 + hover * 0.03f - press * 0.05f;
        r.push();
        r.translate(cx, cy);
        r.scale(s, s);
        r.translate(-cx, -cy);
        if (hover > 0.01f) r.rect(cx - width / 2 - 3 * hover, cy - 16 - 3 * hover, width + 6 * hover, 32 + 6 * hover, 19, Color.multiplyAlpha(theme.accent, 0.12f * hover));
        r.rect(cx - width / 2, cy - 16, width, 32, 16, Color.lerp(Theme.FIELD, 0x1AFFFFFF, hover));
        float iconX = cx - width / 2 + 18;
        r.push();
        r.rotate(hover * 180, iconX, cy);
        r.icon(IconFont.LUM_REFRESH, iconX, cy, 12, Color.lerp(Theme.LABEL, Theme.TEXT, hover));
        r.pop();
        r.text(Theme.MEDIUM, label, iconX + 12, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, cy), Theme.LABEL_SIZE, Theme.TEXT);
        r.pop();
    }

    private float[] retryBounds() {
        float cx = x + SIDEBAR + MAIN / 2;
        float base = y + VIEW_Y + VIEW_HEIGHT / 2;
        float cy = Chromium.stage() == Chromium.Stage.FAILED ? base - 28 + 62 : base - 30 + 78;
        float width = Theme.MEDIUM.width(Lang.tr("Try again"), Theme.LABEL_SIZE) + 44;
        return new float[] { cx - width / 2, cy - 16, width, 32 };
    }

    private boolean retryVisible() {
        if (Chromium.stage() == Chromium.Stage.FAILED) return true;
        WebView view = view();
        return view != null && Chromium.ready() && view.error() != null;
    }

    private void updateSize(Renderer2D r, WebView view, float fade) {
        float pixels = r.pixelScale();
        int width = Math.round(MAIN * pixels);
        int height = Math.round(VIEW_HEIGHT * pixels);
        if (width != pendingWidth || height != pendingHeight) {
            pendingWidth = width;
            pendingHeight = height;
            pendingFrames = 0;
            return;
        }
        if (fade < 0.9f || ++pendingFrames < 6) return;
        double ratio = Math.max(1, pixels / CSS_PER_UNIT);
        view.resize(width, height, ratio);
    }

    private static int viewX(WebView view, float localX) {
        return Math.round(Math.clamp(localX / MAIN, 0, 1) * view.viewWidth());
    }

    private static int viewY(WebView view, float localY) {
        return Math.round(Math.clamp(localY / VIEW_HEIGHT, 0, 1) * view.viewHeight());
    }

    private boolean overView(float mouseX, float mouseY) {
        return mouseX >= x + SIDEBAR && mouseX < x + WIDTH && mouseY >= y + VIEW_Y && mouseY < y + HEIGHT;
    }

    private void forwardMouse(GuiContext context, WebView view, float viewX, float viewY) {
        boolean over = context.hoverAllowed && overView(context.mouseX, context.mouseY) && Chromium.ready() && view.error() == null;
        if (over || view.holdsButton()) {
            view.mouseMoved(viewX(view, context.mouseX - viewX), viewY(view, context.mouseY - viewY));
        } else {
            view.mouseExited();
        }
    }

    private static String resolve(String input) {
        String text = input.strip();
        if (text.isEmpty()) return "";
        if (text.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*") || text.startsWith("about:") || text.startsWith("data:")) return text;
        boolean looksLikeHost = !text.contains(" ") && (text.contains(".") || text.startsWith("localhost") || text.matches("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$"));
        if (looksLikeHost) return (text.startsWith("localhost") || text.matches("^\\d.*") ? "http://" : "https://") + text;
        return SEARCH + URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private static String host(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null) return "";
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static String pretty(String url) {
        if (url == null) return "";
        String text = url;
        if (text.startsWith("https://")) text = text.substring(8);
        else if (text.startsWith("http://")) text = text.substring(7);
        if (text.startsWith("www.")) text = text.substring(4);
        if (text.endsWith("/") && text.indexOf('/') == text.length() - 1) text = text.substring(0, text.length() - 1);
        if (text.equals("about:blank")) return "";
        return text;
    }

    private static String letter(String url) {
        String host = host(url);
        if (host.isEmpty()) return "";
        return host.substring(0, host.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
    }

    private void focusAddress() {
        addressFocused = true;
        address = TABS.isEmpty() ? "" : current().currentUrl();
        if (address.equals("about:blank")) address = "";
        selectAll = !address.isEmpty();
        addressWiggle.kick(6);
        unfocusPage();
    }

    private void unfocusPage() {
        if (pageFocused && view() != null) view().focus(false);
        pageFocused = false;
    }

    private void navigate() {
        String target = resolve(address);
        addressFocused = false;
        selectAll = false;
        if (target.isEmpty()) return;
        Tab tab = current();
        tab.url = target;
        if (tab.view != null) {
            tab.view.load(target);
            pageFocused = true;
            tab.view.focus(true);
        }
    }

    private void reloadOrStop() {
        WebView view = view();
        if (view == null) return;
        if (view.loading()) {
            view.stop();
        } else {
            reloadSpin.set(0);
            view.reload();
        }
    }

    private void retry() {
        if (Chromium.stage() == Chromium.Stage.FAILED) {
            Chromium.start();
            return;
        }
        WebView view = view();
        if (view != null) view.reload();
    }

    private int buttonAt(float mouseX, float mouseY) {
        float centerX = x + SIDEBAR / 2;
        if (Math.hypot(mouseX - centerX, mouseY - (y + ICON_MODULES)) <= 19) return B_MODULES;
        for (int i = 0; i < TABS.size(); i++) {
            if (Math.hypot(mouseX - centerX, mouseY - (y + ICON_TABS[i])) <= 19) return B_TAB + i;
        }
        if (TABS.size() < MAX_TABS && Math.hypot(mouseX - centerX, mouseY - (y + ICON_TABS[TABS.size()])) <= 19) return B_NEW;
        float centerY = y + BAR_Y + BAR_HEIGHT / 2;
        for (int i = B_BACK; i <= B_RELOAD; i++) {
            float cx = x + SIDEBAR + 24 + BAR_HEIGHT / 2 + i * BUTTON_GAP;
            if (Math.hypot(mouseX - cx, mouseY - centerY) <= BAR_HEIGHT / 2 + 1) return i;
        }
        float px = x + SIDEBAR + PILL_X;
        if (mouseX >= px && mouseX < px + PILL_WIDTH && mouseY >= y + BAR_Y && mouseY < y + BAR_Y + BAR_HEIGHT) return B_ADDRESS;
        if (retryVisible()) {
            float[] b = retryBounds();
            if (mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3]) return B_RETRY;
        }
        return -1;
    }

    public int mouseClicked(GuiContext context, float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) {
            addressFocused = false;
            return NONE;
        }
        int index = buttonAt(mouseX, mouseY);
        WebView view = view();

        if (index < 0 && overView(mouseX, mouseY) && view != null && Chromium.ready() && view.error() == null) {
            addressFocused = false;
            pageFocused = true;
            view.mousePressed(viewX(view, mouseX - x - SIDEBAR), viewY(view, mouseY - y - VIEW_Y), button);
            return HANDLED;
        }
        if (index >= B_TAB && index < B_TAB + MAX_TABS && button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            closeTab(index - B_TAB);
            return HANDLED;
        }
        if (button == InputConstants.MOUSE_BUTTON_4 && view != null) {
            view.back();
            return HANDLED;
        }
        if (button == InputConstants.MOUSE_BUTTON_5 && view != null) {
            view.forward();
            return HANDLED;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return HANDLED;

        if (index != B_ADDRESS) addressFocused = false;
        if (index < 0) {
            unfocusPage();
            boolean header = mouseY < y + VIEW_Y && mouseX >= x + SIDEBAR;
            boolean sidebar = mouseX < x + SIDEBAR;
            return header || sidebar ? DRAG : HANDLED;
        }
        presses[index].kick(6);
        switch (index) {
            case B_BACK -> {
                if (view != null && view.canGoBack()) view.back();
            }
            case B_FORWARD -> {
                if (view != null && view.canGoForward()) view.forward();
            }
            case B_RELOAD -> reloadOrStop();
            case B_ADDRESS -> {
                float clearX = x + SIDEBAR + PILL_X + PILL_WIDTH - 28;
                if (addressFocused && !address.isEmpty() && mouseX >= clearX) {
                    address = "";
                    selectAll = false;
                } else if (addressFocused) {
                    selectAll = false;
                } else {
                    focusAddress();
                }
            }
            case B_NEW -> openTab(HOME);
            case B_RETRY -> retry();
            case B_MODULES -> {
                return BACK;
            }
            default -> selectTab(index - B_TAB);
        }
        return HANDLED;
    }

    public void mouseReleased(float mouseX, float mouseY, int button) {
        WebView view = view();
        if (view == null) return;
        view.mouseReleased(viewX(view, mouseX - x - SIDEBAR), viewY(view, mouseY - y - VIEW_Y), button);
    }

    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY)) return false;
        if (mouseX < x + SIDEBAR) {
            selectTab(Math.clamp(selected + (amount < 0 ? 1 : -1), 0, TABS.size() - 1));
            return true;
        }
        WebView view = view();
        if (overView(mouseX, mouseY) && view != null && Chromium.ready()) {
            view.mouseWheel(viewX(view, mouseX - x - SIDEBAR), viewY(view, mouseY - y - VIEW_Y), amount);
            return true;
        }
        return false;
    }

    public boolean keyPressed(int key, boolean control) {
        WebView view = view();
        boolean alt = InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT);
        if (addressFocused) return addressKey(key, control);

        if (control && key == InputConstants.KEY_L || key == InputConstants.KEY_F6) {
            focusAddress();
            return true;
        }
        if (control && key == InputConstants.KEY_T) {
            openTab(HOME);
            focusAddress();
            return true;
        }
        if (control && key == InputConstants.KEY_W) {
            closeTab(selected);
            return true;
        }
        if (control && key == InputConstants.KEY_TAB) {
            selectTab((selected + (Keys.shiftDown() ? TABS.size() - 1 : 1)) % TABS.size());
            return true;
        }
        if (control && key == InputConstants.KEY_R || key == InputConstants.KEY_F5) {
            if (view != null) {
                reloadSpin.set(0);
                view.reload();
            }
            presses[B_RELOAD].kick(6);
            return true;
        }
        if (alt && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT) && view != null) {
            if (key == InputConstants.KEY_LEFT) view.back();
            else view.forward();
            presses[key == InputConstants.KEY_LEFT ? B_BACK : B_FORWARD].kick(6);
            return true;
        }

        if (pageFocused && view != null) {
            view.keyPressed(key);
            if (key == InputConstants.KEY_ESCAPE) {
                unfocusPage();
            }
            return true;
        }
        return false;
    }

    private boolean addressKey(int key, boolean control) {
        Minecraft mc = Minecraft.getInstance();
        if (key == InputConstants.KEY_ESCAPE) {
            addressFocused = false;
            selectAll = false;
        } else if (Keys.isEnter(key)) {
            navigate();
        } else if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
            if (selectAll || control) address = "";
            else if (!address.isEmpty()) address = address.substring(0, address.offsetByCodePoints(address.length(), -1));
            selectAll = false;
        } else if (control && key == InputConstants.KEY_A) {
            selectAll = !address.isEmpty();
        } else if (control && (key == InputConstants.KEY_C || key == InputConstants.KEY_X)) {
            if (!address.isEmpty()) mc.keyboardHandler.setClipboard(address);
            if (key == InputConstants.KEY_X) {
                address = "";
                selectAll = false;
            }
        } else if (control && key == InputConstants.KEY_V) {
            String pasted = mc.keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]+", " ").strip();
            address = selectAll ? pasted : address + pasted;
            selectAll = false;
            typedBump.kick(10);
        } else if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_HOME || key == InputConstants.KEY_END) {
            selectAll = false;
        }
        return true;
    }

    public void keyReleased(int key) {
        WebView view = view();
        if (pageFocused && view != null) view.keyReleased(key);
    }

    public void charTyped(int codepoint) {
        if (addressFocused) {
            if (Character.isISOControl(codepoint)) return;
            address = selectAll ? Character.toString(codepoint) : address + Character.toString(codepoint);
            selectAll = false;
            typedBump.kick(10);
            return;
        }
        WebView view = view();
        if (pageFocused && view != null) {
            view.charTyped(codepoint);
            return;
        }
        if (!Character.isWhitespace(codepoint) && !Character.isISOControl(codepoint)) {
            addressFocused = true;
            address = Character.toString(codepoint);
            selectAll = false;
            addressWiggle.kick(6);
        }
    }

    public boolean capturesKeys() {
        return addressFocused || pageFocused;
    }

    public void cancelInput() {
        addressFocused = false;
        selectAll = false;
        unfocusPage();
        WebView view = view();
        if (view != null) view.mouseExited();
    }
}
