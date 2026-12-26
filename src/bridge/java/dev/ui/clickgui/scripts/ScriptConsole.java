package dev.ui.clickgui.scripts;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.scripting.ScriptManager;
import dev.scripting.ScriptManager.LogEntry;
import dev.scripting.ScriptManager.LogLevel;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Notifier;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Script console that slides out of the right edge of the ClickGUI window. */
public final class ScriptConsole {
    public static final float WIDTH = 300;
    private static final float GAP = 8;
    private static final float HEAD = 40;
    private static final float ROW = 14;
    private static final float SIZE = 9;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private enum Filter { ALL, ERRORS, SCRIPT }

    private final Animation slide = new Animation(0);
    private final Animation scroll = new Animation(0);
    private final Map<String, Animation> hovers = new HashMap<>();
    private final List<float[]> hits = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();
    private final Animation filterPos = new Animation(0);
    private Supplier<@Nullable String> selectedScript = () -> null;
    private Notifier notifier = (m, e) -> { };
    private boolean open;
    private Filter filter = Filter.ALL;
    private @Nullable Filter shownFilter;
    private float scrollTarget;
    private boolean follow = true;
    private long seenVersion = -1;
    private int lastCount;
    private float x;
    private float y;
    private float h;
    private float listTop;
    private float listHeight;
    private List<LogEntry> shown = List.of();

    public void selectedScript(Supplier<@Nullable String> supplier) {
        this.selectedScript = supplier;
    }

    public void notifier(Notifier notifier) {
        this.notifier = notifier;
    }

    public boolean isOpen() {
        return open;
    }

    public void toggle() {
        open = !open;
        if (open) follow = true;
    }

    public void close() {
        open = false;
    }

    public boolean visible() {
        return open || slide.get() > 0.01f;
    }

    public boolean covers(float mx, float my) {
        return visible() && mx >= x && mx < x + WIDTH && my >= y && my < y + h;
    }

    private static int color(LogLevel level) {
        return switch (level) {
            case TRACE -> 0xFF7C8496;
            case INFO -> 0xFFD6D6DE;
            case SUCCESS -> 0xFF5BD68A;
            case WARN -> 0xFFF2C46B;
            case ERROR -> Theme.ERROR;
        };
    }

    private List<LogEntry> filtered() {
        List<LogEntry> all = ScriptManager.get().console();
        String script = selectedScript.get();
        List<LogEntry> out = new ArrayList<>(all.size());
        for (LogEntry e : all) {
            switch (Filter.ALL) {
                case ERRORS -> {
                    if (e.level() != LogLevel.ERROR && e.level() != LogLevel.WARN) continue;
                }
                case SCRIPT -> {
                    if (script == null || !script.equals(e.script())) continue;
                }
                default -> {
                }
            }
            out.add(e);
        }
        return out;
    }

    /** {@code windowRight} is the right edge of the ClickGUI window, {@code top}/{@code height} its vertical extent. */
    public void render(GuiContext context, float windowRight, float top, float height) {
        float t = context.animate(slide, open ? 1 : 0, 1.4f);
        if (t <= 0.01f) return;
        Renderer2D r = context.renderer;
        hits.clear();
        actions.clear();
        float eased = open ? Animation.easeOutBack(t) : Animation.easeOutCubic(t);
        h = height;
        y = top;
        x = windowRight + GAP - (1 - eased) * (WIDTH + GAP);
        boolean allowed = context.hoverAllowed && t > 0.9f;

        r.pushClip(windowRight, top - 20, WIDTH + GAP + 40, height + 40);
        r.pushAlpha(Animation.clamp01(t * 1.5f));
        r.shadow(x, y + 6, WIDTH, h, 14, 22, 0xA0000000);
        r.rect(x, y, WIDTH, h, 14, 0xF40C0C10);
        r.outline(x, y, WIDTH, h, 14, 1, Theme.CARD_BORDER);

        // header
        r.text(Theme.MEDIUM, ">_", x + 14, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + 20), Theme.LABEL_SIZE, context.theme.accent);
        r.text(Theme.BOLD, Lang.tr("Console"), x + 32, Theme.textY(Theme.BOLD, Theme.NAME_SIZE, y + 20), Theme.NAME_SIZE, Theme.TEXT);
        float right = x + WIDTH - 10;
        right = link(context, r, "close", "✕", right, y + 20, allowed, this::close);
        right = link(context, r, "clear", Lang.tr("Clear"), right - 10, y + 20, allowed, () -> ScriptManager.get().clearConsole());
        link(context, r, "copy", Lang.tr("Copy"), right - 10, y + 20, allowed, this::copy);

