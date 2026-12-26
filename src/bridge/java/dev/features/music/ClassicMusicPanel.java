package dev.features.music;

import dev.ui.kit.*;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.core.config.Profile;
import dev.boot.Ruhtles;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.resources.Identifier;

import java.util.Locale;

final class ClassicMusicPanel {
    static final float SIDEBAR = 63;
    static final float MAIN = 665;
    static final float WIDTH = SIDEBAR + MAIN;
    static final float HEIGHT = 491;
    private static final float RADIUS = 15;
    private static final float COVER = 250;
    private static final float COVER_X = 24;
    private static final float COVER_Y = 84;
    private static final float COLUMN_X = COVER_X + COVER + 30;
    private static final float COLUMN_WIDTH = MAIN - COLUMN_X - 24;
    private static final float CONTROLS_Y = 268;
    private static final float LYRICS_BOTTOM = HEIGHT - 100;
    private static final float PILL_X = 452;
    private static final float PILL_Y = 25;
    private static final float PILL_WIDTH = 190;
    private static final float PILL_HEIGHT = 32;
    private static final float[] ICON_TABS = { 190, 236, 282 };
    private static final float ICON_MODULES = 346;
    private static final String[][] TAB_TIPS = {
        { "Now playing", "What is playing on this computer" },
        { "Browse", "Charts by genre and search, Ctrl F" },
        { "Library", "Your favorites and what you played lately" },
    };
    private static final float AVATAR_Y = 459;
    private static final int BARS = 56;
    private static final Identifier PLACEHOLDER = Theme.texture("hud/cover");

    static final int NONE = 0;
    static final int HANDLED = 1;
    static final int BACK = 2;
    static final int DRAG = 3;

    private static final int BUTTONS = 9;
    private static final int TAB_BUTTON = 6;
    static final int NOW = 0;
    private final Animation[] hovers = new Animation[BUTTONS];
    private final Spring[] presses = new Spring[BUTTONS];
    private final Animation playing = new Animation(0);
    private final Animation progress = new Animation(0);
    private final Animation pillHover = new Animation(0);
    private final Spring coverPop = new Spring(0);
    private final Spring titleSwap = new Spring(1);
    private final Spring iconBounce = new Spring(0);
    private final Animation volumeWave = new Animation(1);
    private final Animation controlsActive = new Animation(0);
    private final TextSwap subtitle = new TextSwap();
    private final float[] bars = new float[BARS];
    private final float[] barSeeds = new float[BARS];
    private final ClassicMusicCatalog catalog = new ClassicMusicCatalog();
    private final Animation[] pages = { new Animation(1), new Animation(0), new Animation(0) };
    private final Spring blob = new Spring(ICON_TABS[0]);
    private int tab = NOW;
    private int lastTab = NOW;
    private int coverVersion = -1;
    private final LyricsView lyrics = new LyricsView();
    private final Animation lyricsShown = new Animation(0);
    private final Animation lyricsTag = new Animation(0);
    private boolean lyricsOpen;
    private String lastTitle = "";
    private float marquee;
    private float zoom;
    private float x;
    private float y;

    ClassicMusicPanel() {
        for (int i = 0; i < BUTTONS; i++) {
            hovers[i] = new Animation(0);
            presses[i] = new Spring(0);
        }
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < BARS; i++) barSeeds[i] = random.nextFloat() * 6.28f;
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

    boolean onPlayer() {
        return tab == NOW && pages[NOW].get() > 0.5f;
    }

    float accountsRight() {
        boolean volume = MediaSession.get().systemVolume() >= 0;
        return x + SIDEBAR + PILL_X + (volume ? -8 : PILL_WIDTH);
    }

    private boolean overCover(float mouseX, float mouseY) {
        float coverX = x + SIDEBAR + COVER_X;
        float coverY = y + COVER_Y;
        return mouseX >= coverX && mouseX < coverX + COVER && mouseY >= coverY && mouseY < coverY + COVER;
    }

    void popIcon() {
        iconBounce.set(0);
        iconBounce.kick(10);
    }

