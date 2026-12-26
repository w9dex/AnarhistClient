package dev.features.music;

import dev.ui.kit.*;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.core.config.Profile;
import dev.boot.Ruhtles;
import dev.features.music.ClassicMusicLibrary.Track;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ClassicMusicCatalog {
    static final int BROWSE = 1;
    static final int LIBRARY = 2;

    private static final float PAD = 24;
    private static final float WIDTH = ClassicMusicPanel.MAIN - PAD * 2;
    private static final float SEARCH_WIDTH = 270;
    private static final float SEARCH_HEIGHT = 32;
    private static final float SEARCH_Y = 25;
    private static final float CHIPS_Y = 78;
    private static final float CHIP_HEIGHT = 26;
    private static final float CHIP_GAP = 6;
    private static final float LIST_Y = 120;
    private static final float ROW_HEIGHT = 46;
    private static final float ROWS_Y = LIST_Y + 22;
    private static final float MINI_HEIGHT = 56;
    private static final float MINI_Y = ClassicMusicPanel.HEIGHT - MINI_HEIGHT - 14;
    private static final float ROWS_BOTTOM = MINI_Y - 10;
    private static final float ALBUM_X = WIDTH * 0.55f;
    private static final float HEART_X = WIDTH - 66;
    private static final float DEBOUNCE = 0.4f;
    private static final int MAX_QUERY = 60;
    private static final String[] LIBRARY_TABS = { "Favorites", "Recently played" };
    private static final Object[] LIBRARY_LISTS = { new Object(), new Object() };

    private final ClassicMusicLibrary library = ClassicMusicLibrary.get();
    private final Animation searchFocus = new Animation(0);
    private final Animation searchHover = new Animation(0);
    private final Animation clearHover = new Animation(0);
    private final Spring searchTyped = new Spring(0);
    private final Spring searchShake = new Spring(0);
    private final Animation chipX = new Animation(-1);
    private final Animation chipWidth = new Animation(0);
    private final Animation chipShown = new Animation(1);
    private final Animation listAppear = new Animation(0);
    private final Animation scroll = new Animation(0);
    private final Animation chipsScroll = new Animation(0);
    private final Animation[] miniHovers = { new Animation(0), new Animation(0), new Animation(0), new Animation(0) };
    private final Spring[] miniPresses = { new Spring(0), new Spring(0), new Spring(0), new Spring(0) };
    private final Map<String, Animation> rowHovers = new HashMap<>();
    private final Map<String, Animation> heartHovers = new HashMap<>();
    private final Map<String, Spring> heartPops = new HashMap<>();
    private final Map<String, Spring> rowPresses = new HashMap<>();
    private final Animation[] chipHovers = new Animation[Math.max(ClassicMusicLibrary.CATEGORIES.size(), LIBRARY_TABS.length)];
    private final Map<String, Animation> rowPlaying = new HashMap<>();
    private final TextSwap[] subtitleText = { new TextSwap(), new TextSwap(), new TextSwap() };
    private final Animation searchFilled = new Animation(0);
    private final Animation searchCaret = new Animation(-1);
    private final Animation busyShown = new Animation(0);
    private final Animation retryHover = new Animation(0);
    private final Animation[] stateFade = { new Animation(1), new Animation(1), new Animation(1) };
    private final int[] shownState = { -1, -1, -1 };
    private final Animation miniPlay = new Animation(0);
    private final Animation miniActive = new Animation(0);
    private final Animation miniProgress = new Animation(-1);
    private final TextSwap miniTitle = new TextSwap();
    private final TextSwap miniArtist = new TextSwap();

    String query = "";
    boolean searchFocused;
    private String committed = "";
    private float sinceTyped;
    private int category;
    private int libraryTab;
    private float scrollTarget;
    private float chipsScrollTarget;
    private @Nullable Object shownList;
    private int shownPage = -1;
    private @Nullable String pendingKey;
    private float pendingTime;
    private float x;
    private float y;
    private int page = BROWSE;

    private int hoveredRow = -1;
    private boolean hoveredHeart;
    private int hoveredChip = -1;
    private int hoveredMini = -1;
    private boolean hoveredRetry;
    private boolean hoveredClear;
    private boolean hoveredSearch;
    private @Nullable List<Track> rows;
    private ClassicMusicLibrary.@Nullable Result result;

    ClassicMusicCatalog() {
        for (int i = 0; i < chipHovers.length; i++) chipHovers[i] = new Animation(0);
    }

    void render(GuiContext context, float x, float y, int page, float appear, boolean active) {
        this.x = x;
        this.y = y;
        this.page = page;
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        boolean hover = active && context.hoverAllowed;

        if (page == BROWSE) {
            sinceTyped += context.delta;
            String clean = clean(query);
            if (!clean.equals(committed) && (sinceTyped >= DEBOUNCE || clean.isEmpty())) commit();
        }
        if (pendingKey != null) {
            pendingTime += context.delta;
            if (pendingTime > 10) pendingKey = null;
        }

        rows = null;
        result = null;
        if (page == BROWSE) {
            result = committed.isEmpty() ? library.chart(ClassicMusicLibrary.CATEGORIES.get(category)) : library.search(committed);
            rows = result.tracks();
        } else {
            rows = libraryTab == 0 ? library.favorites() : library.recent();
        }
        Object identity = page == BROWSE ? result : LIBRARY_LISTS[libraryTab];
        if (identity != shownList || page != shownPage) {
            shownList = identity;
            shownPage = page;
            listAppear.set(0);
            scrollTarget = 0;
            scroll.set(0);
        }
        if (rows != null) context.animate(listAppear, 1, 0.55f);

        float headerIn = Animation.easeOutCubic(Animation.stagger(appear, 0.05f, 0.5f));
        r.pushAlpha(headerIn);
        r.push();
        r.translate(0, (1 - headerIn) * -8);
        renderHeader(context, r, theme, hover);
        r.pop();
        r.popAlpha();

        float chipsIn = Animation.easeOutCubic(Animation.stagger(appear, 0.12f, 0.5f));
        r.pushAlpha(chipsIn);
        r.push();
        r.translate((1 - chipsIn) * 14, 0);
        renderChips(context, r, theme, hover);
        r.pop();
        r.popAlpha();

        float listIn = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.6f));
        r.pushAlpha(listIn);
        r.push();
        r.translate(0, (1 - listIn) * 10);
        renderList(context, r, theme, hover);
        r.pop();
        r.popAlpha();

        float miniIn = Animation.easeOutBack(Animation.stagger(appear, 0.3f, 0.6f));
        r.pushAlpha(Animation.clamp01(miniIn));
        r.push();
        r.translate(0, (1 - miniIn) * 18);
        renderMini(context, r, theme, hover);
        r.pop();
        r.popAlpha();
    }

    private void renderHeader(GuiContext context, Renderer2D r, Theme theme, boolean hover) {
        float textX = x + PAD;
        String title = Lang.tr(page == BROWSE ? "Browse" : "Library");
        r.text(Theme.BOLD, title, textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, y + 39.4f), Theme.TITLE_SIZE, Theme.TEXT);
        subtitleText[page].draw(r, Theme.REGULAR, subtitle(), textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, y + 55.5f), Theme.SUBTITLE_SIZE, Theme.MUTED, 0, context.delta);
        if (page == BROWSE) renderSearch(context, r, theme, hover);
    }

    private String subtitle() {
        if (page == LIBRARY) {
            int favorites = library.favorites().size();
            int recent = library.recent().size();
            return count(favorites, "%d favorite", "%d favorites") + " · " + count(recent, "%d track played lately", "%d tracks played lately");
        }
        if (!committed.isEmpty()) {
            if (result == null || result.loading()) return Lang.tr("Searching…");
            if (result.failed()) return Lang.tr("Search is unavailable right now");
            List<Track> found = result.tracks();
            int size = found == null ? 0 : found.size();
            return Lang.format(size == 1 ? "%d result for “%s”" : "%d results for “%s”", size, committed);
        }
        String name = ClassicMusicLibrary.CATEGORIES.get(category).name();
        return Lang.format("Top charts · %s", Lang.tr(name));
    }

    private static String count(int count, String one, String many) {
        return Lang.format(count == 1 ? one : many, count);
    }

    private void renderSearch(GuiContext context, Renderer2D r, Theme theme, boolean hover) {
        float fieldX = x + ClassicMusicPanel.MAIN - PAD - SEARCH_WIDTH;
        float fieldY = y + SEARCH_Y;
        float centerY = fieldY + SEARCH_HEIGHT / 2;
        hoveredSearch = hover && context.isHovered(fieldX, fieldY, SEARCH_WIDTH, SEARCH_HEIGHT);
        float focus = context.animate(searchFocus, searchFocused ? 1 : 0, 1.2f);
        float over = context.animate(searchHover, hoveredSearch ? 1 : 0, 1.2f);
        float bump = context.spring(searchTyped, 0, 700, 18);
        float shake = context.spring(searchShake, 0, 500, 9);

        r.push();
        r.translate(shake * 3, 0);
        if (focus > 0.01f) r.shadow(fieldX, fieldY, SEARCH_WIDTH, SEARCH_HEIGHT, SEARCH_HEIGHT / 2, 10, Color.multiplyAlpha(theme.accent, 0.1f * focus));
        r.rect(fieldX, fieldY, SEARCH_WIDTH, SEARCH_HEIGHT, SEARCH_HEIGHT / 2, Color.lerp(Theme.FIELD, 0x14FFFFFF, Math.max(over * 0.6f, focus)));
        r.outline(fieldX, fieldY, SEARCH_WIDTH, SEARCH_HEIGHT, SEARCH_HEIGHT / 2, 1, Color.lerp(0x00FFFFFF, Color.multiplyAlpha(theme.accent, 0.35f), focus));

        boolean busy = !committed.isEmpty() && result != null && result.loading() || !clean(query).equals(committed) && !clean(query).isEmpty();
        float iconX = fieldX + 17;
        float spinning = context.animate(busyShown, busy ? 1 : 0, 1.6f);
        if (spinning > 0.01f) {
            float start = context.time * 360;
            Icons.arc(r, iconX, centerY, 5.5f * (0.6f + 0.4f * spinning), start, start + 250 * spinning, 1.4f,
                Color.multiplyAlpha(Color.lerp(Theme.MUTED, theme.accent, 0.6f), spinning));
        }
        if (spinning < 0.99f) {
            r.icon(IconFont.SEARCH, iconX, centerY, 12 * (1 + focus * 0.06f) * (1 - spinning * 0.4f),
                Color.multiplyAlpha(Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(focus, over * 0.5f)), 1 - spinning));
        }

        float textX = fieldX + 31;
        float available = SEARCH_WIDTH - 31 - 30;
        r.pushClip(textX - 2, fieldY, available + 4, SEARCH_HEIGHT);
        float caret = textX;
        float filled = context.animate(searchFilled, query.isEmpty() ? 0 : 1, 1.6f);
        if (filled < 0.999f) {
            r.text(Theme.REGULAR, Lang.tr("Songs, artists, albums"), textX + focus * 2 + filled * 10, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE,
                Color.multiplyAlpha(Theme.MUTED, (1 - focus * 0.4f) * (1 - filled)));
        }
        if (!query.isEmpty()) {
            String shown = query;
            while (shown.length() > 1 && Theme.MEDIUM.width(shown, Theme.LABEL_SIZE) > available) shown = shown.substring(shown.offsetByCodePoints(0, 1));
            r.text(Theme.MEDIUM, shown, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY) - bump, Theme.LABEL_SIZE, Theme.TEXT);
            caret += Theme.MEDIUM.width(shown, Theme.LABEL_SIZE) + 1;
        }
        if (searchCaret.get() < 0) searchCaret.set(caret - fieldX);
        float caretX = fieldX + context.animate(searchCaret, caret - fieldX, 3);
        if (focus > 0.01f) {
            float blink = searchFocused ? (float) (0.5 + 0.5 * Math.cos(context.time * 7)) : 1;
            r.rect(caretX, centerY - 6 * focus, 1, 12 * focus, 0.5f, Color.multiplyAlpha(theme.accent, blink * focus));
        }
        r.popClip();

        float clearX = fieldX + SEARCH_WIDTH - 16;
        hoveredClear = !query.isEmpty() && hover && Math.hypot(context.mouseX - clearX, context.mouseY - centerY) <= 10;
        float clearIn = context.animate(clearHover, query.isEmpty() ? 0 : hoveredClear ? 2 : 1, 1.4f);
        if (clearIn > 0.01f) {
            float grow = Math.min(clearIn, 1);
            float lit = Math.max(0, clearIn - 1);
            r.circle(clearX, centerY, 8 * grow, Color.lerp(0x14FFFFFF, 0x2EFFFFFF, lit));
            Icons.cross(r, clearX, centerY, 5 * grow, 1.2f, Color.lerp(Theme.LABEL, Theme.TEXT, lit));
        } else if (!searchFocused) {
            String hint = "Ctrl F";
            float hintWidth = Theme.MEDIUM.width(hint, Theme.HINT_SIZE) + 10;
            float hintX = fieldX + SEARCH_WIDTH - 10 - hintWidth;
            r.rect(hintX, centerY - 8, hintWidth, 16, 5, Color.multiplyAlpha(Theme.KEY, 1 - focus));
            r.text(Theme.MEDIUM, hint, hintX + 5, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, centerY), Theme.HINT_SIZE, Color.multiplyAlpha(Theme.MUTED, 1 - focus));
        }
        r.pop();
    }

    private String chipName(int index) {
        if (page == BROWSE) return Lang.tr(ClassicMusicLibrary.CATEGORIES.get(index).name());
        int size = index == 0 ? library.favorites().size() : library.recent().size();
        return Lang.tr(LIBRARY_TABS[index]) + (size > 0 ? "  " + size : "");
    }

    private int chipCount() {
        return page == BROWSE ? ClassicMusicLibrary.CATEGORIES.size() : LIBRARY_TABS.length;
    }

    private float chipWidth(int index) {
        return Theme.MEDIUM.width(chipName(index), Theme.LABEL_SIZE) + (page == LIBRARY && index == 0 ? 40 : 26);
    }

    private float chipsWidth() {
        float total = 0;
        for (int i = 0; i < chipCount(); i++) total += chipWidth(i) + CHIP_GAP;
        return total - CHIP_GAP;
    }

    private void renderChips(GuiContext context, Renderer2D r, Theme theme, boolean hover) {
        float left = x + PAD;
        float top = y + CHIPS_Y;
        float overflow = Math.max(0, chipsWidth() - WIDTH);
        chipsScrollTarget = Math.clamp(chipsScrollTarget, 0, overflow);
        float offset = context.animate(chipsScroll, chipsScrollTarget, 1.2f);
        int selected = page == BROWSE ? committed.isEmpty() ? category : -1 : libraryTab;

        hoveredChip = -1;
        r.pushClip(left - 4, top - 6, WIDTH + 8, CHIP_HEIGHT + 12);
        float cx = left - offset;
        float selectedX = 0;
        float selectedWidth = 0;
        for (int i = 0; i < chipCount(); i++) {
            float w = chipWidth(i);
            if (i == selected) {
                selectedX = cx;
                selectedWidth = w;
            }
            cx += w + CHIP_GAP;
        }

        float shown = context.animate(chipShown, selected >= 0 ? 1 : 0, 1.1f);
        if (selected >= 0) {
            if (chipX.get() < -0.5f) {
                chipX.set(selectedX - left + offset);
                chipWidth.set(selectedWidth);
            }
            context.animate(chipX, selectedX - left + offset, 1.1f);
            context.animate(chipWidth, selectedWidth, 1.1f);
        }
        float highlightX = left - offset + chipX.get();
        float stretch = Math.abs(selectedX - highlightX) * 0.08f;

        cx = left - offset;
        for (int i = 0; i < chipCount(); i++) {
            float w = chipWidth(i);
            boolean over = hover && context.isHovered(Math.max(cx, left), top, Math.min(w, left + WIDTH - cx), CHIP_HEIGHT) && cx + w > left && cx < left + WIDTH;
            if (over) hoveredChip = i;
            float h = context.animate(chipHovers[i], over ? 1 : 0, 1.4f);
            r.rect(cx, top, w, CHIP_HEIGHT, CHIP_HEIGHT / 2, Color.lerp(Theme.FIELD, 0x1AFFFFFF, h));
            cx += w + CHIP_GAP;
        }
        if (shown > 0.01f && chipWidth.get() > 0) {
            float w = chipWidth.get() + stretch;
            r.shadow(highlightX, top + 3, w, CHIP_HEIGHT, CHIP_HEIGHT / 2, 10, Color.multiplyAlpha(theme.accent, 0.25f * shown));
            r.rect(highlightX - stretch / 2, top, w, CHIP_HEIGHT, CHIP_HEIGHT / 2, Color.multiplyAlpha(theme.accent, shown));
        }
        cx = left - offset;
        int onAccent = theme.onAccent();
        float centerY = top + CHIP_HEIGHT / 2;
        for (int i = 0; i < chipCount(); i++) {
            float w = chipWidth(i);
            float cover = Animation.clamp01(1 - Math.abs((cx + w / 2) - (highlightX + chipWidth.get() / 2)) / Math.max(w, 1)) * shown;
            int color = Color.lerp(Color.lerp(Theme.LABEL, Theme.TEXT, chipHovers[i].get()), onAccent, cover);
            float textX = cx + 13;
            if (page == LIBRARY) {
                if (i == 0) {
                    r.icon(IconFont.HEART_FILLED, cx + 19, centerY, 10, color);
                    textX = cx + 30;
                }
                String name = Lang.tr(LIBRARY_TABS[i]);
                r.text(Theme.MEDIUM, name, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, color);
                String size = chipName(i).substring(name.length());
                if (!size.isEmpty()) {
                    r.text(Theme.MEDIUM, size, textX + Theme.MEDIUM.width(name, Theme.LABEL_SIZE), Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY),
                        Theme.LABEL_SIZE, Color.multiplyAlpha(color, 0.55f));
                }
            } else {
                r.text(Theme.MEDIUM, chipName(i), textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, color);
            }
            cx += w + CHIP_GAP;
        }
        r.popClip();
        if (offset > 1) r.horizontalGradient(left - 4, top - 2, 28, CHIP_HEIGHT + 4, 0, 0xF0000000, 0x00000000);
        if (offset < overflow - 1) r.horizontalGradient(left + WIDTH - 24, top - 2, 28, CHIP_HEIGHT + 4, 0, 0x00000000, 0xF0000000);
    }

    private void renderList(GuiContext context, Renderer2D r, Theme theme, boolean hover) {
        float left = x + PAD;
        hoveredRow = -1;
        hoveredHeart = false;
        hoveredRetry = false;

        float headY = Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, y + LIST_Y + 6);
        r.text(Theme.MEDIUM, "#", left + 10, headY, Theme.HINT_SIZE, Theme.MUTED);
        r.text(Theme.MEDIUM, Lang.tr("TITLE"), left + 76, headY, Theme.HINT_SIZE, Theme.MUTED);
        r.text(Theme.MEDIUM, Lang.tr("ALBUM"), left + ALBUM_X, headY, Theme.HINT_SIZE, Theme.MUTED);
        r.icon(IconFont.FILL_CLOCK, left + WIDTH - 10, y + LIST_Y + 6, 10, Theme.MUTED);
        r.rect(left, y + LIST_Y + 15, WIDTH, 1, 0, 0x0FFFFFFF);

        float top = y + ROWS_Y;
        float bottom = y + ROWS_BOTTOM;
        int state = rows == null ? (result != null && result.failed() ? 1 : 2) : rows.isEmpty() ? 3 : 0;
        if (state != shownState[page]) {
            if (shownState[page] >= 0) stateFade[page].set(0);
            shownState[page] = state;
        }
        float fade = Animation.easeOutCubic(context.animate(stateFade[page], 1, 0.9f));
        if (state != 0) {
            r.pushAlpha(fade);
            r.push();
            r.translate(0, (1 - fade) * 8);
            if (state == 1) renderFailed(context, r, theme, hover, top, bottom);
            else if (state == 2) renderSkeleton(context, r, top, bottom);
            else renderEmpty(r, top, bottom);
            r.pop();
            r.popAlpha();
            return;
        }

        float content = rows.size() * ROW_HEIGHT;
        float overflow = Math.max(0, content - (bottom - top));
        scrollTarget = Math.clamp(scrollTarget, 0, overflow);
        float offset = context.animate(scroll, scrollTarget, 1.3f);
        float appear = listAppear.get();
        MediaSession.Track playing = MediaSession.get().systemTrack();

        r.pushClip(left - 6, top, WIDTH + 12, bottom - top);
        int first = Math.max(0, (int) (offset / ROW_HEIGHT));
        int last = Math.min(rows.size() - 1, (int) ((offset + bottom - top) / ROW_HEIGHT) + 1);
        for (int i = first; i <= last; i++) {
            Track track = rows.get(i);
            float rowY = top + i * ROW_HEIGHT - offset;
            float in = Animation.easeOutCubic(Animation.stagger(appear, Math.min(i - first, 12) * 0.035f, 0.45f));
            if (in <= 0.01f) continue;
            boolean over = hover && context.mouseY >= Math.max(rowY, top) && context.mouseY < Math.min(rowY + ROW_HEIGHT, bottom)
                && context.mouseX >= left - 6 && context.mouseX < left + WIDTH + 6;
            if (over) hoveredRow = i;
            renderRow(context, r, theme, track, i, left, rowY, in, over, matches(playing, track));
        }
        r.popClip();
        if (offset > 1) r.verticalGradient(left - 6, top, WIDTH + 12, 16, 0, 0xE6000000, 0x00000000);
        if (offset < overflow - 1) r.verticalGradient(left - 6, bottom - 16, WIDTH + 12, 16, 0, 0x00000000, 0xE6000000);

        if (overflow > 0) {
            float track = bottom - top;
            float thumb = Math.max(24, track * track / content);
            float thumbY = top + (track - thumb) * (offset / overflow);
            r.rect(left + WIDTH + 9, thumbY, 3, thumb, 1.5f, hoveredRow >= 0 ? 0x40FFFFFF : 0x1FFFFFFF);
        }
    }

    private void renderRow(GuiContext context, Renderer2D r, Theme theme, Track track, int index, float left, float rowY, float in,
                           boolean over, boolean isPlaying) {
        String key = track.key();
        float h = context.animate(rowHovers.computeIfAbsent(key, k -> new Animation(0)), over ? 1 : 0, 1.5f);
        float press = context.spring(rowPresses.computeIfAbsent(key, k -> new Spring(0)), 0, 600, 16);
        boolean pending = key.equals(pendingKey) && !isPlaying;
        float centerY = rowY + ROW_HEIGHT / 2;

        r.pushAlpha(in);
        r.push();
        r.translate((1 - in) * 18, 0);
        float s = 1 - press * 0.012f;
        r.translate(left + WIDTH / 2, centerY);
        r.scale(s, s);
        r.translate(-(left + WIDTH / 2), -centerY);

        float playingShown = context.animate(rowPlaying.computeIfAbsent(key, k -> new Animation(isPlaying ? 1 : 0)), isPlaying ? 1 : 0, 1.2f);
        int base = Color.multiplyAlpha(theme.accent, 0.08f * playingShown);
        r.rect(left - 6, rowY + 2, WIDTH + 12, ROW_HEIGHT - 4, 9, Color.lerp(base, 0x12FFFFFF, h));

        float numberX = left + 13;
        if (isPlaying) {
            boolean moving = MediaSession.get().systemTrack() != null && MediaSession.get().systemTrack().playing();
            for (int b = 0; b < 3; b++) {
                float wave = moving ? 0.35f + 0.65f * (float) Math.abs(Math.sin(context.time * (5 + b * 1.7) + b * 1.3)) : 0.3f;
                float barH = 12 * wave;
                r.rect(numberX - 5.5f + b * 4, centerY + 6 - barH, 3, barH, 1, theme.accent);
            }
        } else if (pending) {
            float start = context.time * 420;
            Icons.arc(r, numberX, centerY, 6, start, start + 240, 1.5f, theme.accent);
        } else {
            String number = Integer.toString(index + 1);
            if (h < 0.99f) {
                r.pushAlpha(1 - h);
                r.text(Theme.MEDIUM, number, numberX - Theme.MEDIUM.width(number, Theme.LABEL_SIZE) / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY),
                    Theme.LABEL_SIZE, Theme.MUTED);
                r.popAlpha();
            }
            if (h > 0.01f) r.icon(IconFont.PLAY, numberX + 1, centerY, 11 * (0.6f + 0.4f * h), Color.multiplyAlpha(Theme.TEXT, h));
        }

        float coverSize = 34;
        float coverX = left + 32;
        float coverY = centerY - coverSize / 2;
        Identifier cover = library.cover(track);
        if (cover != null) {
            r.texture(cover, coverX, coverY, coverSize, coverSize, 6, Color.WHITE);
        } else {
            r.rect(coverX, coverY, coverSize, coverSize, 6, 0x14FFFFFF);
            r.icon(IconFont.FILL_MUSIC, coverX + coverSize / 2, centerY, 12, Theme.MUTED);
        }
        r.outline(coverX, coverY, coverSize, coverSize, 6, 1, 0x0FFFFFFF);

        float textX = left + 76;
        float textWidth = ALBUM_X - 76 - 14;
        int titleColor = Color.lerp(Theme.TEXT, theme.accent, playingShown);
        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(track.title(), 12, textWidth), textX, Theme.textY(Theme.MEDIUM, 12, centerY - 7), 12, titleColor);
        String artist = track.artist().isEmpty() ? Lang.tr("Unknown artist") : track.artist();
        r.text(Theme.REGULAR, Theme.REGULAR.trim(artist, 10.5f, textWidth), textX, Theme.textY(Theme.REGULAR, 10.5f, centerY + 8), 10.5f,
            Color.lerp(Theme.MUTED, Theme.LABEL, 0.5f + h * 0.5f));

        float albumWidth = HEART_X - ALBUM_X - 16;
        if (!track.album().isEmpty()) {
            r.text(Theme.REGULAR, Theme.REGULAR.trim(track.album(), Theme.LABEL_SIZE, albumWidth), left + ALBUM_X, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY),
                Theme.LABEL_SIZE, Color.lerp(Theme.MUTED, Theme.LABEL, h));
        }

        float heartX = left + HEART_X;
        boolean overHeart = over && Math.hypot(context.mouseX - heartX, context.mouseY - centerY) <= 12;
        if (overHeart) hoveredHeart = true;
        boolean favorite = library.isFavorite(track);
        float heartHover = context.animate(heartHovers.computeIfAbsent(key, k -> new Animation(0)), overHeart ? 1 : 0, 1.6f);
        float pop = context.spring(heartPops.computeIfAbsent(key, k -> new Spring(0)), 0, 380, 11);
        float heartAlpha = favorite ? 1 : h * (0.55f + 0.45f * heartHover);
        if (heartAlpha > 0.01f) {
            float size = 13 * (1 + heartHover * 0.12f + pop * 0.12f);
            if (heartHover > 0.01f) r.circle(heartX, centerY, 13, Color.multiplyAlpha(0x14FFFFFF, heartHover));
            r.icon(favorite ? IconFont.HEART_FILLED : IconFont.HEART, heartX, centerY + 0.5f, size,
                Color.multiplyAlpha(favorite ? theme.accent : Color.lerp(Theme.LABEL, Theme.TEXT, heartHover), heartAlpha));
        }

        String duration = ClassicMusicPanel.time(track.durationMs());
        if (track.durationMs() > 0) {
            r.text(Theme.MEDIUM, duration, left + WIDTH - Theme.MEDIUM.width(duration, Theme.LABEL_SIZE), Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY),
                Theme.LABEL_SIZE, Theme.MUTED);
        }
        r.pop();
        r.popAlpha();

        if (over && !overHeart) context.tooltip(track.title(), Lang.tr(isPlaying ? "Playing now" : "Click to play") + (track.genre().isEmpty() ? "" : " · " + Lang.tr(track.genre())));
        else if (overHeart) context.tooltip(Lang.tr(favorite ? "Remove from favorites" : "Add to favorites"), Lang.tr("Favorites stay in your library"));
    }

    private void renderSkeleton(GuiContext context, Renderer2D r, float top, float bottom) {
        float left = x + PAD;
        int count = (int) ((bottom - top) / ROW_HEIGHT);
        for (int i = 0; i < count; i++) {
            float rowY = top + i * ROW_HEIGHT;
            float centerY = rowY + ROW_HEIGHT / 2;
            float pulse = 0.5f + 0.5f * (float) Math.sin(context.time * 4 - i * 0.6f);
            int color = Color.withAlpha(Color.WHITE, 0.035f + 0.045f * pulse);
            r.rect(left + 8, centerY - 4, 10, 8, 3, color);
            r.rect(left + 32, centerY - 17, 34, 34, 6, color);
            float seed = (float) ((Math.sin(i * 12.9898) * 43758.5453) % 1 + 1) % 1;
            r.rect(left + 76, centerY - 11, 120 + seed * 90, 9, 4, color);
            r.rect(left + 76, centerY + 4, 70 + seed * 50, 7, 3.5f, color);
            r.rect(left + ALBUM_X, centerY - 4, 80 + (1 - seed) * 60, 8, 4, color);
            r.rect(left + WIDTH - 28, centerY - 4, 28, 8, 4, color);
        }
    }

    private void renderEmpty(Renderer2D r, float top, float bottom) {
        float centerX = x + PAD + WIDTH / 2;
        float centerY = (top + bottom) / 2 - 10;
        String title;
        String text;
        if (page == LIBRARY && libraryTab == 0) {
            r.icon(IconFont.HEART, centerX, centerY - 22, 26, Theme.MUTED);
            title = "No favorites yet";
            text = "Tap the heart on any track to keep it here";
        } else if (page == LIBRARY) {
            r.icon(IconFont.FILL_CLOCK, centerX, centerY - 22, 26, Theme.MUTED);
            title = "Nothing played yet";
            text = "Tracks you play from the catalog show up here";
        } else {
            r.icon(IconFont.SEARCH, centerX, centerY - 22, 26, Theme.MUTED);
            title = "Nothing found";
            text = "Check the spelling or try another artist";
        }
        r.centeredText(Theme.BOLD, Lang.tr(title), centerX, Theme.textY(Theme.BOLD, 13, centerY + 10), 13, Theme.TEXT);
        r.centeredText(Theme.REGULAR, Lang.tr(text), centerX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY + 28), Theme.LABEL_SIZE, Theme.MUTED);
    }

    private void renderFailed(GuiContext context, Renderer2D r, Theme theme, boolean hover, float top, float bottom) {
        float centerX = x + PAD + WIDTH / 2;
        float centerY = (top + bottom) / 2 - 14;
        r.icon(IconFont.WIFI, centerX, centerY - 20, 24, Theme.MUTED);
        r.centeredText(Theme.BOLD, Lang.tr("Couldn't load the catalog"), centerX, Theme.textY(Theme.BOLD, 13, centerY + 10), 13, Theme.TEXT);
        r.centeredText(Theme.REGULAR, Lang.tr("Check the connection and try again"), centerX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY + 28), Theme.LABEL_SIZE, Theme.MUTED);
        float buttonWidth = 92;
        float buttonX = centerX - buttonWidth / 2;
        float buttonY = centerY + 44;
        hoveredRetry = hover && context.isHovered(buttonX, buttonY, buttonWidth, 28);
        float lit = context.animate(retryHover, hoveredRetry ? 1 : 0, 1.4f);
        float grow = 1 + lit * 0.04f;
        r.push();
        r.translate(centerX, buttonY + 14);
        r.scale(grow, grow);
        r.translate(-centerX, -(buttonY + 14));
        r.rect(buttonX, buttonY, buttonWidth, 28, 14, Color.lerp(Color.multiplyAlpha(theme.accent, 0.85f), theme.accent, lit));
        r.centeredText(Theme.MEDIUM, Lang.tr("Try again"), centerX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, buttonY + 14), Theme.LABEL_SIZE, theme.onAccent());
        r.pop();
    }

    private float miniButtonX(int index) {
        float right = x + PAD + WIDTH - 22;
        return switch (index) {
            case 0 -> right - 72;
            case 1 -> right - 36;
            default -> right;
        };
    }

    private void renderMini(GuiContext context, Renderer2D r, Theme theme, boolean hover) {
        float left = x + PAD;
        float top = y + MINI_Y;
        float centerY = top + MINI_HEIGHT / 2;
        MediaSession.Track track = MediaSession.get().systemTrack();
        Identifier cover = MediaSession.get().systemCover();

        hoveredMini = -1;
        if (hover) {
            for (int i = 0; i < 3; i++) {
                if (Math.hypot(context.mouseX - miniButtonX(i), context.mouseY - centerY) <= (i == 1 ? 16 : 13)) hoveredMini = i;
            }
            if (hoveredMini < 0 && context.isHovered(left, top, WIDTH, MINI_HEIGHT)) hoveredMini = 3;
        }
        float body = context.animate(miniHovers[3], hoveredMini == 3 ? 1 : 0, 1.3f);

        r.shadow(left, top + 6, WIDTH, MINI_HEIGHT, 14, 18, Color.withAlpha(Color.BLACK, 0.5f));
        r.rect(left, top, WIDTH, MINI_HEIGHT, 14, Color.lerp(0xE6141416, 0xE61C1C1F, body));
        r.outline(left, top, WIDTH, MINI_HEIGHT, 14, 1, Theme.CARD_BORDER);

        float coverSize = 38;
        float coverX = left + 9;
        r.texture(cover != null ? cover : Theme.texture("hud/cover"), coverX, centerY - coverSize / 2, coverSize, coverSize, 8, Color.WHITE);
        float textX = coverX + coverSize + 12;
        float textWidth = miniButtonX(0) - 24 - textX;
        String title = track == null ? Lang.tr("Nothing playing") : track.title();
        String artist = track == null ? Lang.tr("Pick a track to start") : track.artist().isEmpty() ? Lang.tr("Unknown artist") : track.artist();
        r.pushClip(textX - 2, top + 4, textWidth + 4, MINI_HEIGHT - 8);
        miniTitle.draw(r, Theme.MEDIUM, Theme.MEDIUM.trim(title, 12, textWidth), textX, Theme.textY(Theme.MEDIUM, 12, centerY - 7), 12, Theme.TEXT, 0, context.delta);
        miniArtist.draw(r, Theme.REGULAR, Theme.REGULAR.trim(artist, 10.5f, textWidth), textX, Theme.textY(Theme.REGULAR, 10.5f, centerY + 8), 10.5f, Theme.LABEL, 0, context.delta);
        r.popClip();

        boolean playing = track != null && track.playing();
        float play = context.animate(miniPlay, playing ? 1 : 0, 1.4f);
        float active = context.animate(miniActive, track == null ? 0 : 1, 1.1f);
        for (int i = 0; i < 3; i++) {
            float h = context.animate(miniHovers[i], hoveredMini == i ? 1 : 0, 1.4f);
            float press = context.spring(miniPresses[i], 0, 600, 14);
            float cx = miniButtonX(i);
            if (i == 1) {
                float radius = 15 * (1 + h * 0.06f - press * 0.1f);
                r.circle(cx, centerY, radius, Color.multiplyAlpha(theme.accent, 0.45f + 0.55f * active));
                if (play < 0.99f) r.icon(IconFont.PLAY, cx + 1, centerY, 11 * (1 - play * 0.3f), Color.multiplyAlpha(theme.onAccent(), 1 - play));
                if (play > 0.01f) r.icon(IconFont.PAUSE, cx, centerY, 11 * (0.7f + play * 0.3f), Color.multiplyAlpha(theme.onAccent(), play));
            } else {
                r.circle(cx, centerY, 12, Color.lerp(0x00FFFFFF, 0x1AFFFFFF, h));
                r.push();
                r.translate((i == 0 ? -1 : 1) * press * 3, 0);
                r.icon(i == 0 ? IconFont.PREVIOUS : IconFont.NEXT, cx, centerY, 11, Color.lerp(Theme.LABEL, Theme.TEXT, h));
                r.pop();
            }
        }

        long position = track == null ? -1 : track.position();
        long duration = track == null ? -1 : track.durationMs();
        if (duration > 0) {
            float target = Math.clamp(position / (float) duration, 0, 1);
            if (miniProgress.get() < 0 || Math.abs(miniProgress.get() - target) > 0.02f) miniProgress.set(target);
            float fraction = context.animate(miniProgress, target, 2);
            r.pushClip(left, top, WIDTH, MINI_HEIGHT);
            r.rect(left + 14, top + MINI_HEIGHT - 2, WIDTH - 28, 2, 1, Theme.TRACK);
            r.rect(left + 14, top + MINI_HEIGHT - 2, (WIDTH - 28) * fraction, 2, 1, theme.accent);
            r.popClip();
        }
        if (hoveredMini == 3) context.tooltip(Lang.tr("Now playing"), Lang.tr("Open the player"));
    }

    enum Click { NONE, HANDLED, OPEN_PLAYER }

    Click mouseClicked(GuiContext context, float mouseX, float mouseY) {
        searchFocused = page == BROWSE && hoveredSearch;
        if (hoveredClear) {
            query = "";
            commit();
            searchShake.kick(-8);
            searchFocused = true;
            return Click.HANDLED;
        }
        if (hoveredSearch) return Click.HANDLED;

        if (hoveredChip >= 0) {
            if (page == BROWSE) {
                category = hoveredChip;
                query = "";
                commit();
            } else {
                libraryTab = hoveredChip;
            }
            chipHovers[hoveredChip].set(1.6f);
            return Click.HANDLED;
        }
        if (hoveredRetry && result != null) {
            library.retry(result);
            return Click.HANDLED;
        }
        if (hoveredMini >= 0) {
            if (hoveredMini < 3) miniPresses[hoveredMini].kick(6);
            switch (hoveredMini) {
                case 0 -> MediaSession.get().previousSystem();
                case 1 -> MediaSession.get().toggleSystem();
                case 2 -> MediaSession.get().nextSystem();
                default -> {
                    return Click.OPEN_PLAYER;
                }
            }
            return Click.HANDLED;
        }
        if (rows != null && hoveredRow >= 0 && hoveredRow < rows.size()) {
            Track track = rows.get(hoveredRow);
            String key = track.key();
            if (hoveredHeart) {
                boolean now = library.toggleFavorite(track);
                heartPops.computeIfAbsent(key, k -> new Spring(0)).kick(now ? 14 : -6);
                if (now && context.theme.particles) {
                    float rowY = y + ROWS_Y + hoveredRow * ROW_HEIGHT - scroll.get() + ROW_HEIGHT / 2;
                    context.particles.burst(x + PAD + HEART_X, rowY, 9, Particles.Kind.HEART, context.theme.accent, 55);
                }
            } else {
                rowPresses.computeIfAbsent(key, k -> new Spring(0)).kick(8);
                if (!matches(MediaSession.get().systemTrack(), track)) {
                    pendingKey = key;
                    pendingTime = 0;
                    library.play(track);
                } else {
                    MediaSession.get().toggleSystem();
                }
            }
            return Click.HANDLED;
        }
        return Click.NONE;
    }

    boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        float left = x + PAD;
        if (mouseY >= y + CHIPS_Y - 4 && mouseY < y + CHIPS_Y + CHIP_HEIGHT + 4 && chipsWidth() > WIDTH) {
            chipsScrollTarget -= (float) amount * 40;
            return true;
        }
        if (mouseX >= left - 6 && mouseX < left + WIDTH + 14 && mouseY >= y + ROWS_Y && mouseY < y + ROWS_BOTTOM) {
            scrollTarget -= (float) amount * ROW_HEIGHT * 1.5f;
            return true;
        }
        return false;
    }

    boolean keyPressed(int key, boolean control) {
        if (page != BROWSE) return false;
        if (control && key == InputConstants.KEY_F) {
            focusSearch();
            return true;
        }
        if (!searchFocused && query.isEmpty()) return false;
        if (key == InputConstants.KEY_ESCAPE) {
            if (!query.isEmpty()) {
                query = "";
                commit();
            }
            searchFocused = false;
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            commit();
            searchFocused = false;
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (!query.isEmpty()) {
                query = control ? "" : query.substring(0, query.offsetByCodePoints(query.length(), -1));
                sinceTyped = 0;
                searchShake.kick(-3);
            }
            return true;
        }
        return searchFocused;
    }

    boolean charTyped(int codepoint) {
        if (page != BROWSE) return false;
        if (!searchFocused && Character.isWhitespace(codepoint)) return false;
        searchFocused = true;
        if (query.codePointCount(0, query.length()) < MAX_QUERY) {
            query += Character.toString(codepoint);
            sinceTyped = 0;
            searchTyped.kick(10);
        }
        return true;
    }

    void focusSearch() {
        searchFocused = true;
        searchShake.kick(6);
    }

    boolean capturesKeys() {
        return page == BROWSE && (searchFocused || !query.isEmpty());
    }

    private void commit() {
        committed = clean(query);
        sinceTyped = DEBOUNCE;
    }

    private static String clean(String text) {
        return text.trim().replaceAll("\\s+", " ");
    }

    static boolean matches(MediaSession.@Nullable Track playing, Track track) {
        if (playing == null) return false;
        String title = normalize(playing.title());
        String wanted = normalize(track.title());
        if (title.isEmpty() || wanted.isEmpty()) return false;
        if (!title.contains(wanted) && !wanted.contains(title)) return false;
        String artist = normalize(playing.artist());
        String wantedArtist = normalize(track.artist());
        return artist.isEmpty() || wantedArtist.isEmpty() || artist.contains(wantedArtist) || wantedArtist.contains(artist)
            || title.contains(wantedArtist);
    }

    private static String normalize(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        lower = lower.replaceAll("[(\\[][^)\\]]*[)\\]]", " ");
        return lower.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
