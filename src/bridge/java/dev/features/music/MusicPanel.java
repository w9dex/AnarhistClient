package dev.features.music;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Particles;
import dev.ui.kit.Spring;
import dev.ui.kit.TextField;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import com.mojang.blaze3d.platform.InputConstants;
import dev.core.config.Profile;
import dev.lib.Color;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.features.music.MusicPlayer.Station;
import dev.features.music.source.SoundCloud;
import dev.features.music.source.YandexMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

public final class MusicPanel {
    static final float SIDEBAR = 63;
    static final float MAIN = 665;
    public static final float WIDTH = SIDEBAR + MAIN;
    public static final float HEIGHT = 491;
    private static final float RADIUS = 15;
    private static final float[] ICON_TABS = { 170, 216, 262 };
    private static final float ICON_MODULES = 326;
    private static final float AVATAR_Y = 459;
    private static final String[][] TAB_TIPS = {
        { "Stations", "What to play, and where it comes from" },
        { "Up next", "The tracks lined up after this one" },
        { "Search", "Any artist on Yandex and SoundCloud" },
    };

    private static final float COVER_X = 24;
    private static final float COVER_Y = 84;
    private static final float COVER = 300;
    private static final float COVER_RADIUS = 14;
    private static final float STRIP_Y = COVER_Y + COVER + 14;
    private static final float STRIP_HEIGHT = 32;
    private static final float SEEK_INSET = 18;
    private static final float SEEK_Y = COVER_Y + COVER - 20;
    private static final float CONTROLS_X = COVER_X + COVER / 2 + 4;
    private static final float VOLUME_WIDTH = 50;
    private static final float VOLUME_X = COVER_X + COVER - 16 - VOLUME_WIDTH;

    private static final float LIST_X = COVER_X + COVER + 20;
    private static final float LIST_WIDTH = MAIN - LIST_X - 24;
    private static final float LIST_TOP = 84;
    private static final float LIST_BOTTOM = HEIGHT - 24;
    private static final float ROW = 48;
    private static final float ROW_BOX = 42;
    private static final float NEXT_Y = STRIP_Y;

    private static final float PILL_Y = 25;
    private static final float PILL_HEIGHT = 32;

    private static final Identifier PLACEHOLDER = Theme.texture("hud/cover");
    private static final Station[] STATIONS = { Station.FOR_YOU, Station.WAVE, Station.MIX, Station.DISCOVER, Station.SOUNDCLOUD, Station.FAVORITES };
    private static final int GREEN = 0xFF4ADE80;

    public static final int NONE = 0;
    static final int HANDLED = 1;
    public static final int BACK = 2;
    public static final int DRAG = 3;

    static final int STATIONS_TAB = 0;
    static final int QUEUE_TAB = 1;
    static final int SEARCH_TAB = 2;
    private static final long SEARCH_DELAY_MS = 450;
    private static final float FIELD_HEIGHT = 36;

    private static final int H_NONE = -1;
    private static final int H_PREV = 0;
    private static final int H_PLAY = 1;
    private static final int H_NEXT = 2;
    private static final int H_HEART = 3;
    private static final int H_MODULES = 4;
    private static final int H_PROGRESS = 5;
    private static final int H_VOLUME = 6;
    private static final int H_YANDEX = 7;
    private static final int H_SOUNDCLOUD = 8;
    private static final int H_STATION = 9;
    private static final int H_ROW = 10;
    private static final int H_LOGIN_OPEN = 11;
    private static final int H_LOGIN_CANCEL = 12;
    private static final int H_LOGIN_CODE = 13;
    private static final int H_STEP = 16;
    private static final int H_SETUP_PRIMARY = 19;
    private static final int H_SETUP_CLOSE = 20;
    private static final int H_FIELD = 21;
    private static final int H_REFRESH = 22;
    private static final int H_UP_NEXT = 23;
    private static final int H_TAB = 24;
    private static final int H_RESULT = 27;
    private static final int H_SYSTEM_VOLUME = 28;
    private static final int H_COVER = 29;
    private static final int H_LYRIC = 30;
    private static final int H_COUNT = 31;
    private static final float SYSTEM_Y = STRIP_Y + STRIP_HEIGHT + 10;
    private static final float SYSTEM_HEIGHT = 28;

    private enum Setup { NONE, SOUNDCLOUD }

    private static final class Row {
        final Animation hover = new Animation(0);
        final Animation active = new Animation(0);
        final Animation play = new Animation(0);
        final Spring pop = new Spring(0);
        final TextSwap sub = new TextSwap();
    }

    private final BiConsumer<String, Boolean> notifier;
    private final Animation[] hovers = new Animation[H_COUNT];
    private final Spring[] presses = new Spring[H_COUNT];
    private final Row[] stationRows = new Row[STATIONS.length];
    private final float[] eqHeard = new float[AudioMeter.BANDS];
    private final float[] eqShown = new float[AudioMeter.BANDS];
    private float eqKick;
    private final Map<String, Row> trackRows = new HashMap<>();
    private final Animation[] pages = { new Animation(1), new Animation(0), new Animation(0) };
    private final TextField searchField = new TextField("Artist or track", 80, c -> c >= 32);
    private final Animation searchScroll = new Animation(0);
    private final Animation searchAppear = new Animation(0);
    private float searchScrollTarget;
    private String searchTyped = "";
    private long searchTypedAt;
    private int searchVersion = -1;
    private final Animation setupShown = new Animation(0);
    private final Animation refreshSpin = new Animation(0);
    private float refreshAngle;
    private final TextField clientId = new TextField("Client ID", 64, c -> c > 32 && c < 127);
    private final TextField clientSecret = new TextField("Client Secret", 96, c -> c > 32 && c < 127);
    private Setup setup = Setup.NONE;
    private Setup shownSetup = Setup.NONE;
    private final Animation playing = new Animation(0);
    private final Animation progress = new Animation(0);
    private final Animation progressHover = new Animation(0);
    private final Animation volumeHover = new Animation(0);
    private final Animation volumeShown = new Animation(-1);
    private final Animation heartOn = new Animation(0);
    private final Animation heartShown = new Animation(0);
    private final Spring heartPop = new Spring(0);
    private final Spring coverPop = new Spring(0);
    private final Spring titleSwap = new Spring(1);
    private final Spring iconBounce = new Spring(0);
    private final Spring blob = new Spring(ICON_TABS[0]);
    private final Animation controlsActive = new Animation(0);
    private final Animation loginShown = new Animation(0);
    private final Animation queueScroll = new Animation(0);
    private final Animation queueAppear = new Animation(0);
    private final Animation errorShown = new Animation(0);
    private final TextSwap subtitle = new TextSwap();
    private final TextSwap times = new TextSwap();
    private final TextSwap nextLine = new TextSwap();
    private float queueScrollTarget;
    private int queueVersion = -1;
    private int coverVersion = Integer.MIN_VALUE;
    private String lastTitle = "";
    private String lastError = "";
    private float marquee;
    private float zoom;
    private float x;
    private float y;
    private int tab = STATIONS_TAB;
    private int lastTab = STATIONS_TAB;
    private int hovered = H_NONE;
    private int hoveredIndex = -1;
    private boolean draggingVolume;
    private boolean draggingSystem;
    private final Animation systemShown = new Animation(0);
    private final Animation systemLevel = new Animation(-1);
    private final ClassicMusicPanel classic = new ClassicMusicPanel();
    private static final float LOOK_WIDTH = 190;
    private static final float LOOK_HEIGHT = 30;
    private static final float LOOK_GAP = 8;
    private static final String[][] LOOKS = {
        { "Classic", "Follows what plays on Windows and opens the catalog" },
        { "Own player", "Stations from Yandex and SoundCloud, played here" },
    };
    private final Spring lookSlide = new Spring(0);
    private final Animation[] lookHovers = { new Animation(0), new Animation(0) };
    private final Animation lookSwap = new Animation(1);
    private int lookHovered = -1;
    private final LyricsView lyrics = new LyricsView();
    private final Animation lyricsShown = new Animation(0);
    private final Animation lyricsTag = new Animation(0);
    private boolean lyricsOpen;

    private static boolean useClassic() {
        try {
            return dev.boot.Ruhtles.MODULES.get(dev.features.visuals.screen.ClickGui.class).musicLook.is("Old");
        } catch (RuntimeException e) {
            return false;
        }
    }
    private long logoutArmed;
    private int logoutService = -1;

    public MusicPanel(BiConsumer<String, Boolean> notifier) {
        this.notifier = notifier;
        for (int i = 0; i < H_COUNT; i++) {
            hovers[i] = new Animation(0);
            presses[i] = new Spring(0);
        }
        for (int i = 0; i < STATIONS.length; i++) stationRows[i] = new Row();
    }

    public float x() {
        if (useClassic()) return classic.x();
        return x;
    }

    public float y() {
        if (useClassic()) return classic.y();
        return y;
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + HEIGHT;
    }

    public void popIcon() {
        classic.popIcon();
        iconBounce.set(0);
        iconBounce.kick(10);
    }

    public void selectTab(int page) {
        if (useClassic()) {
            classic.selectTab(page);
            return;
        }
        showTab(page == 2 ? QUEUE_TAB : page == 1 ? SEARCH_TAB : STATIONS_TAB);
    }

    private void showTab(int next) {
        searchField.focused = next == SEARCH_TAB;
        lyricsOpen = false;
        if (next == tab) {
            iconBounce.kick(6);
            return;
        }
        lastTab = tab;
        tab = next;
        iconBounce.set(0);
        iconBounce.kick(10);
        presses[H_TAB + next].kick(6);
        queueAppear.set(0);
    }

