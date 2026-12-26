package dev.features.recorder;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.ui.kit.component.Component;
import dev.ui.kit.component.Components;
import dev.features.recorder.RecorderModule;
import dev.core.module.setting.Setting;
import dev.core.config.Profile;
import dev.features.recorder.Recorder;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class RecorderPanel {
    static final float SIDEBAR = 63;
    static final float MAIN = 665;
    static final float WIDTH = SIDEBAR + MAIN;
    static final float HEIGHT = 491;
    private static final float RADIUS = 15;
    private static final float[] ICON_TABS = { 190, 236 };
    private static final float ICON_MODULES = 300;
    private static final float AVATAR_Y = 459;
    private static final float BUTTON_X = 24 + 150;
    private static final float BUTTON_Y = 214;
    private static final float BUTTON_RADIUS = 46;
    private static final float CARD_X = 348;
    private static final float CARD_WIDTH = MAIN - CARD_X - 24;
    private static final float ROW_HEIGHT = 38;
    private static final int RED = 0xFFFF4D5E;

    public static final int NONE = 0;
    static final int HANDLED = 1;
    public static final int BACK = 2;
    public static final int DRAG = 3;

    static final int RECORD = 0;
    static final int LIBRARY = 1;

    private final Animation[] hovers = new Animation[5];
    private final Spring[] presses = new Spring[5];
    private final Animation[] pages = { new Animation(1), new Animation(0) };
    private final Animation recordingShown = new Animation(0);
    private final Animation settingsLock = new Animation(0);
    private final Animation loadShown = new Animation(0);
    private final Spring blob = new Spring(ICON_TABS[0]);
    private final Spring iconBounce = new Spring(0);
    private final Spring timePop = new Spring(0);
    private final TextSwap subtitle = new TextSwap();
    private final TextSwap timeText = new TextSwap();
    private final List<Component<?>> components = new ArrayList<>();
    private final List<Animation> rowHovers = new ArrayList<>();
    private List<Path> files = List.of();
    private long filesAt;
    private float filesScroll;
    private final Animation filesScrollShown = new Animation(0);
    private int tab = RECORD;
    private int lastTab = RECORD;
    private int lastSecond = -1;
    private float x;
    private float y;

    public RecorderPanel() {
        for (int i = 0; i < hovers.length; i++) {
            hovers[i] = new Animation(0);
            presses[i] = new Spring(0);
        }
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

    private static RecorderModule module() {
        return Ruhtles.MODULES.get(RecorderModule.class);
    }

    private List<Component<?>> components() {
        if (components.isEmpty()) {
            for (Setting<?> setting : module().getSettings()) {
                if (setting == module().bindMode) continue;
                components.add(Components.create(setting));
            }
        }
        return components;
    }

    private void toggleRecording() {
        presses[0].kick(9);
        module().toggle();
    }

    public void render(GuiContext context, float x, float y, float appear, float fade) {
        this.x = x;
        this.y = y;
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        int hovered = context.hoverAllowed ? buttonAt(context.mouseX, context.mouseY) : -1;

        r.outerShadow(x, y, WIDTH, HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Theme.GLASS_SHADOW);
        if (theme.glass && fade > 0.02f) r.blur(x, y, SIDEBAR + RADIUS, HEIGHT, RADIUS, Theme.GLASS_BLUR * fade);

        renderMain(context, r, theme, appear, hovered);

        int sidebar = theme.glass ? Theme.GLASS : 0xFF0B0B0D;
        r.rect(x, y, SIDEBAR, HEIGHT, RADIUS, 0, 0, RADIUS, sidebar);
        renderSidebar(context, r, appear, hovered);
    }

    private void renderSidebar(GuiContext context, Renderer2D r, float appear, int hovered) {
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
        float blobY = context.spring(blob, ICON_TABS[tab], 260, 22);
        float stretch = Math.min(Math.abs(blob.velocity()) * 0.02f, 10);
        float blobIn = Animation.easeOutBack(Animation.stagger(appear, 0.1f, 0.5f));
        if (blobIn > 0.01f) r.rect(centerX - 18 * blobIn, y + blobY - 18 * blobIn - stretch / 2, 36 * blobIn, 36 * blobIn + stretch, 11, 0x14FFFFFF);
        boolean recording = Recorder.get().recording();
        for (int i = 0; i < ICON_TABS.length; i++) {
            int index = 2 + i;
            float iconY = y + ICON_TABS[i];
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.12f + i * 0.05f, 0.5f));
            float hover = context.animate(hovers[index], hovered == index ? 1 : 0, 1.3f);
            float press = context.spring(presses[index], 0, 600, 14);
            float selected = Animation.clamp01(1 - Math.abs(blobY - ICON_TABS[i]) / 46);
            float size = 13 * in * (1 + hover * 0.1f - press * 0.08f + (i == tab ? bounce * 0.05f : 0));
            if (size < 0.01f) continue;
            int color = Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.58f * Math.max(selected, hover * 0.8f)));
            if (i == RECORD) {
                float breath = recording ? 0.85f + 0.15f * (float) Math.sin(context.time * 5) : 1;
                r.circle(centerX, iconY, size * 0.52f, color);
                r.circle(centerX, iconY, size * 0.22f * breath, recording ? RED : 0xFF0B0B0D);
            } else {
                r.icon(IconFont.FILL_FOLDER, centerX, iconY, size, color);
            }
            if (hovered == index) {
                context.tooltip(Lang.tr(i == RECORD ? "Record" : "Recordings"), Lang.tr(i == RECORD ? "Start and stop, the settings of the video" : "The videos you recorded"));
            }
        }
        float lineIn = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        r.rect(centerX - 10 * lineIn, y + (ICON_TABS[1] + ICON_MODULES) / 2, 20 * lineIn, 1, 0.5f, 0x14FFFFFF);

        float hover = context.animate(hovers[1], hovered == 1 ? 1 : 0, 1.3f);
        float press = context.spring(presses[1], 0, 600, 14);
        float modulesIn = Animation.easeOutBack(Animation.stagger(appear, 0.18f, 0.5f));
        float size = 13 * modulesIn * (1 + hover * 0.1f - press * 0.08f);
        if (size > 0.01f) Icons.grid(r, centerX, y + ICON_MODULES, size * 0.85f, Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.45f * hover)));
        if (hovered == 1) context.tooltip(Lang.tr("Modules"), Lang.tr("Back to the menu, or swipe left outside the window"));

        float avatarIn = Animation.easeOutBack(Animation.stagger(appear, 0.3f, 0.6f));
        float radius = 16 * avatarIn;
        if (radius > 0.1f) {
            r.texture(Profile.get().avatar(), centerX - radius, y + AVATAR_Y - radius, radius * 2, radius * 2, radius, Color.WHITE);
            r.circleOutline(centerX, y + AVATAR_Y, radius, 1, 0x1FFFFFFF);
        }
    }

    private void renderMain(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        float mainX = x + SIDEBAR;
        r.rect(mainX - 1, y, MAIN + 1, HEIGHT, 0, RADIUS, RADIUS, 0, Color.BLACK);
        r.pushClip(mainX, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0);

        float rec = context.animate(recordingShown, Recorder.get().recording() ? 1 : 0, 1.1f);
        if (rec > 0.01f) {
            float pulse = 0.75f + 0.25f * (float) Math.sin(context.time * 3);
            r.verticalGradient(mainX - RADIUS, y, MAIN + RADIUS, 160, RADIUS, Color.withAlpha(RED, 0.10f * rec * pulse), 0x00000000);
        }

        renderHeader(context, r, appear);
        int direction = Integer.compare(tab, lastTab);
        for (int i = 0; i < pages.length; i++) {
            float shown = context.animate(pages[i], i == tab ? 1 : 0, 0.9f);
            if (shown <= 0.01f) continue;
            float ease = Animation.easeOutCubic(shown);
            float slide = (1 - ease) * 26 * (i == tab ? direction : -direction);
            float pageAppear = i == tab ? Math.min(appear, 0.3f + 0.7f * shown) : appear;
            boolean allowed = context.hoverAllowed;
            if (i != tab) context.hoverAllowed = false;
            r.pushAlpha(ease);
            r.push();
            r.translate(0, slide);
            if (i == RECORD) {
                renderButton(context, r, theme, pageAppear, hovered);
                renderSettings(context, r, pageAppear);
            } else {
                renderLibrary(context, r, theme, pageAppear, hovered);
            }
            r.pop();
            r.popAlpha();
            context.hoverAllowed = allowed;
        }
        r.popClip();
    }

    private void renderHeader(GuiContext context, Renderer2D r, float appear) {
        float headerIn = Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f));
        r.pushAlpha(headerIn);
        r.push();
        r.translate(0, (1 - headerIn) * -8);
        float textX = x + SIDEBAR + 24;
        r.text(Theme.BOLD, Lang.tr("Recorder"), textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, y + 39.4f), Theme.TITLE_SIZE, Theme.TEXT);
        Recorder recorder = Recorder.get();
        String sub;
        if (recorder.error() != null) sub = Lang.tr(recorder.error());
        else if (recorder.finishing()) sub = Lang.tr("Saving the video…");
        else if (recorder.recording()) sub = Lang.tr("Recording");
        else sub = Lang.tr("Only the game is recorded, the encoders work beside it");
        subtitle.draw(r, Theme.REGULAR, sub, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, y + 55.5f), Theme.SUBTITLE_SIZE, Theme.MUTED, 0, context.delta);
        r.pop();
        r.popAlpha();
    }

    private void renderButton(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        Recorder recorder = Recorder.get();
        boolean recording = recorder.recording();
        float in = Animation.easeOutBack(Animation.stagger(appear, 0.2f, 0.6f));
        if (in <= 0.01f) return;
        float cx = x + SIDEBAR + BUTTON_X;
        float cy = y + BUTTON_Y;
        float hover = context.animate(hovers[0], hovered == 0 ? 1 : 0, 1.3f);
        float press = context.spring(presses[0], 0, 520, 13);
        float rec = recordingShown.get();
        float radius = BUTTON_RADIUS * in * (1 + hover * 0.04f - press * 0.06f);

        if (rec > 0.01f) {
            for (int k = 0; k < 3; k++) {
                float t = (float) ((context.time * 0.6f + k / 3f) % 1.0);
                r.circleOutline(cx, cy, radius + 6 + t * 34, 1.4f, Color.withAlpha(RED, 0.35f * (1 - t) * rec));
            }
        }
        if (hover > 0.01f) r.circle(cx, cy, radius + 6 * hover, Color.multiplyAlpha(recording ? RED : theme.accent, 0.12f * hover));
        r.circle(cx, cy, radius, Color.lerp(0xFF141417, 0xFF1C1C20, hover));
        r.circleOutline(cx, cy, radius, 1, Color.lerp(0x1FFFFFFF, Color.withAlpha(RED, 0.8f), rec));
        float inner = (18 + 2 * hover) * in;
        float corner = inner * (1 - 0.7f * rec);
        float side = inner * (2 - 0.45f * rec);
        r.rect(cx - side / 2, cy - side / 2, side, side, corner, RED);
        if (hovered == 0) context.tooltip(Lang.tr(recording ? "Stop" : "Record"), Lang.tr("The bind of the Recorder module does the same"));

        int second = (int) recorder.seconds();
        if (second != lastSecond) {
            if (recording && lastSecond >= 0) timePop.kick(4);
            lastSecond = second;
        }
        float pop = context.spring(timePop, 0, 500, 16);
        float timeIn = Animation.easeOutCubic(Animation.stagger(appear, 0.3f, 0.5f));
        String time = String.format(Locale.ROOT, "%02d:%02d:%02d", second / 3600, second / 60 % 60, second % 60);
        float timeSize = 26 * (1 + pop * 0.02f);
        r.pushAlpha(timeIn);
        timeText.update(time, context.delta);
        float timeY = cy + BUTTON_RADIUS + 44;
        timeText.draw(r, Theme.BOLD, cx, Theme.baseline(Theme.BOLD, timeSize, timeY), timeSize, recording ? Theme.TEXT : Theme.LABEL, 0.5f);

        String info = Lang.format("%d frames · %s", recorder.frames(), size(recorder.bytes()));
        if (recorder.dropped() > 0) info += " · " + Lang.format("%d dropped", recorder.dropped());
        r.centeredText(Theme.REGULAR, info, cx, Theme.baseline(Theme.REGULAR, 10, timeY + 20), 10, Theme.MUTED);

        float load = context.animate(loadShown, recording ? recorder.load() : 0, 1.2f);
        float barWidth = 180;
        float barX = cx - barWidth / 2;
        float barY = timeY + 36;
        r.rect(barX, barY, barWidth, 4, 2, 0xFF1E1E22);
        int loadColor = load < 0.5f ? Color.lerp(0xFF5AD27A, 0xFFFFC94A, load * 2) : Color.lerp(0xFFFFC94A, RED, (load - 0.5f) * 2);
        if (load > 0.01f) r.rect(barX, barY, Math.max(4, barWidth * load), 4, 2, loadColor);
        r.centeredText(Theme.REGULAR, Lang.tr("Encoder load"), cx, Theme.baseline(Theme.REGULAR, 9, barY + 16), 9, Theme.MUTED);
        r.popAlpha();
    }

    private void renderSettings(GuiContext context, Renderer2D r, float appear) {
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        if (in <= 0.01f) return;
        float cardX = x + SIDEBAR + CARD_X;
        float cardY = y + 84;
        List<Component<?>> rows = components();
        float inner = 0;
        for (Component<?> c : rows) if (c.setting().isVisible()) inner += c.height() + 6;
        float cardHeight = 44 + inner + 8;
        r.pushAlpha(in);
        r.push();
        r.translate((1 - in) * 16, 0);
        r.rect(cardX, cardY, CARD_WIDTH, cardHeight, 12, Theme.CARD);
        r.outline(cardX, cardY, CARD_WIDTH, cardHeight, 12, 1, Theme.CARD_BORDER);
        r.text(Theme.MEDIUM, Lang.tr("Video"), cardX + 14, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, cardY + 20), Theme.NAME_SIZE, Theme.TEXT);
        String folder = Lang.tr("Saved to .minecraft/recordings");
        r.text(Theme.REGULAR, folder, cardX + 14, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, cardY + 33), Theme.DESCRIPTION_SIZE, Theme.MUTED);

        float lock = context.animate(settingsLock, Recorder.get().recording() ? 1 : 0, 1.2f);
        boolean allowed = context.hoverAllowed;
        if (lock > 0.5f) context.hoverAllowed = false;
        r.pushAlpha(1 - 0.6f * lock);
        float rowY = cardY + 44;
        int index = 0;
        for (Component<?> c : rows) {
            if (!c.setting().isVisible()) continue;
            float rowIn = Animation.easeOutCubic(Animation.stagger(appear, 0.3f + index * 0.04f, 0.4f));
            r.pushAlpha(rowIn);
            c.render(context, cardX + 14, rowY + (1 - rowIn) * 6, CARD_WIDTH - 28);
            r.popAlpha();
            rowY += c.height() + 6;
            index++;
        }
        r.popAlpha();
        context.hoverAllowed = allowed;
        r.pop();
        r.popAlpha();
    }

    private void renderLibrary(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        refreshFiles();
        float left = x + SIDEBAR + 24;
        float top = y + 84;
        float width = MAIN - 48;
        float bottom = y + HEIGHT - 24;

        float pillX = x + SIDEBAR + MAIN - 24 - 150;
        float pillY = y + 25;
        float hover = context.animate(hovers[4], hovered == 4 ? 1 : 0, 1.3f);
        float press = context.spring(presses[4], 0, 600, 14);
        r.push();
        float pcx = pillX + 75;
        float pcy = pillY + 16;
        float ps = 1 - press * 0.04f;
        r.translate(pcx, pcy);
        r.scale(ps, ps);
        r.translate(-pcx, -pcy);
        r.rect(pillX, pillY, 150, 32, 16, Color.lerp(Theme.FIELD, 0x12FFFFFF, hover * 0.6f));
        r.icon(IconFont.FILL_FOLDER, pillX + 18, pcy, 12, Color.lerp(Theme.MUTED, Theme.TEXT, hover));
        r.text(Theme.REGULAR, Lang.tr("Open folder"), pillX + 32, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, pcy), Theme.LABEL_SIZE, Color.lerp(Theme.MUTED, Theme.TEXT, hover));
        r.pop();

        if (files.isEmpty()) {
            float in = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.5f));
            r.pushAlpha(in);
            float cx = left + width / 2;
            float cy = top + (bottom - top) / 2 - 20 + (1 - in) * 8;
            r.icon(IconFont.FILL_FOLDER, cx, cy - 22, 26, Theme.MUTED);
            r.centeredText(Theme.BOLD, Lang.tr("No recordings yet"), cx, Theme.textY(Theme.BOLD, 13, cy + 10), 13, Theme.TEXT);
            r.centeredText(Theme.REGULAR, Lang.tr("Press the big button on the first page"), cx, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 28), Theme.LABEL_SIZE, Theme.MUTED);
            r.popAlpha();
            return;
        }

        float overflow = Math.max(0, files.size() * ROW_HEIGHT - (bottom - top));
        filesScroll = Math.clamp(filesScroll, 0, overflow);
        float offset = context.animate(filesScrollShown, filesScroll, 1.5f);
        r.pushClip(left - 6, top, width + 12, bottom - top);
        while (rowHovers.size() < files.size()) rowHovers.add(new Animation(0));
        for (int i = 0; i < files.size(); i++) {
            float rowY = top + i * ROW_HEIGHT - offset;
            if (rowY + ROW_HEIGHT < top || rowY > bottom) continue;
            Path file = files.get(i);
            float rowIn = Animation.easeOutCubic(Animation.stagger(appear, 0.2f + Math.min(i, 10) * 0.035f, 0.4f));
            boolean over = context.isHovered(left, rowY, width, ROW_HEIGHT - 4) && context.mouseY >= top && context.mouseY < bottom;
            float h = context.animate(rowHovers.get(i), over ? 1 : 0, 1.4f);
            r.pushAlpha(rowIn);
            r.push();
            r.translate((1 - rowIn) * 12, 0);
            r.rect(left, rowY, width, ROW_HEIGHT - 4, 9, Color.lerp(0xFF0E0E10, 0xFF17171A, h));
            float cy = rowY + (ROW_HEIGHT - 4) / 2;
            r.circle(left + 18, cy, 9, Color.lerp(0xFF1C1C20, Color.multiplyAlpha(theme.accent, 0.35f), h));
            r.icon(IconFont.PLAY, left + 18.6f, cy, 8 * (1 + h * 0.1f), Color.lerp(Theme.MUTED, Theme.TEXT, h));
            String name = file.getFileName().toString();
            if (name.endsWith(".avi")) name = name.substring(0, name.length() - 4);
            r.text(Theme.MEDIUM, Theme.MEDIUM.trim(name, Theme.LABEL_SIZE, width - 160), left + 36, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, cy), Theme.LABEL_SIZE, Color.lerp(Theme.LABEL, Theme.TEXT, h));
            String size = size(fileSize(file));
            r.text(Theme.REGULAR, size, left + width - 14 - Theme.REGULAR.width(size, 9.5f), Theme.textY(Theme.REGULAR, 9.5f, cy), 9.5f, Theme.MUTED);
            if (over) context.tooltip(name, Lang.tr("Click to watch it"));
            r.pop();
            r.popAlpha();
        }
        r.popClip();
    }

    private void refreshFiles() {
        long now = System.currentTimeMillis();
        if (now - filesAt < 1500) return;
        filesAt = now;
        Path folder = Recorder.get().folder();
        if (!Files.isDirectory(folder)) {
            files = List.of();
            return;
        }
        try (Stream<Path> stream = Files.list(folder)) {
            files = stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".avi"))
                .sorted((a, b) -> Long.compare(modified(b), modified(a))).toList();
        } catch (IOException e) {
            files = List.of();
        }
    }

    private static long modified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    private static long fileSize(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0;
        }
    }

    private static String size(long bytes) {
        if (bytes >= 1L << 30) return String.format(Locale.ROOT, "%.2f GB", bytes / (double) (1L << 30));
        if (bytes >= 1L << 20) return String.format(Locale.ROOT, "%.1f MB", bytes / (double) (1L << 20));
        return String.format(Locale.ROOT, "%d KB", bytes >> 10);
    }

    private int buttonAt(float mouseX, float mouseY) {
        if (tab == RECORD && Math.hypot(mouseX - (x + SIDEBAR + BUTTON_X), mouseY - (y + BUTTON_Y)) <= BUTTON_RADIUS + 2) return 0;
        float centerX = x + SIDEBAR / 2;
        if (Math.hypot(mouseX - centerX, mouseY - (y + ICON_MODULES)) <= 19) return 1;
        for (int i = 0; i < ICON_TABS.length; i++) {
            if (Math.hypot(mouseX - centerX, mouseY - (y + ICON_TABS[i])) <= 19) return 2 + i;
        }
        if (tab == LIBRARY) {
            float pillX = x + SIDEBAR + MAIN - 24 - 150;
            if (mouseX >= pillX && mouseX < pillX + 150 && mouseY >= y + 25 && mouseY < y + 57) return 4;
        }
        return -1;
    }

    public int mouseClicked(GuiContext context, float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return NONE;
        int index = buttonAt(mouseX, mouseY);
        if (index < 0 && tab == RECORD && !Recorder.get().recording()) {
            boolean used = false;
            for (Component<?> c : components()) {
                if (c.setting().isVisible()) used |= c.mouseClicked(mouseX, mouseY, button);
            }
            if (used) return HANDLED;
        }
        if (index < 0 && tab == LIBRARY && button == InputConstants.MOUSE_BUTTON_LEFT) {
            Path file = fileAt(mouseX, mouseY);
            if (file != null) {
                Blaze3D.openPath(file);
                return HANDLED;
            }
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return HANDLED;
        if (index < 0) {
            boolean header = mouseY < y + 70 && mouseX >= x + SIDEBAR;
            boolean sidebar = mouseX < x + SIDEBAR;
            return header || sidebar ? DRAG : HANDLED;
        }
        presses[index].kick(6);
        switch (index) {
            case 0 -> toggleRecording();
            case 2, 3 -> selectTab(index - 2);
            case 4 -> {
                try {
                    Files.createDirectories(Recorder.get().folder());
                } catch (IOException ignored) {
                }
                Blaze3D.openPath(Recorder.get().folder());
            }
            default -> {
                return BACK;
            }
        }
        return HANDLED;
    }

    private Path fileAt(float mouseX, float mouseY) {
        float left = x + SIDEBAR + 24;
        float top = y + 84;
        float bottom = y + HEIGHT - 24;
        if (mouseX < left || mouseX > left + MAIN - 48 || mouseY < top || mouseY >= bottom) return null;
        int i = (int) ((mouseY - top + filesScrollShown.get()) / ROW_HEIGHT);
        return i >= 0 && i < files.size() ? files.get(i) : null;
    }

    public void mouseReleased(float mouseX, float mouseY, int button) {
        for (Component<?> c : components()) c.mouseReleased(mouseX, mouseY, button);
    }

    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY)) return false;
        if (mouseX < x + SIDEBAR) {
            selectTab(Math.clamp(tab + (amount < 0 ? 1 : -1), 0, ICON_TABS.length - 1));
            return true;
        }
        if (tab == RECORD) {
            for (Component<?> c : components()) {
                if (c.setting().isVisible() && c.mouseScrolled(mouseX, mouseY, amount)) return true;
            }
            return false;
        }
        filesScroll -= (float) amount * 40;
        return true;
    }

    void selectTab(int next) {
        if (next == tab) {
            iconBounce.kick(6);
            return;
        }
        lastTab = tab;
        tab = next;
        iconBounce.set(0);
        iconBounce.kick(10);
        filesAt = 0;
    }

    public boolean keyPressed(int key, boolean control) {
        for (Component<?> c : components()) {
            if (c.isCapturingKeys()) return c.keyPressed(key);
        }
        if (key == InputConstants.KEY_SPACE && tab == RECORD) {
            toggleRecording();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            selectTab((tab + 1) % ICON_TABS.length);
            return true;
        }
        return false;
    }

    public boolean capturesKeys() {
        for (Component<?> c : components()) {
            if (c.isCapturingKeys()) return true;
        }
        return false;
    }

    public void cancelInput() {
        for (Component<?> c : components()) c.cancelInput();
    }
}