    static String time(long ms) {
        if (ms < 0) return "--:--";
        long seconds = ms / 1000;
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private static float buttonX(int index) {
        float column = SIDEBAR + COLUMN_X + COLUMN_WIDTH / 2;
        return switch (index) {
            case 0 -> column - 62;
            case 1 -> column;
            case 2 -> column + 62;
            case 3 -> SIDEBAR + PILL_X + PILL_WIDTH - 41;
            case 4 -> SIDEBAR + PILL_X + PILL_WIDTH - 17;
            default -> SIDEBAR / 2;
        };
    }

    private static float buttonY(int index) {
        return switch (index) {
            case 3, 4 -> PILL_Y + PILL_HEIGHT / 2;
            case 5 -> ICON_MODULES;
            case 6, 7, 8 -> ICON_TABS[index - TAB_BUTTON];
            default -> CONTROLS_Y;
        };
    }

    private static float buttonRadius(int index) {
        return switch (index) {
            case 1 -> 25;
            case 0, 2 -> 18;
            case 3, 4 -> 10;
            default -> 18;
        };
    }

    private int buttonAt(float mouseX, float mouseY) {
        for (int i = 0; i < BUTTONS; i++) {
            if (i == 3 || i == 4) continue;
            if (i <= 2 && (tab != NOW || lyricsOpen)) continue;
            if (Math.hypot(mouseX - (x + buttonX(i)), mouseY - (y + buttonY(i))) <= buttonRadius(i) + 1) return i;
        }
        return -1;
    }

    void render(GuiContext context, float x, float y, float appear, float fade) {
        this.x = x;
        this.y = y;
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        MediaSession.Track track = MediaSession.get().systemTrack();
        Identifier cover = MediaSession.get().systemCover();

        if (track != null && track.coverVersion() != coverVersion) {
            if (coverVersion >= 0) {
                coverPop.kick(5);
                if (theme.particles) context.particles.burst(x + SIDEBAR + COVER_X + COVER / 2, y + COVER_Y + COVER / 2, 10, Particles.Kind.SPARKLE, theme.accent, 60);
            }
            coverVersion = track.coverVersion();
        }
        String title = track == null ? Lang.tr("Nothing playing") : track.title();
        if (!title.equals(lastTitle)) {
            lastTitle = title;
            marquee = 0;
            titleSwap.set(0);
        }
        boolean isPlaying = track != null && track.playing();
        float play = context.animate(playing, isPlaying ? 1 : 0, 0.5f);
        zoom += context.delta * play;
        int hovered = context.hoverAllowed ? buttonAt(context.mouseX, context.mouseY) : -1;

        r.outerShadow(x, y, WIDTH, HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Theme.GLASS_SHADOW);
        if (theme.glass && fade > 0.02f) r.blur(x, y, SIDEBAR + RADIUS, HEIGHT, RADIUS, Theme.GLASS_BLUR * fade);

        renderMain(context, r, theme, track, cover, play, appear, hovered, fade);

        int sidebar = theme.glass ? Theme.GLASS : 0xFF0B0B0D;
        r.rect(x, y, SIDEBAR, HEIGHT, RADIUS, 0, 0, RADIUS, sidebar);
        renderSidebar(context, r, theme, appear, hovered);
    }

    private void renderSidebar(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        float logoIn = Animation.easeOutBack(Animation.stagger(appear, 0.05f, 0.6f));
        r.push();
        float logoX = x + 22 + 10;
        float logoY = y + 24 + 9;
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
        for (int i = 0; i < ICON_TABS.length; i++) {
            int index = TAB_BUTTON + i;
            float iconY = y + ICON_TABS[i];
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.12f + i * 0.05f, 0.5f));
            float hover = context.animate(hovers[index], hovered == index ? 1 : 0, 1.3f);
            float press = context.spring(presses[index], 0, 600, 14);
            float selected = Animation.clamp01(1 - Math.abs(blobY - ICON_TABS[i]) / 46);
            float tilt = i == tab ? bounce : 0;
            float size = 13 * in * (1 + hover * 0.1f - press * 0.08f + tilt * 0.05f);
            if (size < 0.01f) continue;
            int color = Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.58f * Math.max(selected, hover * 0.8f)));
            r.push();
            r.rotate(tilt * 2.5f, centerX, iconY);
            r.icon(i == 0 ? IconFont.FILL_MUSIC : i == 1 ? IconFont.FILL_COMPASS : IconFont.FILL_LIBRARY, centerX, iconY, size, color);
            r.pop();
            if (hovered == index) context.tooltip(Lang.tr(TAB_TIPS[i][0]), Lang.tr(TAB_TIPS[i][1]));
        }
        float lineIn = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        r.rect(centerX - 10 * lineIn, y + (ICON_TABS[2] + ICON_MODULES) / 2, 20 * lineIn, 1, 0.5f, 0x14FFFFFF);

        float hover = context.animate(hovers[5], hovered == 5 ? 1 : 0, 1.3f);
        float press = context.spring(presses[5], 0, 600, 14);
        float modulesIn = Animation.easeOutBack(Animation.stagger(appear, 0.18f, 0.5f));
        float size = 13 * modulesIn * (1 + hover * 0.1f - press * 0.08f);
        if (size > 0.01f) Icons.grid(r, centerX, y + ICON_MODULES, size * 0.85f, Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.45f * hover)));
        if (hovered == 5) context.tooltip(Lang.tr("Modules"), Lang.tr("Back to the menu, or swipe right outside the window"));

        float avatarIn = Animation.easeOutBack(Animation.stagger(appear, 0.3f, 0.6f));
        float radius = 16 * avatarIn;
        if (radius > 0.1f) {
            r.texture(Profile.get().avatar(), centerX - radius, y + AVATAR_Y - radius, radius * 2, radius * 2, radius, Color.WHITE);
            r.circleOutline(centerX, y + AVATAR_Y, radius, 1, 0x1FFFFFFF);
        }
    }

    private void renderMain(GuiContext context, Renderer2D r, Theme theme, MediaSession.Track track, Identifier cover,
                            float play, float appear, int hovered, float fade) {
        float mainX = x + SIDEBAR;
        r.rect(mainX - 1, y, MAIN + 1, HEIGHT, 0, RADIUS, RADIUS, 0, Color.BLACK);

        r.pushClip(mainX, y, MAIN, HEIGHT);
        float ambient = Animation.easeOutCubic(Animation.stagger(appear, 0, 0.8f));
        if (cover != null && ambient > 0.01f) {
            float areaX = mainX - RADIUS;
            float areaWidth = MAIN + RADIUS;
            float drift = 1.15f + 0.04f * (float) Math.sin(zoom * 0.35f);
            float halfV = HEIGHT / areaWidth / 2 / drift;
            float halfU = 0.5f / drift;
            r.pushAlpha(0.6f * ambient);
            r.texture(cover, areaX, y, areaWidth, HEIGHT, 0.5f - halfU, 0.5f - halfV, 0.5f + halfU, 0.5f + halfV, RADIUS, Color.WHITE, true);
            r.popAlpha();
            if (fade > 0.02f) r.blur(areaX, y, areaWidth, HEIGHT, RADIUS, 5 * fade);
            r.verticalGradient(areaX, y, areaWidth, HEIGHT, RADIUS, Color.withAlpha(Color.BLACK, 0.55f), Color.withAlpha(Color.BLACK, 0.92f));
        }

        int direction = Integer.compare(tab, lastTab);
        for (int i = 0; i < pages.length; i++) {
            float shown = context.animate(pages[i], i == tab ? 1 : 0, 0.9f);
            if (shown <= 0.01f) continue;
            float ease = Animation.easeOutCubic(shown);
            float slide = (1 - ease) * 26 * (i == tab ? direction : -direction);
            float pageAppear = i == tab ? Math.min(appear, 0.3f + 0.7f * shown) : appear;
            r.pushAlpha(ease);
            r.push();
            r.translate(0, slide);
            if (i == NOW) {
                renderHeader(context, r, track, pageAppear, hovered);
                renderCover(context, r, cover, play, pageAppear);
                renderColumn(context, r, theme, track, play, pageAppear, hovered, i == tab);
                renderBars(context, r, theme, play, pageAppear);
            } else {
                catalog.render(context, mainX, y, i, i == tab ? Math.min(appear, shown) : appear, i == tab);
            }
            r.pop();
            r.popAlpha();
        }
        r.popClip();
    }

    private void renderHeader(GuiContext context, Renderer2D r, MediaSession.Track track, float appear, int hovered) {
        float headerIn = Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f));
        r.pushAlpha(headerIn);
        r.push();
        r.translate(0, (1 - headerIn) * -8);
        float textX = x + SIDEBAR + 24;
        r.text(Theme.BOLD, Lang.tr("Music"), textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, y + 39.4f), Theme.TITLE_SIZE, Theme.TEXT);
        String sub = track == null ? Lang.tr("Nothing is playing") : source(track.owner()) + " · " + Lang.tr(track.playing() ? "playing" : "paused");
        r.text(Theme.REGULAR, sub, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, y + 55.5f), Theme.SUBTITLE_SIZE, Theme.MUTED);

        float level = MediaSession.get().systemVolume();
        if (draggingVolume) setVolumeFromMouse(context.mouseX);
        float shownIn = context.animate(volumeIn, level >= 0 ? 1 : 0, 1.2f);
        if (shownIn > 0.01f && level >= 0) {
            float pillX = x + SIDEBAR + PILL_X;
            float pillY = y + PILL_Y;
            float centerY = pillY + PILL_HEIGHT / 2;
            boolean over = draggingVolume || context.isHovered(pillX, pillY, PILL_WIDTH, PILL_HEIGHT);
            float h = context.animate(pillHover, over ? 1 : 0, 1.4f);
            if (volumeLevel.get() < 0) volumeLevel.set(level);
            float shown = Math.clamp(context.animate(volumeLevel, level, 2.5f), 0, 1);
            r.pushAlpha(shownIn);
            r.rect(pillX, pillY, PILL_WIDTH, PILL_HEIGHT, PILL_HEIGHT / 2, Theme.FIELD);
            r.icon(IconFont.FILL_VOLUME, pillX + 17, centerY, 11, Color.lerp(Theme.MUTED, Theme.TEXT, h));
            float barLeft = volumeBarLeft();
            float thickness = 3 + h * 1.5f;
            r.rect(barLeft, centerY - thickness / 2, VOLUME_BAR, thickness, thickness / 2, Theme.TRACK);
            r.rect(barLeft, centerY - thickness / 2, Math.max(thickness, VOLUME_BAR * shown), thickness, thickness / 2, Color.lerp(Theme.LABEL, context.theme.accent, h));
            if (h > 0.01f) r.circle(barLeft + VOLUME_BAR * shown, centerY, 4.5f * h, Color.WHITE);
            String percent = Math.round(level * 100) + "%";
            r.text(Theme.MEDIUM, percent, pillX + PILL_WIDTH - 16 - Theme.MEDIUM.width(percent, Theme.HINT_SIZE + 1), Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE + 1, centerY),
                Theme.HINT_SIZE + 1, Theme.LABEL);
            r.popAlpha();
            if (over && !draggingVolume) context.tooltip(Lang.format("Volume %d%%", Math.round(level * 100)), Lang.tr("The volume of Windows, the wheel works anywhere here"));
        }
        r.pop();
        r.popAlpha();
    }

    private void renderCover(GuiContext context, Renderer2D r, Identifier cover, float play, float appear) {
        float coverIn = Animation.easeOutBack(Animation.stagger(appear, 0.1f, 0.6f));
        float pop = context.spring(coverPop, 0, 300, 12);
        float coverX = x + SIDEBAR + COVER_X;
        float coverY = y + COVER_Y;
        float cx = coverX + COVER / 2;
        float cy = coverY + COVER / 2;
        float s = (0.94f + 0.06f * coverIn) * (0.97f + 0.03f * play + pop * 0.02f);
        float breathe = 1.03f + 0.02f * (float) Math.sin(zoom * 0.6f) * play;
        float half = 0.5f / breathe;

        r.push();
        r.translate(cx, cy);
        r.scale(s, s);
        r.translate(-cx, -cy);
        r.pushAlpha(Animation.clamp01(coverIn * 1.5f));
        r.shadow(coverX + 8, coverY + 16, COVER - 16, COVER - 8, 14, 34, Color.withAlpha(Color.BLACK, 0.6f));
        r.texture(cover != null ? cover : PLACEHOLDER, coverX, coverY, COVER, COVER, 0.5f - half, 0.5f - half, 0.5f + half, 0.5f + half, 12, Color.WHITE, true);
        r.outline(coverX, coverY, COVER, COVER, 12, 1, Theme.CARD_BORDER);
        r.popAlpha();
        r.pop();
    }

    private void renderColumn(GuiContext context, Renderer2D r, Theme theme, MediaSession.Track track, float play, float appear, int hovered,
                              boolean current) {
        boolean overCover = current && context.hoverAllowed && track != null && overCover(context.mouseX, context.mouseY);
        float tag = context.animate(lyricsTag, overCover || lyricsOpen ? 1 : 0, 1.3f);
        LyricsView.drawTag(r, theme, x + SIDEBAR + COVER_X + COVER - 12, y + COVER_Y + 12, tag * appear, lyricsOpen);
        float lyricsIn = Animation.easeInOutCubic(context.animate(lyricsShown, lyricsOpen ? 1 : 0, 0.9f));
        if (lyricsIn < 0.999f) {
            r.pushAlpha(1 - lyricsIn);
            r.push();
            r.translate(-lyricsIn * 18, 0);
            renderTrack(context, r, theme, track, play, appear);
            renderControls(context, r, theme, track != null, play, appear, hovered);
            r.pop();
            r.popAlpha();
        }
        if (lyricsIn <= 0.001f) return;
        r.pushAlpha(lyricsIn);
        r.push();
        r.translate((1 - lyricsIn) * 18, 0);
        float top = y + COVER_Y - 6;
        lyrics.render(context, r, theme, track, x + SIDEBAR + COLUMN_X, top, COLUMN_WIDTH, y + LYRICS_BOTTOM - top, Math.min(appear, lyricsIn), false);
        r.pop();
        r.popAlpha();
    }

    private void renderTrack(GuiContext context, Renderer2D r, Theme theme, MediaSession.Track track, float play, float appear) {
        float textIn = Animation.easeOutCubic(Animation.stagger(appear, 0.22f, 0.55f));
        float textX = x + SIDEBAR + COLUMN_X;
        r.pushAlpha(textIn);
        r.push();
        r.translate((1 - textIn) * 12, 0);

        r.text(Theme.MEDIUM, Lang.tr("NOW PLAYING"), textX, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, y + 112), Theme.HINT_SIZE, Theme.MUTED);

        float swap = context.spring(titleSwap, 1, 260, 20);
        r.pushClip(textX - 2, y + 120, COLUMN_WIDTH + 4, 64);
        r.pushAlpha(Animation.clamp01(swap));
        r.push();
        r.translate(0, (1 - swap) * 12);
        drawTitle(context, r, lastTitle, textX, y + 146);
        String artist = track == null ? Lang.tr("Play something in any player") : track.artist().isEmpty() ? Lang.tr("Unknown artist") : track.artist();
        r.text(Theme.REGULAR, Theme.REGULAR.trim(artist, 13, COLUMN_WIDTH), textX, Theme.baseline(Theme.REGULAR, 13, y + 168), 13, Theme.LABEL);
        r.pop();
        r.popAlpha();
        r.popClip();

        long position = track == null ? -1 : track.position();
        long duration = track == null ? -1 : track.durationMs();
        float fraction = duration > 0 ? Math.clamp(position / (float) duration, 0, 1) : 0;
        float shown = context.animate(progress, fraction, 0.4f);
        float grow = Animation.easeOutCubic(Animation.stagger(appear, 0.35f, 0.6f));
        float barY = y + 204;
        r.rect(textX, barY, COLUMN_WIDTH, 4, 2, Theme.TRACK);
        float filled = Math.max(4, COLUMN_WIDTH * shown * grow);
        r.rect(textX, barY, filled, 4, 2, theme.accent);
        float knob = 4.5f + 0.8f * play * (0.5f + 0.5f * (float) Math.sin(context.time * 4));
        r.circle(textX + filled - 2, barY + 2, knob + 3, Color.multiplyAlpha(theme.accent, 0.18f * play));
        r.circle(textX + filled - 2, barY + 2, knob * grow, theme.accent);
        String elapsed = time(position);
        String total = time(duration);
        float timesY = Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, barY + 18);
        r.text(Theme.MEDIUM, elapsed, textX, timesY, Theme.HINT_SIZE, Theme.MUTED);
        r.text(Theme.MEDIUM, total, textX + COLUMN_WIDTH - Theme.MEDIUM.width(total, Theme.HINT_SIZE), timesY, Theme.HINT_SIZE, Theme.MUTED);
        r.pop();
        r.popAlpha();
    }

    private static String source(String owner) {
        String lower = owner.toLowerCase(Locale.ROOT);
        if (lower.contains("spotify")) return "Spotify";
        if (lower.contains("yandex") && lower.contains("music")) return Lang.tr("Yandex Music");
        if (lower.contains("yandex") || lower.contains("browser.exe")) return Lang.tr("Yandex Browser");
        if (lower.contains("msedge") || lower.contains("microsoftedge")) return "Edge";
        if (lower.contains("chrome")) return "Chrome";
        if (lower.contains("firefox")) return "Firefox";
        if (lower.contains("opera")) return "Opera";
        if (lower.contains("brave")) return "Brave";
        if (lower.contains("telegram")) return "Telegram";
        if (lower.contains("discord")) return "Discord";
        if (lower.contains("vlc")) return "VLC";
        if (lower.contains("aimp")) return "AIMP";
        if (lower.contains("foobar")) return "foobar2000";
        if (lower.contains("itunes") || lower.contains("applemusic")) return "Apple Music";
        if (lower.contains("zunemusic") || lower.contains("mediaplayer")) return Lang.tr("Media Player");
        if (lower.contains("vkmusic") || lower.contains("vk ")) return "VK";
        String name = owner;
        int slash = Math.max(name.lastIndexOf('\\'), name.lastIndexOf('/'));
        if (slash >= 0) name = name.substring(slash + 1);
        int bang = name.indexOf('!');
        if (bang > 0) name = name.substring(0, bang);
        if (name.toLowerCase(Locale.ROOT).endsWith(".exe")) name = name.substring(0, name.length() - 4);
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) name = name.substring(dot + 1);
        int underscore = name.indexOf('_');
        if (underscore > 0) name = name.substring(0, underscore);
        if (name.isEmpty()) return Lang.tr("System player");
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private void drawTitle(GuiContext context, Renderer2D r, String title, float textX, float baseline) {
        float size = 22;
        float textY = Theme.baseline(Theme.BOLD, size, baseline);
        float titleWidth = Theme.BOLD.width(title, size);
        if (titleWidth <= COLUMN_WIDTH) {
            r.text(Theme.BOLD, title, textX, textY, size, Theme.TEXT);
            return;
        }

        float overflow = titleWidth - COLUMN_WIDTH + 10;
        float travel = overflow / 26;
        float cycle = 2.5f + travel * 2 + 1.5f;
        marquee = (marquee + context.delta) % cycle;
        float t = marquee < 2.5f ? 0 : marquee < 2.5f + travel ? (marquee - 2.5f) / travel : marquee < 4 + travel ? 1 : 1 - (marquee - 4 - travel) / travel;
        float offset = overflow * Animation.easeInOutCubic(Math.clamp(t, 0, 1));
        r.pushClip(textX, baseline - size * 1.2f, COLUMN_WIDTH, size * 1.6f);
        r.text(Theme.BOLD, title, textX - offset, textY, size, Theme.TEXT);
        r.popClip();
    }

    private void renderControls(GuiContext context, Renderer2D r, Theme theme, boolean active, float play, float appear, int hovered) {
        float centerY = y + CONTROLS_Y;
        float dim = 0.45f + 0.55f * context.animate(controlsActive, active ? 1 : 0, 1.1f);
        for (int i = 0; i <= 2; i++) {
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.32f + i * 0.06f, 0.5f));
            if (in <= 0.01f) continue;
            float hover = context.animate(hovers[i], hovered == i ? 1 : 0, 1.3f);
            float press = context.spring(presses[i], 0, 600, 14);
            float centerX = x + buttonX(i);
            float radius = buttonRadius(i) * in * (1 + hover * 0.05f - press * 0.08f);

            if (i == 1) {
                if (hover > 0.01f) r.circle(centerX, centerY, radius + 4 * hover, Color.multiplyAlpha(theme.accent, 0.14f * hover));
                r.shadow(centerX - radius, centerY - radius + 4, radius * 2, radius * 2, radius, 14, Color.withAlpha(Color.BLACK, 0.45f));
                r.circle(centerX, centerY, radius, Color.multiplyAlpha(theme.accent, dim));
                int icon = theme.onAccent();
                float iconSize = 17 * radius / buttonRadius(1);
                if (play < 0.99f) {
                    r.pushAlpha(1 - play);
                    r.icon(IconFont.PLAY, centerX + 1.2f, centerY, iconSize * (1 - play * 0.3f), icon);
                    r.popAlpha();
                }
                if (play > 0.01f) {
                    r.pushAlpha(play);
                    r.icon(IconFont.PAUSE, centerX, centerY, iconSize * (0.7f + play * 0.3f), icon);
                    r.popAlpha();
                }
                continue;
            }

            r.circle(centerX, centerY, radius, Color.lerp(0x00FFFFFF, 0x1AFFFFFF, hover));
            int color = Color.multiplyAlpha(Color.lerp(Theme.LABEL, Theme.TEXT, hover), dim);
            Icon icon = i == 0 ? IconFont.PREVIOUS : IconFont.NEXT;
            r.push();
            r.translate((i == 0 ? -1 : 1) * press * 3, 0);
            r.icon(icon, centerX, centerY, 15 * in, color);
            r.pop();
        }
        if (hovered == 1) context.tooltip(Lang.tr(play > 0.5f ? "Pause" : "Play"), Lang.tr("Space works too"));
        else if (hovered == 0) context.tooltip(Lang.tr("Previous"), Lang.tr("Back to the last track"));
        else if (hovered == 2) context.tooltip(Lang.tr("Next"), Lang.tr("Skip to the next track"));
    }

    private void renderBars(GuiContext context, Renderer2D r, Theme theme, float play, float appear) {
        float left = x + SIDEBAR + 24;
        float right = x + SIDEBAR + MAIN - 24;
        float bottom = y + HEIGHT - 26;
        float gap = 3;
        float barWidth = (right - left - gap * (BARS - 1)) / BARS;
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.4f, 0.8f));
        float step = 1 - (float) Math.exp(-context.delta * 10);
        for (int i = 0; i < BARS; i++) {
            float seed = barSeeds[i];
            float t = context.time;
            float wave = (float) (0.55 + 0.25 * Math.sin(t * (2.1 + seed * 0.4) + seed * 3) + 0.2 * Math.sin(t * (5.3 + seed) + i * 0.45));
            float swell = (float) (0.5 + 0.5 * Math.sin(t * 1.3 - i * 0.18));
            float target = 0.06f + play * wave * (0.45f + 0.55f * swell);
            bars[i] += (target - bars[i]) * step;
            float h = Math.max(3, 64 * bars[i] * in);
            float bx = left + i * (barWidth + gap);
            r.verticalGradient(bx, bottom - h, barWidth, h, Math.min(2, barWidth / 2), Color.multiplyAlpha(theme.accent, 0.42f), Color.multiplyAlpha(theme.accent, 0.06f));
        }
    }

    int mouseClicked(GuiContext context, float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return NONE;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return HANDLED;
        if (overVolume(mouseX, mouseY)) {
            draggingVolume = true;
            setVolumeFromMouse(mouseX);
            return HANDLED;
        }
        int index = buttonAt(mouseX, mouseY);
        if (index < 0 && tab != NOW && mouseX >= x + SIDEBAR) {
            ClassicMusicCatalog.Click click = catalog.mouseClicked(context, mouseX, mouseY);
            if (click == ClassicMusicCatalog.Click.OPEN_PLAYER) selectTab(NOW);
            if (click != ClassicMusicCatalog.Click.NONE) return HANDLED;
        }
        if (index < 0 && tab == NOW && overCover(mouseX, mouseY) && MediaSession.get().systemTrack() != null) {
            lyricsOpen = !lyricsOpen;
            coverPop.kick(4);
            return HANDLED;
        }
        if (index < 0) {
            boolean header = mouseY < y + 70 && mouseX >= x + SIDEBAR;
            boolean sidebar = mouseX < x + SIDEBAR;
            return header || sidebar ? DRAG : HANDLED;
        }
        presses[index].kick(6);
        switch (index) {
            case 0 -> MediaSession.get().previousSystem();
            case 1 -> MediaSession.get().toggleSystem();
            case 2 -> MediaSession.get().nextSystem();
            case 6, 7, 8 -> selectTab(index - TAB_BUTTON);
            default -> {
                return BACK;
            }
        }
        return HANDLED;
    }

    boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY)) return false;
        if (mouseX < x + SIDEBAR) {
            selectTab(Math.clamp(tab + (amount < 0 ? 1 : -1), 0, ICON_TABS.length - 1));
            return true;
        }
        if (tab != NOW) return catalog.mouseScrolled(mouseX, mouseY, amount);
        if (lyricsOpen && mouseX >= x + SIDEBAR + COLUMN_X - 6 && mouseY >= y + COVER_Y - 6 && mouseY < y + LYRICS_BOTTOM) {
            lyrics.scrollBy((float) amount * 40);
            return true;
        }
        float level = MediaSession.get().systemVolume();
        if (level < 0 || amount == 0) return false;
        MediaSession.get().setSystemVolume(level + (float) Math.signum(amount) * 0.05f);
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
        presses[TAB_BUTTON + next].kick(6);
        if (next != ClassicMusicCatalog.BROWSE) catalog.searchFocused = false;
    }

    boolean keyPressed(int key, boolean control) {
        if (control && key == InputConstants.KEY_F) {
            selectTab(ClassicMusicCatalog.BROWSE);
            catalog.focusSearch();
            return true;
        }
        if (tab != NOW && catalog.keyPressed(key, control)) return true;
        if (key == InputConstants.KEY_SPACE) {
            togglePlayback();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            selectTab((tab + 1) % ICON_TABS.length);
            return true;
        }
        return false;
    }

    boolean capturesKeys() {
        return tab == ClassicMusicCatalog.BROWSE && catalog.capturesKeys();
    }

    void charTyped(int codepoint) {
        if (tab == ClassicMusicCatalog.BROWSE) catalog.charTyped(codepoint);
        else if (tab == ClassicMusicCatalog.LIBRARY && !Character.isWhitespace(codepoint)) {
            selectTab(ClassicMusicCatalog.BROWSE);
            catalog.charTyped(codepoint);
        }
    }

    void togglePlayback() {
        presses[1].kick(6);
        MediaSession.get().toggleSystem();
    }

    private static final float VOLUME_BAR = PILL_WIDTH - 32 - 52;
    private final Animation volumeIn = new Animation(0);
    private final Animation volumeLevel = new Animation(-1);
    private boolean draggingVolume;

    private float volumeBarLeft() {
        return x + SIDEBAR + PILL_X + 32;
    }

    private boolean overVolume(float mouseX, float mouseY) {
        float pillX = x + SIDEBAR + PILL_X;
        float pillY = y + PILL_Y;
        return tab == NOW && MediaSession.get().systemVolume() >= 0 && mouseX >= pillX && mouseX < pillX + PILL_WIDTH && mouseY >= pillY && mouseY < pillY + PILL_HEIGHT;
    }

    private void setVolumeFromMouse(float mouseX) {
        MediaSession.get().setSystemVolume((mouseX - volumeBarLeft()) / VOLUME_BAR);
    }

    void mouseReleased() {
        draggingVolume = false;
    }
}
