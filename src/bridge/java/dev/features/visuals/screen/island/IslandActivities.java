package dev.features.visuals.screen.island;

import dev.features.music.MediaSession;
import dev.features.music.MusicPlayer;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

import dev.features.visuals.screen.island.IslandActivity.Look;

import static dev.features.visuals.screen.island.IslandActivity.image;
import static dev.features.visuals.screen.island.IslandActivity.rect;
import static dev.features.visuals.screen.island.IslandActivity.text;

/** The client's island activities: the music that plays, your combat target and a module you toggled. */
public final class IslandActivities {
    private IslandActivities() {
    }

    static final int WHITE = 0xFFFFFFFF;
    static final int SECONDARY = 0xFF8E8E93;
    static final int TRACK = 0xFF3A3A3C;
    static final int GREEN = 0xFF30D158;
    static final int RED = 0xFFFF453A;
    static final int ORANGE = 0xFFFF9F0A;
    static final float COMPACT_ART = 23;
    static final float EXPANDED_ART = 52;
    static final float SENSOR_BOTTOM = 36.84f + 1.33f;

    private static String clip(dev.gfx.canvas.font.Font font, String text, float size, float max) {
        if (font.width(text, size) <= max) return text;
        String cut = text;
        while (cut.length() > 1 && font.width(cut + "…", size) > max) cut = cut.substring(0, cut.length() - 1);
        return cut + "…";
    }