        // entries
        long version = ScriptManager.get().consoleVersion();
        if (version != seenVersion || filter != shownFilter || filter == Filter.SCRIPT) {
            seenVersion = version;
            shownFilter = filter;
            shown = filtered();
        }
        listTop = y + HEAD;
        listHeight = h - HEAD - 10;
        float content = shown.size() * ROW;
        float max = Math.max(0, content - listHeight);
        if (follow || shown.size() != lastCount && follow) scrollTarget = max;
        lastCount = shown.size();
        scrollTarget = Math.clamp(scrollTarget, 0, max);
        float sc = context.animate(scroll, scrollTarget, 1.8f);
        r.pushClip(x + 4, listTop, WIDTH - 8, listHeight);
        if (shown.isEmpty()) {
            String empty = Lang.tr("Nothing logged yet");
            r.text(Theme.REGULAR, empty, x + (WIDTH - Theme.REGULAR.width(empty, Theme.DESCRIPTION_SIZE)) / 2,
                Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, listTop + 20), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }
        int first = Math.max(0, (int) (sc / ROW));
        int last = Math.min(shown.size() - 1, first + (int) (listHeight / ROW) + 1);
        for (int i = first; i <= last; i++) {
            LogEntry e = shown.get(i);
            float ry = listTop + i * ROW - sc;
            float cy = ry + ROW / 2;
            boolean over = allowed && context.mouseX >= x + 6 && context.mouseX < x + WIDTH - 6 && context.mouseY >= ry && context.mouseY < ry + ROW
                && context.mouseY >= listTop && context.mouseY < listTop + listHeight;
            if (over) {
                r.rect(x + 6, ry, WIDTH - 12, ROW, 3, 0x0AFFFFFF);
                context.tooltip((e.script() == null ? "scripts" : e.script()) + " · " + e.level().name().toLowerCase(), e.message());
            }
            int c = color(e.level());
            if (e.level() == LogLevel.ERROR) r.rect(x + 6, ry + 2, 2, ROW - 4, 1, c);
            float tx = x + 12;
            String time = TIME.format(Instant.ofEpochMilli(e.time()));
            r.text(dev.gfx.canvas.font.Fonts.MONO, time, tx, Theme.textY(dev.gfx.canvas.font.Fonts.MONO, SIZE, cy), SIZE, Theme.MUTED);
            tx += dev.gfx.canvas.font.Fonts.MONO.width("00:00:00", SIZE) + 6;
            if (e.script() != null) {
                String tag = Theme.MEDIUM.trim(e.script(), SIZE, 70);
                r.text(Theme.MEDIUM, tag, tx, Theme.textY(Theme.MEDIUM, SIZE, cy), SIZE, Color.multiplyAlpha(context.theme.accent, 0.9f));
                tx += Theme.MEDIUM.width(tag, SIZE) + 5;
            }
            String msg = dev.gfx.canvas.font.Fonts.MONO.trim(e.message().replace('\n', ' '), SIZE, x + WIDTH - 10 - tx);
            r.text(dev.gfx.canvas.font.Fonts.MONO, msg, tx, Theme.textY(dev.gfx.canvas.font.Fonts.MONO, SIZE, cy), SIZE, c);
        }
        r.popClip();
        r.popAlpha();
        r.popClip();
    }

    private float link(GuiContext context, Renderer2D r, String id, String label, float right, float cy, boolean allowed, Runnable action) {
        float w = Theme.MEDIUM.width(label, Theme.DESCRIPTION_SIZE);
        float lx = right - w;
        boolean over = allowed && context.mouseX >= lx - 4 && context.mouseX < right + 4 && Math.abs(context.mouseY - cy) < 9;
        float hv = context.animate(hovers.computeIfAbsent(id, k -> new Animation(0)), over ? 1 : 0, 1.6f);
        r.text(Theme.MEDIUM, label, lx, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, cy), Theme.DESCRIPTION_SIZE, Color.lerp(Theme.MUTED, Theme.TEXT, hv));
        hit(lx - 4, cy - 9, w + 8, 18, action);
        return lx;
    }

    private void hit(float hx, float hy, float w, float hh, Runnable action) {
        hits.add(new float[] { hx, hy, w, hh });
        actions.add(action);
    }

    private void copy() {
        StringBuilder b = new StringBuilder();
        for (LogEntry e : filtered()) {
            b.append(TIME.format(Instant.ofEpochMilli(e.time()))).append(' ').append(e.level()).append(' ');
            if (e.script() != null) b.append('[').append(e.script()).append("] ");
            b.append(e.message()).append('\n');
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(b.toString());
        notifier.notify(Lang.tr("Copied the console"), false);
    }

    public boolean mouseClicked(float mx, float my, int button) {
        if (!covers(mx, my)) return false;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return true;
        for (int i = hits.size() - 1; i >= 0; i--) {
            float[] hh = hits.get(i);
            if (mx >= hh[0] && mx < hh[0] + hh[2] && my >= hh[1] && my < hh[1] + hh[3]) {
                actions.get(i).run();
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(float mx, float my, double amount) {
        if (!covers(mx, my)) return false;
        scrollTarget -= (float) amount * ROW * 3;
        float max = Math.max(0, shown.size() * ROW - listHeight);
        scrollTarget = Math.clamp(scrollTarget, 0, max);
        follow = scrollTarget >= max - 1;
        return true;
    }
}