    static String time(long ms) {
        if (ms < 0) return "--:--";
        long seconds = ms / 1000;
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private boolean loginOpen() {
        return MusicLogin.yandexCode() != null || MusicLogin.yandexBusy();
    }

    private boolean blocked() {
        return loginOpen() || setup != Setup.NONE;
    }

    private boolean hit(boolean over, int id) {
        if (over) hovered = id;
        return over;
    }

    public void render(GuiContext context, float x, float y, float appear, float fade) {
        this.x = x;
        this.y = y;
        Renderer2D r = context.renderer;
        renderLookSwitch(context, r, appear);
        float swap = Animation.easeOutCubic(context.animate(lookSwap, 1, 1.2f));
        r.pushAlpha(0.3f + 0.7f * swap);
        r.push();
        r.translate(0, (1 - swap) * 10);
        if (useClassic()) {
            classic.render(context, x, y, appear, fade);
            renderClassicAccounts(context, appear);
        } else {
            renderOwn(context, appear, fade);
        }
        r.pop();
        r.popAlpha();
    }

    private void renderLookSwitch(GuiContext context, Renderer2D r, float appear) {
        Theme theme = context.theme;
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.5f));
        lookHovered = -1;
        if (in <= 0.01f) return;
        float top = y - LOOK_GAP - LOOK_HEIGHT + (1 - in) * 6;
        float half = LOOK_WIDTH / 2;
        int active = useClassic() ? 0 : 1;
        float slide = context.spring(lookSlide, active, 320, 24);
        r.pushAlpha(in);
        if (theme.glass) r.blur(x, top, LOOK_WIDTH, LOOK_HEIGHT, LOOK_HEIGHT / 2, Theme.GLASS_BLUR);
        r.rect(x, top, LOOK_WIDTH, LOOK_HEIGHT, LOOK_HEIGHT / 2, theme.glass ? Theme.GLASS : 0xFF0B0B0D);
        r.outline(x, top, LOOK_WIDTH, LOOK_HEIGHT, LOOK_HEIGHT / 2, 1, 0x14FFFFFF);
        r.rect(x + 3 + slide * half, top + 3, half - 6, LOOK_HEIGHT - 6, (LOOK_HEIGHT - 6) / 2, 0x1FFFFFFF);
        for (int i = 0; i < 2; i++) {
            float segmentX = x + i * half;
            boolean over = context.hoverAllowed && context.isHovered(segmentX, top, half, LOOK_HEIGHT);
            if (over) lookHovered = i;
            float h = context.animate(lookHovers[i], over ? 1 : 0, 1.3f);
            float selected = Animation.clamp01(1 - Math.abs(slide - i));
            int ink = Color.lerp(Color.lerp(Theme.MUTED, Theme.LABEL, h), Theme.TEXT, selected);
            r.centeredText(Theme.MEDIUM, Lang.tr(LOOKS[i][0]), segmentX + half / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, top + LOOK_HEIGHT / 2),
                Theme.LABEL_SIZE, ink);
        }
        r.popAlpha();
        if (lookHovered >= 0) context.tooltip(Lang.tr(LOOKS[lookHovered][0]), Lang.tr(LOOKS[lookHovered][1]));
    }

    private void switchLook(int look) {
        if ((look == 0) == useClassic()) return;
        dev.boot.Ruhtles.MODULES.get(dev.features.visuals.screen.ClickGui.class).musicLook.set(look == 0 ? "Old" : "New");
        lookSwap.set(0);
    }

    private void renderOwn(GuiContext context, float appear, float fade) {
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        MediaSession.Track track = MediaSession.get().track();
        Identifier cover = MediaSession.get().cover();
        MusicPlayer player = MusicPlayer.get();

        int version = track == null ? Integer.MIN_VALUE + 1 : track.coverVersion();
        if (version != coverVersion) {
            if (coverVersion != Integer.MIN_VALUE && track != null) {
                coverPop.kick(5);
                if (theme.particles) context.particles.burst(x + SIDEBAR + COVER_X + COVER / 2, y + COVER_Y + COVER / 2, 10, Particles.Kind.SPARKLE, theme.accent, 60);
            }
            coverVersion = version;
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
        if (!context.hoverAllowed) hovered = H_NONE;
        int lastHovered = hovered;
        hovered = H_NONE;
        hoveredIndex = -1;
        if (draggingVolume) setVolumeFromMouse(context.mouseX);
        if (draggingSystem) setSystemFromMouse(context.mouseX);
        MusicImport.yandexIfStale();
        String imported = MusicImport.takeResult();
        if (imported != null) notifier.accept(imported, MusicImport.failed());

        r.outerShadow(x, y, WIDTH, HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Theme.GLASS_SHADOW);
        if (theme.glass && fade > 0.02f) r.blur(x, y, SIDEBAR + RADIUS, HEIGHT, RADIUS, Theme.GLASS_BLUR * fade);

        float mainX = x + SIDEBAR;
        r.rect(mainX - 1, y, MAIN + 1, HEIGHT, 0, RADIUS, RADIUS, 0, Color.BLACK);
        r.pushClip(mainX, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0);
        renderAmbient(r, cover, appear, fade);
        boolean hover = context.hoverAllowed && !blocked();
        renderHeader(context, r, theme, track, player, appear, hover);
        renderCover(context, r, theme, track, cover, play, appear, hover);
        renderStrip(context, r, theme, track, play, appear, hover);
        renderSystemVolume(context, r, theme, appear, hover);

        updateEqualizer(context, player);
        float lyricsIn = Animation.easeInOutCubic(context.animate(lyricsShown, lyricsOpen ? 1 : 0, 0.9f));
        int direction = Integer.compare(tab, lastTab);
        for (int i = 0; i < pages.length; i++) context.animate(pages[i], i == tab ? 1 : 0, 0.9f);
        if (lyricsIn < 0.999f) {
            float ease = Animation.easeOutCubic(pages[tab].get());
            float pageAppear = Math.min(appear, 0.3f + 0.7f * pages[tab].get());
            boolean pageHover = hover && !lyricsOpen;
            r.pushAlpha(ease * (1 - lyricsIn));
            r.push();
            r.translate(-lyricsIn * 18, (1 - ease) * 26 * direction);
            if (tab == STATIONS_TAB) {
                renderStations(context, r, theme, player, play, pageAppear, pageHover);
                renderUpNext(context, r, theme, player, pageAppear, pageHover);
            } else if (tab == QUEUE_TAB) {
                renderQueue(context, r, theme, player, pageAppear, pageHover);
            } else {
                renderSearch(context, r, theme, player, pageAppear, pageHover);
            }
            r.pop();
            r.popAlpha();
        }
        if (lyricsIn > 0.001f) renderLyrics(context, r, theme, track, lyricsIn, Math.min(appear, lyricsIn), hover && lyricsOpen);

        renderSetup(context, r, theme, context.hoverAllowed && !loginOpen());
        renderLogin(context, r, theme, context.hoverAllowed);
        r.popClip();

        int sidebar = theme.glass ? Theme.GLASS : 0xFF0B0B0D;
        r.rect(x, y, SIDEBAR, HEIGHT, RADIUS, 0, 0, RADIUS, sidebar);
        renderSidebar(context, r, appear);
        if (hovered != lastHovered && hovered >= 0 && hovered < presses.length) presses[hovered].kick(0.5f);
    }

    private void renderAmbient(Renderer2D r, @Nullable Identifier cover, float appear, float fade) {
        float mainX = x + SIDEBAR;
        float ambient = Animation.easeOutCubic(Animation.stagger(appear, 0, 0.8f));
        if (ambient <= 0.01f) return;
        if (cover == null) cover = PLACEHOLDER;
        float areaX = mainX - RADIUS;
        float areaWidth = MAIN + RADIUS;
        float drift = 1.15f + 0.04f * (float) Math.sin(zoom * 0.35f);
        float halfV = HEIGHT / areaWidth / 2 / drift;
        float halfU = 0.5f / drift;
        r.pushAlpha(0.65f * ambient);
        r.texture(cover, areaX, y, areaWidth, HEIGHT, 0.5f - halfU, 0.5f - halfV, 0.5f + halfU, 0.5f + halfV, RADIUS, Color.WHITE, true);
        r.popAlpha();
        if (fade > 0.02f) r.blur(areaX, y, areaWidth, HEIGHT, RADIUS, 6 * fade);
        r.verticalGradient(areaX, y, areaWidth, HEIGHT, RADIUS, Color.withAlpha(Color.BLACK, 0.5f), Color.withAlpha(Color.BLACK, 0.9f));
    }

    private void renderSidebar(GuiContext context, Renderer2D r, float appear) {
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
        for (int i = 0; i < ICON_TABS.length; i++) {
            int id = H_TAB + i;
            float iconY = y + ICON_TABS[i];
            hit(context.hoverAllowed && !blocked() && Math.hypot(context.mouseX - centerX, context.mouseY - iconY) <= 19, id);
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.12f + i * 0.05f, 0.5f));
            float hover = context.animate(hovers[id], hovered == id ? 1 : 0, 1.3f);
            float press = context.spring(presses[id], 0, 600, 14);
            float selectedTab = Animation.clamp01(1 - Math.abs(blobY - ICON_TABS[i]) / 46);
            float tilt = i == tab ? bounce : 0;
            float size = 13 * in * (1 + hover * 0.1f - press * 0.08f + tilt * 0.05f);
            if (size < 0.01f) continue;
            int color = Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.58f * Math.max(selectedTab, hover * 0.8f)));
            r.push();
            r.rotate(tilt * 2.5f, centerX, iconY);
            r.icon(i == STATIONS_TAB ? IconFont.FILL_MUSIC : i == QUEUE_TAB ? IconFont.FILL_LIBRARY : IconFont.FILL_SEARCH, centerX, iconY, size, color);
            r.pop();
            if (hovered == id) context.tooltip(Lang.tr(TAB_TIPS[i][0]), Lang.tr(TAB_TIPS[i][1]));
        }
        float lineIn = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        r.rect(centerX - 10 * lineIn, y + (ICON_TABS[ICON_TABS.length - 1] + ICON_MODULES) / 2, 20 * lineIn, 1, 0.5f, 0x14FFFFFF);

        hit(context.hoverAllowed && Math.hypot(context.mouseX - centerX, context.mouseY - (y + ICON_MODULES)) <= 19, H_MODULES);
        float hover = context.animate(hovers[H_MODULES], hovered == H_MODULES ? 1 : 0, 1.3f);
        float press = context.spring(presses[H_MODULES], 0, 600, 14);
        float modulesIn = Animation.easeOutBack(Animation.stagger(appear, 0.18f, 0.5f));
        float size = 13 * modulesIn * (1 + hover * 0.1f - press * 0.08f);
        if (size > 0.01f) Icons.grid(r, centerX, y + ICON_MODULES, size * 0.85f, Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.45f * hover)));
        if (hovered == H_MODULES) context.tooltip(Lang.tr("Modules"), Lang.tr("Back to the menu, or swipe right outside the window"));

        float avatarIn = Animation.easeOutBack(Animation.stagger(appear, 0.3f, 0.6f));
        float radius = 16 * avatarIn;
        if (radius > 0.1f) {
            r.texture(Profile.get().avatar(), centerX - radius, y + AVATAR_Y - radius, radius * 2, radius * 2, radius, Color.WHITE);
            r.circleOutline(centerX, y + AVATAR_Y, radius, 1, 0x1FFFFFFF);
        }
    }

    private void renderHeader(GuiContext context, Renderer2D r, Theme theme, MediaSession.@Nullable Track track, MusicPlayer player, float appear, boolean hover) {
        float headerIn = Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f));
        r.pushAlpha(headerIn);
        r.push();
        r.translate(0, (1 - headerIn) * -8);
        float textX = x + SIDEBAR + 24;
        r.text(Theme.BOLD, Lang.tr(tab == STATIONS_TAB ? "Music" : tab == QUEUE_TAB ? "Up next" : "Search"), textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, y + 39.4f), Theme.TITLE_SIZE, Theme.TEXT);
        String sub;
        if (MusicImport.busy()) {
            sub = Lang.format("Importing likes · %d", MusicImport.progress());
        } else if (tab == SEARCH_TAB) {
            MusicSearch search = MusicSearch.get();
            String where = YandexMusic.get().available() ? Lang.tr("Yandex and SoundCloud") : "SoundCloud";
            if (search.busy()) sub = Lang.format("Searching · %s", where);
            else if (!search.query().isEmpty()) sub = Lang.format("%s · found: %d", search.query(), search.results().size());
            else sub = where;
        } else if (tab == QUEUE_TAB) {
            int count = player.upcoming().size();
            sub = count == 0 ? Lang.tr("Nothing lined up yet") : Lang.format("%s · tracks: %d", Lang.tr(player.station().title), count);
        } else if (player.active()) {
            String state = player.loading() ? Lang.tr("loading") : player.playing() ? Lang.tr("playing") : Lang.tr("paused");
            sub = Lang.tr(player.station().title) + " · " + state;
        } else if (track != null) {
            sub = Lang.format(track.playing() ? "%s · playing" : "%s · paused", Lang.tr("System player"));
        } else {
            sub = Lang.tr("Pick a station to start");
        }
        subtitle.draw(r, Theme.REGULAR, sub, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, y + 55.5f), Theme.SUBTITLE_SIZE, Theme.MUTED, 0, context.delta);

        accountPills(context, r, theme, x + SIDEBAR + MAIN - 24, hover);
        r.pop();
        r.popAlpha();
    }

    private void accountPills(GuiContext context, Renderer2D r, Theme theme, float right, boolean hover) {
        MusicAccounts accounts = MusicAccounts.get();
        MusicTaste taste = MusicTaste.get();
        String scName = accounts.soundcloud() ? "SoundCloud · " + accounts.soundcloudUser : "SoundCloud";
        float scWidth = pill(context, r, theme, right, scName, accounts.soundcloud(), MusicLogin.soundcloudWaiting(), H_SOUNDCLOUD, hover, 1);
        String yaName = accounts.yandex() ? Lang.tr("Yandex") + (taste.yandexLikes.isEmpty() ? "" : " · " + taste.yandexLikes.size()) : Lang.tr("Yandex");
        float yaWidth = pill(context, r, theme, right - scWidth - 8, yaName, accounts.yandex(), MusicLogin.yandexBusy() || MusicImport.busy(), H_YANDEX, hover, 0);
        if (accounts.yandex()) refreshButton(context, r, theme, right - scWidth - yaWidth - 16 - PILL_HEIGHT / 2, hover);
    }

    private void refreshButton(GuiContext context, Renderer2D r, Theme theme, float centerX, boolean hover) {
        float centerY = y + PILL_Y + PILL_HEIGHT / 2;
        float radius = PILL_HEIGHT / 2;
        hit(hover && Math.hypot(context.mouseX - centerX, context.mouseY - centerY) <= radius, H_REFRESH);
        float h = context.animate(hovers[H_REFRESH], hovered == H_REFRESH ? 1 : 0, 1.3f);
        float press = context.spring(presses[H_REFRESH], 0, 420, 13);
        boolean busy = MusicImport.busy();
        float spin = context.animate(refreshSpin, busy ? 1 : 0, 1.2f);
        refreshAngle += context.delta * 360 * (spin + h * 0.15f);
        if (!busy && spin < 0.05f) refreshAngle += (Math.round(refreshAngle / 360) * 360 - refreshAngle) * Math.min(1, context.delta * 8);
        r.circle(centerX, centerY, radius * (1 - press * 0.06f), Color.lerp(Theme.FIELD, 0x12FFFFFF, h * 0.6f));
        if (h > 0.01f) r.circle(centerX, centerY, 9 + 2 * h, Color.multiplyAlpha(theme.accent, 0.12f * h));
        r.push();
        r.rotate(refreshAngle, centerX, centerY);
        r.icon(IconFont.LUM_REFRESH, centerX, centerY, 12, Color.lerp(Color.lerp(Theme.MUTED, Theme.TEXT, h), theme.accent, spin));
        r.pop();
        if (hovered == H_REFRESH) {
            long last = MusicTaste.get().yandexImported;
            String when = last <= 0 ? Lang.tr("never yet") : ago(System.currentTimeMillis() - last);
            context.tooltip(Lang.tr(busy ? "Updating the likes" : "Update the likes"), Lang.format("Yandex Music · last time %s", when));
        }
    }

    private static String ago(long ms) {
        long minutes = ms / 60_000;
        if (minutes < 1) return Lang.tr("just now");
        if (minutes < 60) return Lang.format("%d min ago", minutes);
        long hours = minutes / 60;
        if (hours < 24) return Lang.format("%d h ago", hours);
        return Lang.format("%d d ago", hours / 24);
    }

    private float pill(GuiContext context, Renderer2D r, Theme theme, float right, String name, boolean connected, boolean busy, int id,
                       boolean hover, int service) {
        name = Theme.REGULAR.trim(name, Theme.LABEL_SIZE, 120);
        float width = Theme.REGULAR.width(name, Theme.LABEL_SIZE) + 40;
        float left = right - width;
        float top = y + PILL_Y;
        float centerY = top + PILL_HEIGHT / 2;
        hit(hover && context.isHovered(left, top, width, PILL_HEIGHT), id);
        float h = context.animate(hovers[id], hovered == id ? 1 : 0, 1.3f);
        float press = context.spring(presses[id], 0, 600, 14);
        float s = 1 - press * 0.04f;
        float cx = left + width / 2;
        r.push();
        r.translate(cx, centerY);
        r.scale(s, s);
        r.translate(-cx, -centerY);
        r.rect(left, top, width, PILL_HEIGHT, PILL_HEIGHT / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, h * 0.6f));
        if (h > 0.01f) r.outline(left, top, width, PILL_HEIGHT, PILL_HEIGHT / 2, 1, Color.multiplyAlpha(theme.accent, 0.3f * h));
        float dotX = left + 17;
        if (busy) {
            float start = context.time * 400;
            Icons.arc(r, dotX, centerY, 4, start, start + 250, 1.4f, theme.accent);
        } else {
            r.circle(dotX, centerY, 3, connected ? GREEN : Color.lerp(0x59FFFFFF, Theme.TEXT, h * 0.5f));
        }
        r.text(Theme.REGULAR, name, left + 28, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE,
            Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(h, connected ? 0.6f : 0)));
        r.pop();
        if (hovered == id) {
            boolean armed = logoutService == service && System.currentTimeMillis() - logoutArmed < 3000;
            if (connected) context.tooltip(Lang.tr(armed ? "Click again to log out" : "Connected"), Lang.tr(armed ? "The login is forgotten on this computer" : "Click to log out"));
            else if (service == 1) context.tooltip(Lang.tr("SoundCloud works without a login"), Lang.tr("Click to see how to log in with your own app"));
            else context.tooltip(Lang.tr("Log in"), Lang.tr("Shows a code for ya.ru/device, your likes come along"));
        }
        return width;
    }

    private void renderCover(GuiContext context, Renderer2D r, Theme theme, MediaSession.@Nullable Track track, @Nullable Identifier cover, float play,
                             float appear, boolean hover) {
        float in = Animation.easeOutBack(Animation.stagger(appear, 0.1f, 0.6f));
        float alpha = Animation.clamp01(Animation.stagger(appear, 0.1f, 0.4f) * 1.5f);
        float pop = context.spring(coverPop, 0, 300, 12);
        float coverX = x + SIDEBAR + COVER_X;
        float coverY = y + COVER_Y;
        float cx = coverX + COVER / 2;
        float cy = coverY + COVER / 2;
        float s = (0.94f + 0.06f * in) * (1 + pop * 0.015f);
        r.push();
        r.translate(cx, cy);
        r.scale(s, s);
        r.translate(-cx, -cy);
        r.pushAlpha(alpha);
        r.shadow(coverX + 8, coverY + 16, COVER - 16, COVER - 8, COVER_RADIUS, 34, Color.withAlpha(Color.BLACK, 0.6f));
        float breathe = 1.03f + 0.02f * (float) Math.sin(zoom * 0.6f) * play;
        float half = 0.5f / breathe;
        r.texture(cover != null ? cover : PLACEHOLDER, coverX, coverY, COVER, COVER, 0.5f - half, 0.5f - half, 0.5f + half, 0.5f + half, COVER_RADIUS, Color.WHITE, true);
        r.verticalGradient(coverX, coverY, COVER, 40, COVER_RADIUS, 0x66000000, 0x00000000);
        r.verticalGradient(coverX, coverY + COVER - 130, COVER, 130, COVER_RADIUS, 0x00000000, 0xE6000000);
        r.outline(coverX, coverY, COVER, COVER, COVER_RADIUS, 1, Theme.CARD_BORDER);
        if (MusicPlayer.get().loading()) {
            r.circle(cx, cy - 20, 22, 0x99000000);
            float start = context.time * 360;
            Icons.arc(r, cx, cy - 20, 12, start, start + 260, 2, Color.WHITE);
        }
        renderLyricsTag(context, r, theme, track, coverX, coverY, hover);

        float textX = coverX + SEEK_INSET;
        float textWidth = COVER - SEEK_INSET * 2;
        float swap = context.spring(titleSwap, 1, 260, 20);
        r.pushClip(textX - 2, coverY + COVER - 82, textWidth + 4, 46);
        r.pushAlpha(Animation.clamp01(swap));
        r.push();
        r.translate(0, (1 - swap) * 10);
        drawTitle(context, r, lastTitle, textX, coverY + COVER - 62, textWidth);
        String artist = track == null ? Lang.tr("Pick a station on the right") : track.artist().isEmpty() ? Lang.tr("Unknown artist") : track.artist();
        r.text(Theme.REGULAR, Theme.REGULAR.trim(artist, Theme.LABEL_SIZE, textWidth), textX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, coverY + COVER - 45),
            Theme.LABEL_SIZE, Theme.LABEL);
        r.pop();
        r.popAlpha();
        r.popClip();

        long position = track == null ? -1 : track.position();
        long duration = track == null ? -1 : track.durationMs();
        float fraction = duration > 0 ? Math.clamp(position / (float) duration, 0, 1) : 0;
        if (Math.abs(progress.get() - fraction) > 0.05f) progress.set(fraction);
        float shown = context.animate(progress, fraction, 1.5f);
        float barY = y + SEEK_Y;
        boolean canSeek = MusicPlayer.get().active() && duration > 0;
        hit(hover && canSeek && context.isHovered(textX - 4, barY - 8, textWidth + 8, 16), H_PROGRESS);
        float h = context.animate(progressHover, hovered == H_PROGRESS ? 1 : 0, 1.4f);
        float thickness = 3 + h * 2;
        r.rect(textX, barY - thickness / 2, textWidth, thickness, thickness / 2, 0x33FFFFFF);
        float filled = Math.max(thickness, textWidth * shown);
        r.rect(textX, barY - thickness / 2, filled, thickness, thickness / 2, Color.lerp(Theme.TEXT, theme.accent, Math.max(play, h)));
        float knob = 3.5f * Math.max(h, play * 0.7f);
        if (knob > 0.1f) r.circle(textX + filled - 1, barY, knob, Color.WHITE);
        if (hovered == H_PROGRESS) {
            float at = Math.clamp((context.mouseX - textX) / textWidth, 0, 1);
            String seekTo = time((long) (at * duration));
            float tipX = Math.clamp(context.mouseX, textX + 16, textX + textWidth - 16);
            r.rect(tipX - 19, barY - 26, 38, 17, 8.5f, Theme.POPOVER);
            r.centeredText(Theme.MEDIUM, seekTo, tipX, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, barY - 17.5f), Theme.HINT_SIZE, Theme.TEXT);
        }
        r.popAlpha();
        r.pop();
    }

    private void renderLyrics(GuiContext context, Renderer2D r, Theme theme, MediaSession.@Nullable Track track, float shown, float appear, boolean hover) {
        float left = x + SIDEBAR + LIST_X;
        r.pushAlpha(shown);
        r.push();
        r.translate((1 - shown) * 18, 0);
        lyrics.render(context, r, theme, track, left, y + LIST_TOP, LIST_WIDTH, LIST_BOTTOM - LIST_TOP, appear, hover);
        r.pop();
        r.popAlpha();
        if (!canSeekLyrics()) return;
        if (hit(lyrics.hoveredLine() >= 0, H_LYRIC)) {
            hoveredIndex = lyrics.hoveredLine();
            context.tooltip(Lang.tr("Jump to this line"), Lang.tr("The track seeks to where it is sung"));
        }
    }

    private static boolean canSeekLyrics() {
        return MusicPlayer.get().active() && MusicPlayer.get().duration() > 0;
    }

    private void seekToLine(int index) {
        long start = lyrics.lineStart(index);
        long duration = MusicPlayer.get().duration();
        if (start >= 0 && duration > 0) MusicPlayer.get().seek(start / (float) duration);
    }

    private void renderLyricsTag(GuiContext context, Renderer2D r, Theme theme, MediaSession.@Nullable Track track, float coverX, float coverY,
                                 boolean hover) {
        boolean over = hit(hover && track != null && context.isHovered(coverX, coverY, COVER, COVER - 90), H_COVER);
        float tag = context.animate(lyricsTag, over || lyricsOpen ? 1 : 0, 1.3f);
        LyricsView.drawTag(r, theme, coverX + COVER - 12, coverY + 12, tag, lyricsOpen);
    }

    private void renderClassicAccounts(GuiContext context, float appear) {
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        hovered = H_NONE;
        hoveredIndex = -1;
        if (classic.onPlayer()) {
            r.pushAlpha(Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f)));
            accountPills(context, r, theme, classic.accountsRight(), context.hoverAllowed && !blocked());
            r.popAlpha();
        }
        r.pushClip(x + SIDEBAR, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0);
        renderSetup(context, r, theme, context.hoverAllowed && !loginOpen());
        renderLogin(context, r, theme, context.hoverAllowed);
        r.popClip();
    }

    private boolean overAccounts() {
        return hovered == H_YANDEX || hovered == H_SOUNDCLOUD || hovered == H_REFRESH;
    }

    private void drawTitle(GuiContext context, Renderer2D r, String title, float textX, float centerY, float width) {
        float size = 15;
        float textY = Theme.textY(Theme.BOLD, size, centerY);
        float titleWidth = Theme.BOLD.width(title, size);
        if (titleWidth <= width) {
            r.text(Theme.BOLD, title, textX, textY, size, Theme.TEXT);
            return;
        }
        float overflow = titleWidth - width + 10;
        float travel = overflow / 26;
        float cycle = 2.5f + travel * 2 + 1.5f;
        marquee = (marquee + context.delta) % cycle;
        float t = marquee < 2.5f ? 0 : marquee < 2.5f + travel ? (marquee - 2.5f) / travel : marquee < 4 + travel ? 1 : 1 - (marquee - 4 - travel) / travel;
        float offset = overflow * Animation.easeInOutCubic(Math.clamp(t, 0, 1));
        r.text(Theme.BOLD, title, textX - offset, textY, size, Theme.TEXT);
    }

    private static float controlX(int index) {
        return switch (index) {
            case H_PREV -> CONTROLS_X - 30;
            case H_PLAY -> CONTROLS_X;
            default -> CONTROLS_X + 30;
        };
    }

    private void renderStrip(GuiContext context, Renderer2D r, Theme theme, MediaSession.@Nullable Track track, float play, float appear, boolean hover) {
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        if (in <= 0.01f) return;
        float left = x + SIDEBAR + COVER_X;
        float top = y + STRIP_Y + (1 - in) * 8;
        float centerY = top + STRIP_HEIGHT / 2;
        r.pushAlpha(in);
        r.rect(left, top, COVER, STRIP_HEIGHT, STRIP_HEIGHT / 2, Theme.FIELD);

        MusicLibrary.Track own = MusicPlayer.get().current();
        float heart = context.animate(heartShown, own != null ? 1 : 0, 1.3f);
        float heartX = left + 17;
        if (heart > 0.01f) {
            hit(hover && own != null && Math.hypot(context.mouseX - heartX, context.mouseY - centerY) <= 11, H_HEART);
            boolean favorite = own != null && MusicLibrary.get().isFavorite(own);
            float h = context.animate(hovers[H_HEART], hovered == H_HEART ? 1 : 0, 1.4f);
            float on = context.animate(heartOn, favorite ? 1 : 0, 1.4f);
            float pop = context.spring(heartPop, 0, 380, 11);
            r.pushAlpha(heart);
            r.circle(heartX, centerY, 10 * (1 + h * 0.06f), Color.lerp(0x00FFFFFF, 0x26FFFFFF, h));
            r.icon(favorite ? IconFont.HEART_FILLED : IconFont.HEART, heartX, centerY + 0.5f, 12 * (1 + pop * 0.15f) * heart,
                Color.lerp(Color.lerp(Theme.LABEL, Theme.TEXT, h), theme.accent, on));
            r.popAlpha();
            if (hovered == H_HEART) context.tooltip(Lang.tr(favorite ? "Remove from favorites" : "Add to favorites"), Lang.tr("Favorites are a station of their own"));
        }
        long position = track == null ? -1 : track.position();
        long duration = track == null ? -1 : track.durationMs();
        times.update(track == null ? "--:--" : time(position) + " / " + time(duration), context.delta);
        times.draw(r, Theme.MEDIUM, left + 16 + 18 * heart, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE + 1, centerY), Theme.HINT_SIZE + 1, Theme.LABEL, 0);

        float dim = 0.45f + 0.55f * context.animate(controlsActive, track != null || MusicPlayer.get().station() != Station.NONE ? 1 : 0, 1.1f);
        for (int i = H_PREV; i <= H_NEXT; i++) {
            float bx = x + SIDEBAR + controlX(i);
            float base = i == H_PLAY ? 12.5f : 10;
            hit(hover && Math.hypot(context.mouseX - bx, context.mouseY - centerY) <= base + 1, i);
            float h = context.animate(hovers[i], hovered == i ? 1 : 0, 1.4f);
            float press = context.spring(presses[i], 0, 600, 14);
            float radius = base * (1 + h * 0.06f - press * 0.1f);
            if (i == H_PLAY) {
                if (h > 0.01f) r.circle(bx, centerY, radius + 3 * h, Color.multiplyAlpha(theme.accent, 0.16f * h));
                r.circle(bx, centerY, radius, Color.multiplyAlpha(theme.accent, dim));
                int icon = theme.onAccent();
                float iconSize = 10 * radius / base;
                if (play < 0.99f) {
                    r.pushAlpha(1 - play);
                    r.icon(IconFont.PLAY, bx + 0.8f, centerY, iconSize * (1 - play * 0.3f), icon);
                    r.popAlpha();
                }
                if (play > 0.01f) {
                    r.pushAlpha(play);
                    r.icon(IconFont.PAUSE, bx, centerY, iconSize * (0.7f + play * 0.3f), icon);
                    r.popAlpha();
                }
                continue;
            }
            r.circle(bx, centerY, radius, Color.lerp(0x0AFFFFFF, 0x26FFFFFF, h));
            r.push();
            r.translate((i == H_PREV ? -1 : 1) * press * 2, 0);
            r.icon(i == H_PREV ? IconFont.PREVIOUS : IconFont.NEXT, bx, centerY, 9, Color.multiplyAlpha(Color.lerp(Theme.LABEL, Theme.TEXT, h), dim));
            r.pop();
        }
        if (hovered == H_PLAY) context.tooltip(Lang.tr(play > 0.5f ? "Pause" : "Play"), Lang.tr("Space works too"));
        else if (hovered == H_PREV) context.tooltip(Lang.tr("Previous"), Lang.tr("Back to the start, twice for the last track"));
        else if (hovered == H_NEXT) context.tooltip(Lang.tr("Next"), Lang.tr("Skip, My Wave learns from it"));

        renderVolume(context, r, theme, centerY, hover);
        r.popAlpha();
    }

    private void renderVolume(GuiContext context, Renderer2D r, Theme theme, float centerY, boolean hover) {
        float left = x + SIDEBAR + VOLUME_X;
        hit(hover && context.isHovered(left - 22, centerY - 10, VOLUME_WIDTH + 26, 20) || draggingVolume, H_VOLUME);
        float h = context.animate(volumeHover, hovered == H_VOLUME ? 1 : 0, 1.4f);
        float volume = MusicPlayer.get().volume();
        if (volumeShown.get() < 0) volumeShown.set(volume);
        float shown = context.animate(volumeShown, volume, 2.5f);
        r.icon(IconFont.FILL_VOLUME, left - 12, centerY, 11, Color.lerp(Theme.MUTED, Theme.TEXT, h));
        float thickness = 3 + h * 1.5f;
        r.rect(left, centerY - thickness / 2, VOLUME_WIDTH, thickness, thickness / 2, Theme.TRACK);
        r.rect(left, centerY - thickness / 2, Math.max(thickness, VOLUME_WIDTH * shown), thickness, thickness / 2, Color.lerp(Theme.LABEL, theme.accent, h));
        if (h > 0.01f) r.circle(left + VOLUME_WIDTH * shown, centerY, 4.5f * h, Color.WHITE);
        if (hovered == H_VOLUME && !draggingVolume) context.tooltip(Lang.format("Volume %d%%", Math.round(volume * 100)), Lang.tr("Drag, or turn the wheel over the cover"));
    }

    private void renderSystemVolume(GuiContext context, Renderer2D r, Theme theme, float appear, boolean hover) {
        float level = MediaSession.get().systemVolume();
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.3f, 0.5f)) * context.animate(systemShown, level >= 0 ? 1 : 0, 1.2f);
        if (in <= 0.01f || level < 0) return;
        float left = x + SIDEBAR + COVER_X;
        float top = y + SYSTEM_Y + (1 - in) * 8;
        float centerY = top + SYSTEM_HEIGHT / 2;
        r.pushAlpha(in);
        r.rect(left, top, COVER, SYSTEM_HEIGHT, SYSTEM_HEIGHT / 2, Theme.FIELD);
        hit(hover && context.isHovered(left, top, COVER, SYSTEM_HEIGHT) || draggingSystem, H_SYSTEM_VOLUME);
        float h = context.animate(hovers[H_SYSTEM_VOLUME], hovered == H_SYSTEM_VOLUME ? 1 : 0, 1.4f);
        if (systemLevel.get() < 0) systemLevel.set(level);
        float shown = Math.clamp(context.animate(systemLevel, level, 2.5f), 0, 1);

        r.icon(IconFont.FILL_VOLUME, left + 17, centerY, 11, Color.lerp(Theme.MUTED, Theme.TEXT, h));
        String caption = Lang.tr("System volume");
        r.text(Theme.MEDIUM, caption, left + 30, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE + 1, centerY), Theme.HINT_SIZE + 1, Theme.LABEL);
        float barLeft = systemBarLeft();
        float barWidth = systemBarWidth();
        float thickness = 3 + h * 1.5f;
        r.rect(barLeft, centerY - thickness / 2, barWidth, thickness, thickness / 2, Theme.TRACK);
        r.rect(barLeft, centerY - thickness / 2, Math.max(thickness, barWidth * shown), thickness, thickness / 2, Color.lerp(Theme.LABEL, theme.accent, h));
        if (h > 0.01f) r.circle(barLeft + barWidth * shown, centerY, 4.5f * h, Color.WHITE);
        String percent = Math.round(level * 100) + "%";
        r.text(Theme.MEDIUM, percent, left + COVER - 16 - Theme.MEDIUM.width(percent, Theme.HINT_SIZE + 1), Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE + 1, centerY),
            Theme.HINT_SIZE + 1, Theme.LABEL);
        r.popAlpha();
        if (hovered == H_SYSTEM_VOLUME && !draggingSystem) context.tooltip(Lang.tr("System volume"), Lang.tr("The Windows volume: drag, or turn the wheel over it"));
    }

    private float systemBarInset() {
        return 30 + Theme.MEDIUM.width(Lang.tr("System volume"), Theme.HINT_SIZE + 1) + 14;
    }

    private float systemBarLeft() {
        return x + SIDEBAR + COVER_X + systemBarInset();
    }

    private float systemBarWidth() {
        return COVER - systemBarInset() - 52;
    }

    private void setSystemFromMouse(float mouseX) {
        MediaSession.get().setSystemVolume((mouseX - systemBarLeft()) / systemBarWidth());
    }

    private static String stationCaption(Station station) {
        return switch (station) {
            case FOR_YOU -> "Likes and tracks like them";
            case WAVE -> YandexMusic.get().available() ? "Yandex's own" : "Needs Yandex";
            case MIX -> "Yandex and SoundCloud";
            case DISCOVER -> "Only new artists";
            case SOUNDCLOUD -> "Trending and related";
            case FAVORITES -> "All likes";
            case NONE -> "";
        };
    }

    private static String stationTip(Station station) {
        return switch (station) {
            case FOR_YOU -> "Our algorithm: your likes from everywhere, tracks similar to them and what you hear to the end; skips teach it";
            case WAVE -> YandexMusic.get().available() ? "Yandex Music's own station, it learns from skips here too" : "Log in to Yandex Music first";
            case MIX -> "My Wave and SoundCloud dealt out in turns";
            case DISCOVER -> "Artists you have never liked or played, close to your taste";
            case SOUNDCLOUD -> "No login needed: what trends, then tracks like the one playing";
            case FAVORITES -> "Hearts here and Yandex likes, shuffled";
            case NONE -> "";
        };
    }

    private static Icon stationGlyph(Station station) {
        return switch (station) {
            case MIX -> IconFont.FILL_SHUFFLE;
            case SOUNDCLOUD -> IconFont.FILL_CLOUD;
            case DISCOVER -> IconFont.FILL_COMPASS;
            case FOR_YOU -> IconFont.FILL_STAR;
            default -> IconFont.FILL_HEART;
        };
    }

    private void renderStations(GuiContext context, Renderer2D r, Theme theme, MusicPlayer player, float play, float appear, boolean hover) {
        float left = x + SIDEBAR + LIST_X;
        Station current = player.station();
        for (int i = 0; i < STATIONS.length; i++) {
            Station station = STATIONS[i];
            Row row = stationRows[i];
            float rowY = y + LIST_TOP + i * ROW;
            float rowIn = Animation.easeOutCubic(Animation.stagger(appear, 0.2f + i * 0.035f, 0.4f));
            if (rowIn <= 0.01f) continue;
            if (hit(hover && context.isHovered(left, rowY, LIST_WIDTH, ROW_BOX), H_STATION)) hoveredIndex = i;
            boolean over = hovered == H_STATION && hoveredIndex == i;
            float h = context.animate(row.hover, over ? 1 : 0, 1.4f);
            boolean on = station == current;
            float act = context.animate(row.active, on ? 1 : 0, 1.2f);
            float pop = context.spring(row.pop, 0, 500, 14);
            boolean available = MusicPlayer.available(station) || station == Station.WAVE;
            float rcy = rowY + ROW_BOX / 2;

            r.pushAlpha(rowIn);
            r.push();
            float rcx = left + LIST_WIDTH / 2;
            float rs = 1 + pop * 0.012f;
            r.translate((1 - rowIn) * 12, 0);
            r.translate(rcx, rcy);
            r.scale(rs, rs);
            r.translate(-rcx, -rcy);
            r.rect(left, rowY, LIST_WIDTH, ROW_BOX, 10, Color.lerp(0x0DFFFFFF, 0x1AFFFFFF, h));
            if (act > 0.01f) r.rect(left, rowY, LIST_WIDTH, ROW_BOX, 10, Color.multiplyAlpha(theme.accent, (0.07f + 0.04f * eqKick) * act));

            float bx = left + 21;
            if (act * eqKick > 0.01f) r.circle(bx, rcy, 12 + 4 * eqKick, Color.multiplyAlpha(theme.accent, 0.12f * eqKick * act));
            r.circle(bx, rcy, 12 * (1 + 0.06f * eqKick * act), Color.multiplyAlpha(theme.accent, 0.16f + 0.08f * h + 0.08f * act));
            if (station == Station.WAVE) {
                for (int ring = 2; ring >= 1; ring--) {
                    float pulse = (float) Math.sin(context.time * (1.6f + ring * 0.4f) + ring) * (0.4f + 0.8f * play * act);
                    r.circle(bx, rcy, Math.min(3 + ring * 2.6f + pulse, 11), Color.multiplyAlpha(theme.accent, 0.18f + 0.1f * (2 - ring)));
                }
                r.circle(bx, rcy, 3.2f * (1 + pop * 0.2f), theme.accent);
            } else {
                r.icon(stationGlyph(station), bx, rcy, 11 * (1 + pop * 0.15f), theme.accent);
            }

            float right = left + LIST_WIDTH - 6;
            float textX = left + 40;
            float textRight = right - 30;
            r.text(Theme.MEDIUM, Theme.MEDIUM.trim(Lang.tr(station.title), Theme.LABEL_SIZE, textRight - textX), textX,
                Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, rcy - 7), Theme.LABEL_SIZE, available ? Color.lerp(Theme.LABEL, Theme.TEXT, Math.max(h, act)) : Theme.MUTED);
            int likes = station == Station.FAVORITES ? MusicTaste.get().allLikes().size() : 0;
            String caption;
            if (on && player.loading()) caption = Lang.tr("Loading");
            else if (on) caption = Lang.tr(player.playing() ? "Playing now" : "Paused");
            else caption = likes > 0 ? Lang.format("%d likes", likes) : Lang.tr(stationCaption(station));
            caption = Theme.REGULAR.trim(caption, Theme.DESCRIPTION_SIZE, textRight - textX);
            row.sub.update(caption, context.delta);
            row.sub.draw(r, Theme.REGULAR, textX, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, rcy + 8), Theme.DESCRIPTION_SIZE,
                act > 0.5f ? Color.multiplyAlpha(theme.accent, 0.9f) : Theme.MUTED, 0);

            float ax = right - 14;
            if (act > 0.01f) renderEqualizer(r, theme, ax, rcy, act);
            if (h * (1 - act) > 0.01f) {
                r.pushAlpha(h * (1 - act));
                r.push();
                r.translate((1 - h) * -4, 0);
                r.icon(IconFont.PLAY, ax, rcy, 9, Theme.TEXT);
                r.pop();
                r.popAlpha();
            }
            r.pop();
            r.popAlpha();
            if (over) context.tooltip(Lang.tr(station.title), Lang.tr(stationTip(station)));
        }
    }

    private void updateEqualizer(GuiContext context, MusicPlayer player) {
        float kick = player.levels(eqHeard);
        float sum = 0;
        for (float v : eqHeard) sum += v;
        boolean heard = sum > 0.001f;
        float rise = 1 - (float) Math.exp(-context.delta * 32);
        float fall = 1 - (float) Math.exp(-context.delta * 7);
        for (int b = 0; b < AudioMeter.BANDS; b++) {
            float target = heard ? eqHeard[b] : 0.14f + 0.06f * (float) Math.sin(context.time * 2.2f + b * 1.1f);
            eqShown[b] += (target - eqShown[b]) * (target > eqShown[b] ? rise : fall);
        }
        eqKick += (kick - eqKick) * (kick > eqKick ? 1 - (float) Math.exp(-context.delta * 40) : fall);
    }

    private void renderEqualizer(Renderer2D r, Theme theme, float centerX, float centerY, float act) {
        float barWidth = 3, gap = 2.5f, maxHeight = 18, minHeight = 3;
        float total = AudioMeter.BANDS * barWidth + (AudioMeter.BANDS - 1) * gap;
        float swell = 1 + 0.18f * eqKick;
        if (eqKick > 0.02f) r.shadow(centerX - total / 2 - 2, centerY - 7, total + 4, 14, 7, 14, Color.multiplyAlpha(theme.accent, 0.45f * eqKick * act));
        r.push();
        r.translate(centerX, centerY);
        r.scale(swell, swell);
        float left = -total / 2;
        for (int b = 0; b < AudioMeter.BANDS; b++) {
            float level = Math.clamp(eqShown[b], 0, 1);
            float height = (minHeight + (maxHeight - minHeight) * level) * act;
            float bx = left + b * (barWidth + gap);
            int color = Color.lerp(Color.multiplyAlpha(theme.accent, 0.55f + 0.45f * level), Color.lerp(theme.accent, Theme.TEXT, 0.35f), eqKick * 0.6f * level);
            r.rect(bx, -maxHeight * act / 2, barWidth, maxHeight * act, barWidth / 2, Color.multiplyAlpha(theme.accent, 0.08f * act));
            r.rect(bx, -height / 2, barWidth, height, barWidth / 2, Color.multiplyAlpha(color, act));
        }
        r.pop();
    }

    private void renderUpNext(GuiContext context, Renderer2D r, Theme theme, MusicPlayer player, float appear, boolean hover) {
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.4f, 0.5f));
        if (in <= 0.01f) return;
        float left = x + SIDEBAR + LIST_X;
        float top = y + NEXT_Y + (1 - in) * 8;
        float centerY = top + STRIP_HEIGHT / 2;
        hit(hover && context.isHovered(left, top, LIST_WIDTH, STRIP_HEIGHT), H_UP_NEXT);
        float h = context.animate(hovers[H_UP_NEXT], hovered == H_UP_NEXT ? 1 : 0, 1.3f);
        float press = context.spring(presses[H_UP_NEXT], 0, 600, 14);
        String error = player.error();
        if (error != null) lastError = error;
        float errorAlpha = context.animate(errorShown, error != null ? 1 : 0, 1.2f);
        List<MusicLibrary.Track> upcoming = player.upcoming();

        r.pushAlpha(in);
        r.push();
        float cx = left + LIST_WIDTH / 2;
        float s = 1 - press * 0.03f;
        r.translate(cx, centerY);
        r.scale(s, s);
        r.translate(-cx, -centerY);
        r.rect(left, top, LIST_WIDTH, STRIP_HEIGHT, STRIP_HEIGHT / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, h * 0.6f));
        if (h > 0.01f) r.outline(left, top, LIST_WIDTH, STRIP_HEIGHT, STRIP_HEIGHT / 2, 1, Color.multiplyAlpha(theme.accent, 0.3f * h));
        r.icon(IconFont.FILL_LIBRARY, left + 17, centerY, 11, Color.lerp(Theme.MUTED, theme.accent, h));
        String line;
        int color;
        if (errorAlpha > 0.5f && !lastError.isEmpty()) {
            line = Lang.tr(lastError);
            color = Theme.ERROR;
        } else if (upcoming.isEmpty()) {
            line = Lang.tr(player.station() == Station.NONE ? "Nothing lined up yet" : "Filling the queue");
            color = Theme.MUTED;
        } else {
            MusicLibrary.Track next = upcoming.get(0);
            line = Lang.format("Next · %s", next.artist().isEmpty() ? next.title() : next.title() + " — " + next.artist());
            color = Color.lerp(Theme.LABEL, Theme.TEXT, h);
        }
        String count = upcoming.size() > 1 ? "+" + (upcoming.size() - 1) : "";
        float countWidth = count.isEmpty() ? 0 : Theme.MEDIUM.width(count, Theme.HINT_SIZE) + 12;
        nextLine.update(Theme.REGULAR.trim(line, Theme.LABEL_SIZE, LIST_WIDTH - 32 - 16 - countWidth), context.delta);
        nextLine.draw(r, Theme.REGULAR, left + 32, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, color, 0);
        if (!count.isEmpty()) {
            float bw = countWidth;
            float bxr = left + LIST_WIDTH - 8;
            r.rect(bxr - bw, centerY - 8, bw, 16, 8, 0x10FFFFFF);
            r.centeredText(Theme.MEDIUM, count, bxr - bw / 2, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, centerY), Theme.HINT_SIZE, Theme.MUTED);
        }
        r.pop();
        r.popAlpha();
        if (hovered == H_UP_NEXT) context.tooltip(Lang.tr("Up next"), Lang.tr("Click to see the whole queue, Tab works too"));
    }

    private void renderQueue(GuiContext context, Renderer2D r, Theme theme, MusicPlayer player, float appear, boolean hover) {
        float left = x + SIDEBAR + LIST_X;
        float top = y + LIST_TOP;
        float bottom = y + LIST_BOTTOM;
        List<MusicLibrary.Track> upcoming = player.upcoming();
        int version = player.trackVersion() * 31 + upcoming.size();
        if (version != queueVersion) {
            if (queueVersion == -1 || upcoming.isEmpty()) queueAppear.set(0);
            queueVersion = version;
        }
        float appearRows = Math.min(appear, context.animate(queueAppear, 1, 0.6f));

        if (upcoming.isEmpty()) {
            float in = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.5f));
            r.pushAlpha(in);
            float cx = left + LIST_WIDTH / 2;
            float cy = top + (bottom - top) / 2 - 20 + (1 - in) * 8;
            boolean busy = player.loading() || player.station() != Station.NONE && !player.active();
            if (busy) {
                float start = context.time * 360;
                Icons.arc(r, cx, cy - 22, 11, start, start + 250, 2, theme.accent);
            } else {
                r.icon(IconFont.FILL_LIBRARY, cx, cy - 22, 26, Theme.MUTED);
            }
            r.centeredText(Theme.BOLD, Lang.tr(busy ? "Filling the queue" : "The queue is empty"), cx, Theme.textY(Theme.BOLD, 13, cy + 10), 13, Theme.TEXT);
            r.centeredText(Theme.REGULAR, Lang.tr(busy ? "The first tracks are on their way" : "Turn on a station, its tracks line up here"), cx,
                Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 28), Theme.LABEL_SIZE, Theme.MUTED);
            r.popAlpha();
            return;
        }

        float overflow = Math.max(0, upcoming.size() * ROW - (bottom - top) - (ROW - ROW_BOX));
        queueScrollTarget = Math.clamp(queueScrollTarget, 0, overflow);
        float offset = context.animate(queueScroll, queueScrollTarget, 1.5f);
        r.pushClip(left - 6, top - 4, LIST_WIDTH + 12, bottom - top + 8);
        int first = Math.max(0, (int) (offset / ROW));
        int last = Math.min(upcoming.size() - 1, (int) ((offset + bottom - top) / ROW) + 1);
        for (int i = first; i <= last; i++) {
            MusicLibrary.Track track = upcoming.get(i);
            float rowY = top + i * ROW - offset;
            float rowIn = Animation.easeOutCubic(Animation.stagger(appearRows, 0.2f + Math.min(i - first, 10) * 0.035f, 0.4f));
            if (rowIn <= 0.01f) continue;
            if (hit(hover && context.isHovered(left, rowY, LIST_WIDTH, ROW_BOX) && context.mouseY >= top && context.mouseY < bottom, H_ROW)) hoveredIndex = i;
            renderTrackRow(context, r, theme, track, i, left, rowY, rowIn, hovered == H_ROW && hoveredIndex == i);
        }
        r.popClip();
    }

    private void renderTrackRow(GuiContext context, Renderer2D r, Theme theme, MusicLibrary.Track track, int index, float left, float rowY, float in, boolean over) {
        renderTrackRow(context, r, theme, track, index, left, rowY, in, over, false);
    }

    private void renderTrackRow(GuiContext context, Renderer2D r, Theme theme, MusicLibrary.Track track, int index, float left, float rowY, float in, boolean over,
                                boolean result) {
        Row row = trackRows.computeIfAbsent(track.key(), k -> new Row());
        if (trackRows.size() > 400) trackRows.clear();
        float h = context.animate(row.hover, over ? 1 : 0, 1.4f);
        float rcy = rowY + ROW_BOX / 2;
        r.pushAlpha(in);
        r.push();
        r.translate((1 - in) * 12, 0);
        r.rect(left, rowY, LIST_WIDTH, ROW_BOX, 10, Color.lerp(0x0DFFFFFF, 0x1AFFFFFF, h));
        MusicLibrary.Track now = MusicPlayer.get().current();
        boolean playingNow = result && now != null && now.key().equals(track.key());
        float act = context.animate(row.active, playingNow ? 1 : 0, 1.2f);
        if (!result && index == 0) r.rect(left, rowY + 10, 3, ROW_BOX - 20, 1.5f, Color.multiplyAlpha(theme.accent, 0.6f));
        if (act > 0.01f) r.rect(left, rowY, LIST_WIDTH, ROW_BOX, 10, Color.multiplyAlpha(theme.accent, (0.07f + 0.04f * eqKick) * act));

        float size = 28;
        float coverX = left + 7;
        Identifier cover = MusicLibrary.get().cover(track);
        if (cover != null) r.texture(cover, coverX, rcy - size / 2, size, size, 7, Color.WHITE);
        else {
            r.rect(coverX, rcy - size / 2, size, size, 7, Color.multiplyAlpha(theme.accent, 0.16f));
            r.icon(IconFont.FILL_MUSIC, coverX + size / 2, rcy, 10, theme.accent);
        }
        if (h > 0.01f) {
            r.rect(coverX, rcy - size / 2, size, size, 7, Color.withAlpha(Color.BLACK, 0.5f * h));
            r.icon(IconFont.PLAY, coverX + size / 2 + 0.8f, rcy, 9, Color.multiplyAlpha(Color.WHITE, h));
        }

        float right = left + LIST_WIDTH - 10;
        String duration = track.durationMs() > 0 ? time(track.durationMs()) : "";
        String source = YandexMusic.ID.equals(track.source()) ? Lang.tr("Yandex") : SoundCloud.ID.equals(track.source()) ? "SoundCloud" : Lang.tr("Library");
        float durationWidth = Theme.MEDIUM.width(duration, Theme.DESCRIPTION_SIZE);
        float textX = left + 44;
        float textRight = right - durationWidth - 10;
        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(track.title(), Theme.LABEL_SIZE, textRight - textX), textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, rcy - 7),
            Theme.LABEL_SIZE, Color.lerp(Theme.LABEL, Theme.TEXT, h));
        String artist = track.artist().isEmpty() ? Lang.tr("Unknown artist") : track.artist();
        r.text(Theme.REGULAR, Theme.REGULAR.trim(artist + " · " + source, Theme.DESCRIPTION_SIZE, textRight - textX), textX,
            Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, rcy + 8), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        if (!duration.isEmpty() && act < 0.99f) r.text(Theme.MEDIUM, duration, right - durationWidth, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, rcy),
            Theme.DESCRIPTION_SIZE, Color.multiplyAlpha(Color.lerp(Theme.MUTED, Theme.LABEL, h), 1 - act));
        if (act > 0.01f) renderEqualizer(r, theme, right - 8, rcy, act);
        r.pop();
        r.popAlpha();
        if (over) context.tooltip(track.title(), Lang.tr(playingNow ? "Playing now" : !result && index == 0 ? "Plays next, click to play it now" : "Click to play it now"));
    }

    private void renderSearch(GuiContext context, Renderer2D r, Theme theme, MusicPlayer player, float appear, boolean hover) {
        float left = x + SIDEBAR + LIST_X;
        float top = y + LIST_TOP;
        float bottom = y + LIST_BOTTOM;
        MusicSearch search = MusicSearch.get();

        String typed = searchField.text.trim();
        if (!typed.equals(searchTyped)) {
            searchTyped = typed;
            searchTypedAt = System.currentTimeMillis();
        }
        if (!typed.equalsIgnoreCase(search.query()) && System.currentTimeMillis() - searchTypedAt >= SEARCH_DELAY_MS) searchNow();

        float fieldIn = Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.45f));
        r.pushAlpha(fieldIn);
        r.push();
        r.translate((1 - fieldIn) * 12, 0);
        searchField.render(context, r, left, top, LIST_WIDTH, FIELD_HEIGHT);
        float iconX = left + LIST_WIDTH - 18;
        float iconY = top + FIELD_HEIGHT / 2;
        if (search.busy()) {
            float start = context.time * 400;
            Icons.arc(r, iconX, iconY, 6, start, start + 250, 1.6f, theme.accent);
        } else {
            r.icon(IconFont.FILL_SEARCH, iconX, iconY, 11, searchField.focused ? theme.accent : Theme.MUTED);
        }
        r.pop();
        r.popAlpha();

        List<MusicLibrary.Track> results = search.results();
        if (search.version() != searchVersion) {
            searchVersion = search.version();
            searchAppear.set(0);
            searchScrollTarget = 0;
        }
        float listTop = top + FIELD_HEIGHT + 12;
        if (results.isEmpty()) {
            float in = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
            r.pushAlpha(in);
            float cx = left + LIST_WIDTH / 2;
            float cy = listTop + (bottom - listTop) / 2 - 20 + (1 - in) * 8;
            String title;
            String hint;
            if (search.busy()) {
                float start = context.time * 360;
                Icons.arc(r, cx, cy - 22, 11, start, start + 250, 2, theme.accent);
                title = "Searching";
                hint = "Asking Yandex and SoundCloud";
            } else {
                r.icon(IconFont.FILL_SEARCH, cx, cy - 22, 26, Theme.MUTED);
                boolean asked = !search.query().isEmpty();
                title = asked ? "Nothing found" : "Find any artist";
                hint = asked ? search.error() != null ? "The search failed, try again" : "Try another spelling" : "Type a name, the tracks show up here";
            }
            r.centeredText(Theme.BOLD, Lang.tr(title), cx, Theme.textY(Theme.BOLD, 13, cy + 10), 13, Theme.TEXT);
            r.centeredText(Theme.REGULAR, Lang.tr(hint), cx, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 28), Theme.LABEL_SIZE, Theme.MUTED);
            r.popAlpha();
            return;
        }

        float appearRows = Math.min(appear, context.animate(searchAppear, 1, 0.6f));
        float overflow = Math.max(0, results.size() * ROW - (bottom - listTop) - (ROW - ROW_BOX));
        searchScrollTarget = Math.clamp(searchScrollTarget, 0, overflow);
        float offset = context.animate(searchScroll, searchScrollTarget, 1.5f);
        r.pushClip(left - 6, listTop - 4, LIST_WIDTH + 12, bottom - listTop + 8);
        int first = Math.max(0, (int) (offset / ROW));
        int last = Math.min(results.size() - 1, (int) ((offset + bottom - listTop) / ROW) + 1);
        for (int i = first; i <= last; i++) {
            MusicLibrary.Track track = results.get(i);
            float rowY = listTop + i * ROW - offset;
            float rowIn = Animation.easeOutCubic(Animation.stagger(appearRows, 0.1f + Math.min(i - first, 10) * 0.035f, 0.4f));
            if (rowIn <= 0.01f) continue;
            if (hit(hover && context.isHovered(left, rowY, LIST_WIDTH, ROW_BOX) && context.mouseY >= listTop && context.mouseY < bottom, H_RESULT)) hoveredIndex = i;
            renderTrackRow(context, r, theme, track, i, left, rowY, rowIn, hovered == H_RESULT && hoveredIndex == i, true);
        }
        r.popClip();
    }

    private void searchNow() {
        searchTyped = searchField.text.trim();
        searchTypedAt = 0;
        MusicSearch.get().search(searchTyped);
    }

    private void playResult(int index) {
        List<MusicLibrary.Track> results = MusicSearch.get().results();
        if (index < 0 || index >= results.size()) return;
        MusicLibrary.Track track = results.get(index);
        MusicLibrary.Track now = MusicPlayer.get().current();
        if (now != null && now.key().equals(track.key())) {
            togglePlayback();
            return;
        }
        MediaSession.get().pauseSystem();
        queueScrollTarget = 0;
        searchField.focused = false;
        MusicPlayer.get().playList(results, index);
    }

    private void renderLogin(GuiContext context, Renderer2D r, Theme theme, boolean hover) {
        YandexMusic.DeviceCode code = MusicLogin.yandexCode();
        float shown = context.animate(loginShown, loginOpen() ? 1 : 0, 1.3f);
        if (shown <= 0.01f) return;
        float mainX = x + SIDEBAR;
        r.rect(mainX, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0, Color.withAlpha(Color.BLACK, 0.6f * shown));
        float cardWidth = 330;
        float cardHeight = 196;
        float cardX = mainX + (MAIN - cardWidth) / 2;
        float cardY = y + (HEIGHT - cardHeight) / 2 + (1 - Animation.easeOutBack(shown)) * 16;
        float centerX = cardX + cardWidth / 2;
        r.pushAlpha(shown);
        r.shadow(cardX, cardY + 10, cardWidth, cardHeight, 16, 40, Color.withAlpha(Color.BLACK, 0.6f));
        r.rect(cardX, cardY, cardWidth, cardHeight, 16, 0xF2121214);
        r.outline(cardX, cardY, cardWidth, cardHeight, 16, 1, Theme.CARD_BORDER);
        r.centeredText(Theme.BOLD, Lang.tr("Log in to Yandex Music"), centerX, Theme.textY(Theme.BOLD, 14, cardY + 28), 14, Theme.TEXT);
        r.centeredText(Theme.REGULAR, Lang.tr("Open ya.ru/device on any device and type the code"), centerX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cardY + 47),
            Theme.LABEL_SIZE, Theme.MUTED);

        float codeY = cardY + 92;
        if (code == null) {
            float start = context.time * 360;
            Icons.arc(r, centerX, codeY, 12, start, start + 250, 2, theme.accent);
        } else {
            String text = code.userCode();
            float size = 28;
            float spacing = 6;
            float total = 0;
            for (int i = 0; i < text.length(); i++) total += Theme.BOLD.width(String.valueOf(text.charAt(i)), size) + (i > 0 ? spacing : 0);
            float boxWidth = total + 36;
            boolean overCode = hover && context.isHovered(centerX - boxWidth / 2, codeY - 24, boxWidth, 48);
            if (overCode) hovered = H_LOGIN_CODE;
            float h = context.animate(hovers[H_LOGIN_CODE], overCode ? 1 : 0, 1.4f);
            float press = context.spring(presses[H_LOGIN_CODE], 0, 500, 12);
            r.rect(centerX - boxWidth / 2, codeY - 24, boxWidth, 48, 12, Color.lerp(0x0FFFFFFF, 0x1AFFFFFF, h));
            float cx = centerX - total / 2;
            for (int i = 0; i < text.length(); i++) {
                String ch = String.valueOf(text.charAt(i));
                float wobble = (float) Math.sin(context.time * 3 + i * 0.7f) * 1.2f - press * 2;
                r.text(Theme.BOLD, ch, cx, Theme.textY(Theme.BOLD, size, codeY + wobble), size, Color.lerp(Theme.TEXT, theme.accent, 0.25f + 0.25f * h));
                cx += Theme.BOLD.width(ch, size) + spacing;
            }
            if (overCode) context.tooltip(Lang.tr("Copy the code"), Lang.tr("Click to copy it"));
            long left = Math.max(0, code.expiresAt() - System.currentTimeMillis());
            r.centeredText(Theme.REGULAR, Lang.format("Waiting for the code · %s left", time(left)), centerX, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, codeY + 36),
                Theme.HINT_SIZE, Theme.MUTED);
        }

        float buttonY = cardY + cardHeight - 44;
        float buttonWidth = 132;
        button(context, r, theme, Lang.tr("Open the site"), centerX - buttonWidth - 5, buttonY, buttonWidth, H_LOGIN_OPEN, true, hover && code != null);
        button(context, r, theme, Lang.tr("Cancel"), centerX + 5, buttonY, buttonWidth, H_LOGIN_CANCEL, false, hover);
        r.popAlpha();
    }

    private void button(GuiContext context, Renderer2D r, Theme theme, String text, float bx, float by, float width, int id, boolean primary, boolean hover) {
        boolean over = hover && context.isHovered(bx, by, width, 30);
        if (over) hovered = id;
        float h = context.animate(hovers[id], over ? 1 : 0, 1.4f);
        float press = context.spring(presses[id], 0, 600, 14);
        float s = 1 + h * 0.03f - press * 0.05f;
        r.push();
        r.translate(bx + width / 2, by + 15);
        r.scale(s, s);
        r.translate(-(bx + width / 2), -(by + 15));
        int fill = primary ? Color.lerp(Color.multiplyAlpha(theme.accent, 0.85f), theme.accent, h) : Color.lerp(0x14FFFFFF, 0x26FFFFFF, h);
        r.rect(bx, by, width, 30, 15, fill);
        r.centeredText(Theme.MEDIUM, text, bx + width / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, by + 15), Theme.LABEL_SIZE, primary ? theme.onAccent() : Theme.TEXT);
        r.pop();
    }

    public int mouseClicked(GuiContext context, float mouseX, float mouseY, int button) {
        if (lookHovered >= 0 && button == InputConstants.MOUSE_BUTTON_LEFT && !blocked()) {
            switchLook(lookHovered);
            return HANDLED;
        }
        if (useClassic() && !blocked() && !overAccounts()) return classic.mouseClicked(context, mouseX, mouseY, button);
        if (!isOver(mouseX, mouseY)) return NONE;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return HANDLED;
        MusicPlayer player = MusicPlayer.get();
        if (hovered >= 0 && hovered < presses.length) presses[hovered].kick(6);
        switch (hovered) {
            case H_MODULES -> {
                return BACK;
            }
            case H_PREV -> MediaSession.get().previous();
            case H_PLAY -> togglePlayback();
            case H_NEXT -> MediaSession.get().next();
            case H_HEART -> {
                MusicLibrary.Track own = player.current();
                if (own != null) {
                    boolean now = MusicLibrary.get().toggleFavorite(own);
                    MusicTaste.get().liked(own, now);
                    heartPop.kick(now ? 14 : -6);
                    if (now && context.theme.particles) context.particles.burst(x + SIDEBAR + COVER_X + 17, y + STRIP_Y + STRIP_HEIGHT / 2, 9, Particles.Kind.HEART, context.theme.accent, 55);
                }
            }
            case H_COVER -> {
                lyricsOpen = !lyricsOpen;
                coverPop.kick(4);
            }
            case H_LYRIC -> seekToLine(hoveredIndex);
            case H_PROGRESS -> player.seek((mouseX - (x + SIDEBAR + COVER_X + SEEK_INSET)) / (COVER - SEEK_INSET * 2));
            case H_TAB, H_TAB + 1, H_TAB + 2 -> showTab(hovered - H_TAB);
            case H_RESULT -> playResult(hoveredIndex);
            case H_UP_NEXT -> showTab(QUEUE_TAB);
            case H_VOLUME -> {
                draggingVolume = true;
                setVolumeFromMouse(mouseX);
            }
            case H_SYSTEM_VOLUME -> {
                draggingSystem = true;
                setSystemFromMouse(mouseX);
            }
            case H_STATION -> startStation(STATIONS[hoveredIndex], hoveredIndex);
            case H_ROW -> player.jump(hoveredIndex);
            case H_YANDEX -> account(0);
            case H_SOUNDCLOUD -> account(1);
            case H_REFRESH -> {
                if (!MusicImport.yandex()) notifier.accept(Lang.tr("An import is running already"), true);
            }
            case H_STEP, H_STEP + 1 -> setupStep(hovered - H_STEP);
            case H_SETUP_PRIMARY -> setupPrimary();
            case H_SETUP_CLOSE -> setup = Setup.NONE;
            case H_LOGIN_OPEN -> {
                YandexMusic.DeviceCode code = MusicLogin.yandexCode();
                if (code != null) com.mojang.blaze3d.Blaze3D.openUri(URI.create(code.url()));
            }
            case H_LOGIN_CANCEL -> MusicLogin.cancelYandex();
            case H_LOGIN_CODE -> {
                YandexMusic.DeviceCode code = MusicLogin.yandexCode();
                if (code != null) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(code.userCode());
                    notifier.accept(Lang.tr("Code copied"), false);
                }
            }
            default -> {
                searchField.focused = tab == SEARCH_TAB && !blocked() && searchField.isOver(mouseX, mouseY);
                if (setup == Setup.SOUNDCLOUD) {
                    clientId.focused = clientId.isOver(mouseX, mouseY);
                    clientSecret.focused = clientSecret.isOver(mouseX, mouseY);
                }
                if (blocked()) return HANDLED;
                boolean header = mouseY < y + 70 && mouseX >= x + SIDEBAR;
                boolean sidebar = mouseX < x + SIDEBAR;
                return header || sidebar ? DRAG : HANDLED;
            }
        }
        return HANDLED;
    }

    public void mouseReleased() {
        draggingSystem = false;
        classic.mouseReleased();
        if (draggingVolume) {
            draggingVolume = false;
            MusicPlayer.get().volume(MusicPlayer.get().volume());
        }
    }

    private void setVolumeFromMouse(float mouseX) {
        float left = x + SIDEBAR + VOLUME_X;
        MusicPlayer.get().volume((mouseX - left) / VOLUME_WIDTH);
    }

    private void startStation(Station station, int index) {
        stationRows[index].pop.kick(8);
        if (station == Station.WAVE && !YandexMusic.get().available()) {
            MusicLogin.startYandex();
            return;
        }
        if (station == Station.FAVORITES && MusicTaste.get().allLikes().isEmpty()) {
            notifier.accept(Lang.tr("No likes yet: log in to Yandex or tap a heart"), true);
            return;
        }
        MediaSession.get().pauseSystem();
        queueScrollTarget = 0;
        MusicPlayer.get().start(station);
    }

    private void account(int service) {
        MusicAccounts accounts = MusicAccounts.get();
        boolean connected = service == 0 ? accounts.yandex() : accounts.soundcloud();
        if (connected) {
            if (logoutService == service && System.currentTimeMillis() - logoutArmed < 3000) {
                if (service == 0) YandexMusic.logout();
                else SoundCloud.logout();
                logoutService = -1;
                notifier.accept(Lang.tr(service == 0 ? "Logged out of Yandex Music" : "Logged out of SoundCloud"), false);
            } else {
                logoutService = service;
                logoutArmed = System.currentTimeMillis();
            }
            return;
        }
        if (service == 0) MusicLogin.startYandex();
        else openSetup(Setup.SOUNDCLOUD);
    }

    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (useClassic() && !blocked()) return classic.mouseScrolled(mouseX, mouseY, amount);
        float systemLeft = x + SIDEBAR + COVER_X;
        float systemTop = y + SYSTEM_Y;
        float system = MediaSession.get().systemVolume();
        if (system >= 0 && amount != 0 && mouseX >= systemLeft && mouseX < systemLeft + COVER && mouseY >= systemTop && mouseY < systemTop + SYSTEM_HEIGHT) {
            MediaSession.get().setSystemVolume(system + (float) Math.signum(amount) * 0.05f);
            return true;
        }
        if (!isOver(mouseX, mouseY) || blocked()) return isOver(mouseX, mouseY);
        float left = x + SIDEBAR + LIST_X;
        if (mouseX < x + SIDEBAR) {
            showTab(Math.clamp(tab + (amount < 0 ? 1 : -1), 0, ICON_TABS.length - 1));
            return true;
        }
        if (lyricsOpen && mouseX >= left - 6 && mouseY >= y + LIST_TOP && mouseY < y + LIST_BOTTOM) {
            lyrics.scrollBy((float) amount * 40);
            return true;
        }
        if (tab == QUEUE_TAB && mouseX >= left - 6 && mouseY >= y + LIST_TOP && mouseY < y + LIST_BOTTOM) {
            queueScrollTarget -= (float) amount * 40;
            return true;
        }
        if (tab == SEARCH_TAB && mouseX >= left - 6 && mouseY >= y + LIST_TOP + FIELD_HEIGHT && mouseY < y + LIST_BOTTOM) {
            searchScrollTarget -= (float) amount * 40;
            return true;
        }
        if (mouseX >= x + SIDEBAR + COVER_X && mouseX < x + SIDEBAR + COVER_X + COVER && mouseY >= y + COVER_Y && mouseY < y + STRIP_Y + STRIP_HEIGHT) {
            MusicPlayer.get().volume(MusicPlayer.get().volume() + (float) amount * 0.05f);
            return true;
        }
        return true;
    }

    public boolean keyPressed(int key, boolean control) {
        if (useClassic() && !blocked()) return classic.keyPressed(key, control);
        if (loginOpen() && key == InputConstants.KEY_ESCAPE) {
            MusicLogin.cancelYandex();
            return true;
        }
        if (setup != Setup.NONE) {
            if (clientId.keyPressed(key, control) || clientSecret.keyPressed(key, control)) {
                if (key == InputConstants.KEY_TAB) {
                    boolean first = clientId.focused;
                    clientId.focused = !first;
                    clientSecret.focused = first;
                } else if (key == InputConstants.KEY_RETURN) {
                    setupPrimary();
                }
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) setup = Setup.NONE;
            return true;
        }
        if (tab == SEARCH_TAB && searchField.focused) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                searchNow();
                return true;
            }
            if (key != InputConstants.KEY_TAB && searchField.keyPressed(key, control)) return true;
        }
        if (key == InputConstants.KEY_TAB) {
            showTab((tab + 1) % ICON_TABS.length);
            return true;
        }
        if (key == InputConstants.KEY_SPACE) {
            togglePlayback();
            return true;
        }
        return false;
    }

    public boolean capturesKeys() {
        if (useClassic() && !blocked()) return classic.capturesKeys();
        return blocked() || tab == SEARCH_TAB && searchField.focused;
    }

    public void charTyped(int codepoint) {
        if (useClassic() && !blocked()) {
            classic.charTyped(codepoint);
            return;
        }
        if (setup == Setup.SOUNDCLOUD) {
            if (!clientId.charTyped(codepoint)) clientSecret.charTyped(codepoint);
        } else if (!blocked() && tab == SEARCH_TAB) {
            searchField.charTyped(codepoint);
        }
    }

    private void openSetup(Setup next) {
        setup = next;
        if (next == Setup.SOUNDCLOUD) {
            MusicAccounts accounts = MusicAccounts.get();
            clientId.text = accounts.soundcloudClientId;
            clientSecret.text = accounts.soundcloudClientSecret;
            clientId.focused = clientId.text.isEmpty();
            clientSecret.focused = false;
        }
    }

    private void setupStep(int step) {
        MusicAccounts accounts = MusicAccounts.get();
        if (setup == Setup.SOUNDCLOUD) {
            switch (step) {
                case 0 -> com.mojang.blaze3d.Blaze3D.openUri(URI.create("https://soundcloud.com/you/apps"));
                case 1 -> {
                    Minecraft.getInstance().keyboardHandler.setClipboard(accounts.soundcloudRedirect);
                    notifier.accept(Lang.tr("Redirect URI copied"), false);
                }
                default -> {
                }
            }
        }
    }

    private void setupPrimary() {
        if (setup == Setup.SOUNDCLOUD) {
            String id = clientId.text.trim();
            String secret = clientSecret.text.trim();
            if (id.isEmpty() || secret.isEmpty()) {
                notifier.accept(Lang.tr("Paste the Client ID and the Client Secret of your app"), true);
                return;
            }
            MusicAccounts accounts = MusicAccounts.get();
            accounts.soundcloudClientId = id;
            accounts.soundcloudClientSecret = secret;
            accounts.save();
            setup = Setup.NONE;
            MusicLogin.startSoundCloud();
            notifier.accept(Lang.tr("SoundCloud opens in your browser"), false);
        }
    }

    private void renderSetup(GuiContext context, Renderer2D r, Theme theme, boolean hover) {
        float shown = context.animate(setupShown, setup != Setup.NONE ? 1 : 0, 1.3f);
        if (setup != Setup.NONE) shownSetup = setup;
        if (shown <= 0.01f || shownSetup == Setup.NONE) return;
        hover = hover && setup != Setup.NONE;
        float mainX = x + SIDEBAR;
        r.rect(mainX, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0, Color.withAlpha(Color.BLACK, 0.6f * shown));
        float cardWidth = 440;
        float cardHeight = 300;
        float cardX = mainX + (MAIN - cardWidth) / 2;
        float cardY = y + (HEIGHT - cardHeight) / 2 + (1 - Animation.easeOutBack(shown)) * 16;
        float inner = cardX + 24;
        float innerWidth = cardWidth - 48;
        r.pushAlpha(shown);
        r.shadow(cardX, cardY + 10, cardWidth, cardHeight, 16, 40, Color.withAlpha(Color.BLACK, 0.6f));
        r.rect(cardX, cardY, cardWidth, cardHeight, 16, 0xF2121214);
        r.outline(cardX, cardY, cardWidth, cardHeight, 16, 1, Theme.CARD_BORDER);
        int brand = 0xFFFF5500;
        r.circle(inner + 12, cardY + 34, 12, Color.withAlpha(brand, 0.18f));
        r.icon(IconFont.LUM_CLOUD, inner + 12, cardY + 34, 11, brand);
        r.text(Theme.BOLD, Lang.tr("Log in to SoundCloud"), inner + 32, Theme.textY(Theme.BOLD, 14, cardY + 28), 14, Theme.TEXT);
        r.text(Theme.REGULAR, Lang.tr("SoundCloud plays without it too; the login runs through an app of your own"), inner + 32,
            Theme.textY(Theme.REGULAR, Theme.HINT_SIZE + 0.5f, cardY + 44), Theme.HINT_SIZE + 0.5f, Theme.MUTED);

        float stepY = cardY + 76;
        String[][] steps = {
            { "Register an app at soundcloud.com/you/apps", "Open" },
            { "!Redirect URI: " + MusicAccounts.get().soundcloudRedirect, "Copy" },
            { "Paste its keys here, Ctrl V works", "" },
        };
        for (int i = 0; i < steps.length; i++) {
            float rowY = stepY + i * 40;
            r.circle(inner + 10, rowY, 10, Color.multiplyAlpha(theme.accent, 0.2f));
            r.centeredText(Theme.BOLD, String.valueOf(i + 1), inner + 10, Theme.textY(Theme.BOLD, 10, rowY), 10, theme.accent);
            String button = steps[i][1];
            float buttonWidth = button.isEmpty() ? 0 : Theme.MEDIUM.width(Lang.tr(button), Theme.LABEL_SIZE) + 26;
            String line = steps[i][0].startsWith("!") ? steps[i][0].substring(1) : Lang.tr(steps[i][0]);
            String text = Theme.REGULAR.trim(line, Theme.LABEL_SIZE, innerWidth - 32 - buttonWidth - 8);
            r.text(Theme.REGULAR, text, inner + 30, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, rowY), Theme.LABEL_SIZE, Theme.LABEL);
            if (!button.isEmpty()) smallButton(context, r, Lang.tr(button), inner + innerWidth - buttonWidth, rowY - 13, buttonWidth, H_STEP + i, hover);
        }

        {
            float fieldY = stepY + 2 * 40 + 18;
            float fieldWidth = (innerWidth - 30 - 8) / 2;
            clientId.render(context, r, inner + 30, fieldY, fieldWidth, 30);
            clientSecret.render(context, r, inner + 30 + fieldWidth + 8, fieldY, fieldWidth, 30);
        }

        float buttonY = cardY + cardHeight - 46;
        float buttonWidth = 150;
        button(context, r, theme, Lang.tr("Save and log in"), cardX + cardWidth / 2 - buttonWidth - 5, buttonY, buttonWidth, H_SETUP_PRIMARY, true, hover);
        button(context, r, theme, Lang.tr("Close"), cardX + cardWidth / 2 + 5, buttonY, buttonWidth, H_SETUP_CLOSE, false, hover);
        r.popAlpha();
    }

    private void smallButton(GuiContext context, Renderer2D r, String text, float bx, float by, float width, int id, boolean hover) {
        boolean over = hover && context.isHovered(bx, by, width, 26);
        if (over) hovered = id;
        float h = context.animate(hovers[id], over ? 1 : 0, 1.4f);
        float press = context.spring(presses[id], 0, 600, 14);
        float s = 1 + h * 0.04f - press * 0.06f;
        r.push();
        r.translate(bx + width / 2, by + 13);
        r.scale(s, s);
        r.translate(-(bx + width / 2), -(by + 13));
        r.rect(bx, by, width, 26, 13, Color.lerp(0x14FFFFFF, 0x2EFFFFFF, h));
        r.centeredText(Theme.MEDIUM, text, bx + width / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, by + 13), Theme.LABEL_SIZE, Theme.TEXT);
        r.pop();
    }

    void togglePlayback() {
        if (useClassic()) {
            classic.togglePlayback();
            return;
        }
        presses[H_PLAY].kick(6);
        MusicPlayer player = MusicPlayer.get();
        if (!player.active() && MediaSession.get().track() == null) {
            Station station = YandexMusic.get().available() ? Station.WAVE : Station.MIX;
            startStation(station, java.util.Arrays.asList(STATIONS).indexOf(station));
            return;
        }
        MediaSession.get().togglePlayback();
    }
}