    private static String time(long ms) {
        long seconds = Math.max(0, ms / 1000);
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** The waveform the phone shows for what is playing: capsules that follow the music. */
    static void waveform(Renderer2D r, float width, float height, int color, boolean playing, float time, Look look) {
        int bars = 6;
        float bar = width / (bars * 1.7f);
        float gap = (width - bar * bars) / (bars - 1);
        float[] levels = new float[bars];
        boolean real = false;
        MusicPlayer player = MusicPlayer.get();
        if (playing && player.current() != null) {
            float loud = player.levels(levels);
            real = loud > 0;
        }
        for (int i = 0; i < bars; i++) {
            float level;
            if (!playing) level = 0.12f;
            else if (real) level = Math.clamp(levels[i], 0.08f, 1);
            else level = 0.25f + 0.75f * Math.abs((float) (Math.sin(time * (4.1 + i * 1.37) + i * 1.9) * Math.sin(time * (2.3 + i * 0.71) + i)));
            float h = Math.max(bar, height * level);
            rect(r, -width / 2 + i * (bar + gap), -h / 2, bar, h, bar / 2, color, look);
        }
    }

    // ------------------------------------------------------------------------------------------ music

    public static final class Music implements IslandActivity {
        private final long start = System.currentTimeMillis();

        /** A track the game tests show instead of what is really playing. */
        public static MediaSession.@Nullable Track fake;

        public static MediaSession.@Nullable Track track() {
            return fake != null ? fake : MediaSession.get().track();
        }

        private float clock() {
            return (System.currentTimeMillis() - start) / 1000f;
        }

        private int accent() {
            return Theme.accentNow() | 0xFF000000;
        }

        @Override
        public String id() {
            MediaSession.Track track = track();
            return "music:" + (track == null ? "" : track.title() + "\u0000" + track.artist());
        }

        @Override
        public float leadingWidth() {
            return COMPACT_ART;
        }

        @Override
        public float trailingWidth() {
            return 22;
        }

        private void art(Renderer2D r, float size, float radius, Look look) {
            Identifier cover = MediaSession.get().cover();
            if (cover != null) image(r, cover, -size / 2, -size / 2, size, size, 0, 0, 1, 1, radius, look, true);
            else {
                rect(r, -size / 2, -size / 2, size, size, radius, 0xFF2C2C2E, look);
                text(r, Theme.BOLD, "♪", -size * 0.18f, 0, size * 0.55f, SECONDARY, look);
            }
        }

        @Override
        public void leading(Renderer2D r, Look look) {
            art(r, COMPACT_ART, 6, look);
        }

        @Override
        public void trailing(Renderer2D r, Look look) {
            MediaSession.Track track = track();
            waveform(r, 20, 15, accent(), track != null && track.playing(), clock(), look);
        }

        @Override
        public float expandedHeight() {
            return 18.18f + EXPANDED_ART + 12 + 16 + 18.35f;
        }

        @Override
        public List<Region> expanded(float width, float height) {
            float side = 18.5f;
            float top = 18.18f;
            float artCenter = top + EXPANDED_ART / 2;
            float textX = side + EXPANDED_ART + 12;
            float waveWidth = 26;
            float textWidth = width - textX - side - waveWidth - 10;
            float bottomY = top + EXPANDED_ART + 12 + 8;
            return List.of(
                new Region(side + EXPANDED_ART / 2, artCenter, (r, look) -> art(r, EXPANDED_ART, 13, look)),
                new Region(textX + textWidth / 2, (SENSOR_BOTTOM + top + EXPANDED_ART) / 2, (r, look) -> {
                    MediaSession.Track track = track();
                    if (track == null) return;
                    float x = -textWidth / 2;
                    text(r, Theme.BOLD, clip(Theme.BOLD, track.title(), 16, textWidth), x, -9, 16, WHITE, look);
                    text(r, Theme.MEDIUM, clip(Theme.MEDIUM, track.artist(), 14, textWidth), x, 9, 14, SECONDARY, look);
                }),
                new Region(width - side - waveWidth / 2, artCenter, (r, look) -> {
                    MediaSession.Track track = track();
                    waveform(r, waveWidth, 22, accent(), track != null && track.playing(), clock(), look);
                }),
                new Region(width / 2, bottomY, (r, look) -> {
                    MediaSession.Track track = track();
                    if (track == null) return;
                    float barX = -width / 2 + side + 38;
                    float barW = width - side * 2 - 76;
                    float progress = track.durationMs() > 0 ? Math.clamp(track.position() / (float) track.durationMs(), 0, 1) : 0;
                    String elapsed = time(track.position());
                    String left = "-" + time(Math.max(0, track.durationMs() - track.position()));
                    text(r, Theme.MEDIUM, elapsed, -width / 2 + side, 0, 11, SECONDARY, look);
                    text(r, Theme.MEDIUM, left, width / 2 - side - Theme.MEDIUM.width(left, 11), 0, 11, SECONDARY, look);
                    rect(r, barX, -3, barW, 6, 3, TRACK, look);
                    rect(r, barX, -3, Math.max(6, barW * progress), 6, 3, WHITE, look);
                }));
        }
    }

    // ----------------------------------------------------------------------------------------- target

    public static final class Target implements IslandActivity {
        private final LivingEntity entity;
        private float shownHealth = -1;

        public Target(LivingEntity entity) {
            this.entity = entity;
        }

        public LivingEntity entity() {
            return entity;
        }

        private float health() {
            return dev.features.visuals.esp.ScoreboardHealth.health(entity);
        }

        private float fraction() {
            float now = Math.clamp(health() / Math.max(1, entity.getMaxHealth()), 0, 1);
            if (shownHealth < 0) shownHealth = now;
            shownHealth += (now - shownHealth) * 0.18f;
            return shownHealth;
        }

        private int healthColor(float fraction) {
            return fraction > 0.5f ? Color.lerp(ORANGE, GREEN, (fraction - 0.5f) * 2) : Color.lerp(RED, ORANGE, fraction * 2);
        }

        private String hp() {
            return String.format(Locale.ROOT, "%.1f", health());
        }

        private @Nullable Identifier skin() {
            Minecraft mc = Minecraft.getInstance();
            if (!(entity instanceof Player player) || mc.getConnection() == null) return null;
            PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
            return info == null ? null : info.getSkin().body().texturePath();
        }

        private void head(Renderer2D r, float size, float radius, Look look) {
            Identifier skin = skin();
            if (skin != null) {
                image(r, skin, -size / 2, -size / 2, size, size, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, radius, look, false);
                image(r, skin, -size / 2, -size / 2, size, size, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, radius, look, false);
            } else {
                rect(r, -size / 2, -size / 2, size, size, radius, 0xFF2C2C2E, look);
                String letter = entity.getName().getString().substring(0, 1).toUpperCase(Locale.ROOT);
                text(r, Theme.BOLD, letter, -Theme.BOLD.width(letter, size * 0.5f) / 2, 0, size * 0.5f, WHITE, look);
            }
        }

        @Override
        public String id() {
            return "target:" + entity.getId();
        }

        @Override
        public float leadingWidth() {
            return COMPACT_ART;
        }

        @Override
        public float trailingWidth() {
            return Math.max(22, Theme.BOLD.width(hp(), 15));
        }

        @Override
        public void leading(Renderer2D r, Look look) {
            head(r, COMPACT_ART, 6, look);
        }

        @Override
        public void trailing(Renderer2D r, Look look) {
            String text = hp();
            float w = Theme.BOLD.width(text, 15);
            text(r, Theme.BOLD, text, -w / 2, 0, 15, healthColor(fraction()), look);
        }

        @Override
        public float expandedHeight() {
            return 18.18f + EXPANDED_ART + 12 + 10 + 18.35f;
        }

        @Override
        public List<Region> expanded(float width, float height) {
            float side = 18.5f;
            float top = 18.18f;
            float artCenter = top + EXPANDED_ART / 2;
            float textX = side + EXPANDED_ART + 12;
            float hpWidth = 64;
            float textWidth = width - textX - side - hpWidth - 8;
            float bottomY = top + EXPANDED_ART + 12 + 5;
            return List.of(
                new Region(side + EXPANDED_ART / 2, artCenter, (r, look) -> head(r, EXPANDED_ART, 13, look)),
                new Region(textX + textWidth / 2, (SENSOR_BOTTOM + top + EXPANDED_ART) / 2, (r, look) -> {
                    Minecraft mc = Minecraft.getInstance();
                    String name = dev.features.misc.StreamerMode.filter(entity.getName().getString());
                    String info = mc.player == null ? "" : String.format(Locale.ROOT, "%.1f m", mc.player.distanceTo(entity));
                    float x = -textWidth / 2;
                    text(r, Theme.BOLD, clip(Theme.BOLD, name, 16, textWidth), x, -9, 16, WHITE, look);
                    text(r, Theme.MEDIUM, info, x, 9, 14, SECONDARY, look);
                }),
                new Region(width - side - hpWidth / 2, artCenter, (r, look) -> {
                    String text = hp();
                    float w = Theme.BOLD.width(text, 26);
                    text(r, Theme.BOLD, text, hpWidth / 2 - w, 0, 26, healthColor(fraction()), look);
                }),
                new Region(width / 2, bottomY, (r, look) -> {
                    float f = fraction();
                    float barW = width - side * 2;
                    rect(r, -barW / 2, -4, barW, 8, 4, TRACK, look);
                    rect(r, -barW / 2, -4, Math.max(8, barW * f), 8, 4, healthColor(f), look);
                }));
        }
    }

    // ----------------------------------------------------------------------------------------- toggle

    public static final class Toggle implements IslandActivity {
        private final String name;
        private final boolean on;
        private final long at = System.currentTimeMillis();

        public Toggle(String name, boolean on) {
            this.name = name;
            this.on = on;
        }

        public long at() {
            return at;
        }

        @Override
        public String id() {
            return "toggle:" + name + on + at;
        }

        @Override
        public float leadingWidth() {
            return 30;
        }

        private String label() {
            return clip(Theme.BOLD, name, 14, 72);
        }

        @Override
        public float trailingWidth() {
            return Theme.BOLD.width(label(), 14);
        }

        /** A small switch: the knob slides over as it appears. */
        @Override
        public void leading(Renderer2D r, Look look) {
            float w = 30;
            float h = 18;
            float settle = Math.min(1, (System.currentTimeMillis() - at) / 260f);
            float eased = 1 - (1 - settle) * (1 - settle) * (1 - settle);
            float knob = on ? eased : 1 - eased;
            int track = Color.lerp(0xFF3A3A3C, GREEN, knob);
            rect(r, -w / 2, -h / 2, w, h, h / 2, track, look);
            float kx = -w / 2 + 2 + knob * (w - h);
            rect(r, kx, -h / 2 + 2, h - 4, h - 4, (h - 4) / 2, WHITE, look);
        }

        @Override
        public void trailing(Renderer2D r, Look look) {
            String text = label();
            float w = Theme.BOLD.width(text, 14);
            text(r, Theme.BOLD, text, -w / 2, 0, 14, on ? GREEN : SECONDARY, look);
        }

        @Override
        public float expandedHeight() {
            return 84;
        }

        @Override
        public List<Region> expanded(float width, float height) {
            return List.of(new Region(width / 2, height / 2, (r, look) -> trailing(r, look)));
        }
    }
}
