package dev.features.music;

import dev.core.event.bus.EventHandler;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.Font;
import dev.gfx.world.Projector;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class FloatingLyrics extends Module {
    private static final Font FONT = Theme.BOLD;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private static final String SCREEN = "Screen";
    private static final String WORLD = "World";

    // Screen mode: everything in pixels.
    private static final float BASE_SIZE = 13;
    private static final float SCREEN_ROW_GAP = 1.4f;
    private static final float ROW_FRACTION = 0.42f;

    // World mode: everything in blocks.
    private static final float LINE_HEIGHT = 0.3f;
    private static final float MAX_ROW = 4.2f;
    private static final float WORLD_ROW_GAP = 1.25f;

    private static final float SPACE = 0.32f;
    private static final float WIDE_SPACE = 0.04f;
    private static final float LEAVE_SECONDS = 1.3f;
    private static final float STAGGER = 0.045f;
    private static final float POP_SECONDS = 0.28f;
    private static final int MAX_LEAVING = 3;

    private final ModeSetting mode = add(new ModeSetting("Mode",
        "Screen: the words float in the middle of your screen. World: they hang in the air in front of you, where you were looking when the line started",
        SCREEN, List.of(SCREEN, WORLD)));
    private final NumberSetting height = add(new NumberSetting("Height", "Where on the screen the words float, from the top to the bottom", 0.5, 0.15, 0.85, 0.01)
        .visibleWhen(() -> mode.is(SCREEN)));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far in front of you a new line appears, in blocks", 4, 2, 8, 0.5)
        .visibleWhen(() -> mode.is(WORLD)));
    private final NumberSetting size = add(new NumberSetting("Size", "How big the floating words are", 1, 0.5, 2, 0.05));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "A soft light in the theme color around the sung words", true));

    private static final class Word {
        final String text;
        final float x;
        final float y;
        final float width;
        final float phase;
        long litAt = -1;

        Word(String text, float x, float y, float width, float phase) {
            this.text = text;
            this.x = x;
            this.y = y;
            this.width = width;
            this.phase = phase;
        }
    }

    /** A laid out line. In screen mode the words sit in pixels around the middle of the screen, in world mode in blocks around {@code anchor}. */
    private static final class Phrase {
        final int line;
        final List<Word> words;
        final float unit;
        final boolean world;
        final @Nullable Vec3 anchor;
        final @Nullable Vec3 right;
        final long born;
        long leftAt = -1;

        Phrase(int line, List<Word> words, float unit, boolean world, @Nullable Vec3 anchor, @Nullable Vec3 right, long born) {
            this.line = line;
            this.words = words;
            this.unit = unit;
            this.world = world;
            this.anchor = anchor;
            this.right = right;
            this.born = born;
        }
    }

    private final List<Phrase> leaving = new ArrayList<>();
    private final LyricsBeat beat = new LyricsBeat();
    private final float[] point = new float[3];
    private final float[] top = new float[3];
    private @Nullable Phrase current;
    private long lastFrame;

    public FloatingLyrics() {
        super("FloatingLyrics", "The lines of the playing song float in front of you and light up word by word", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        current = null;
        leaving.clear();
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        long nano = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((nano - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = nano;
        if (mc.player == null || mc.level == null || mc.gui.hud.isHidden()) return;

        Renderer2D r = event.renderer;
        boolean world = mode.is(WORLD);
        // The two modes lay a line out in different units, so lines from the mode just left cannot keep animating.
        if (current != null && current.world != world) current = null;
        if (!leaving.isEmpty() && leaving.getFirst().world != world) leaving.clear();

        MediaSession.Track track = MediaSession.get().track();
        Lyrics.Song song = Lyrics.get().song(track);
        long position = track == null ? 0 : track.position() + Lyrics.LEAD_MS;
        int line = track == null ? -1 : Lyrics.lineAt(song, position);
        long now = System.currentTimeMillis();
        if (current == null ? line >= 0 : current.line != line) {
            if (current != null) leave(current, now);
            current = line >= 0 ? spawn(mc, r, song.lines().get(line).text(), line, world, now) : null;
        }

        float sung = current == null ? 0 : Lyrics.sung(song, current.line, position);
        int word = current == null ? -1 : Lyrics.wordAt(song.lines().get(current.line).text(), sung);
        float pulse = beat.update(delta, line, word, sung < 1);
        if (current != null) light(current, sung, now);

        int accent = Theme.accentNow();
        for (Iterator<Phrase> iterator = leaving.iterator(); iterator.hasNext(); ) {
            Phrase phrase = iterator.next();
            float gone = (now - phrase.leftAt) / 1000f / LEAVE_SECONDS;
            if (gone >= 1) {
                iterator.remove();
                continue;
            }
            draw(r, phrase, now, 0, gone, accent);
        }
        if (current != null) draw(r, current, now, pulse, 0, accent);
    }

    private Phrase spawn(Minecraft mc, Renderer2D r, String text, int line, boolean world, long now) {
        if (!world) {
            float px = BASE_SIZE * size.getFloat();
            return new Phrase(line, layout(text, px, r.width() * ROW_FRACTION, SCREEN_ROW_GAP, true), px, false, null, null, now);
        }

        float scale = size.getFloat();
        Vec3 look = mc.player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1.0e-4 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 right = flat.cross(UP).normalize();
        double side = (ThreadLocalRandom.current().nextDouble() - 0.5) * 1.2;
        Vec3 anchor = Projector.cameraPos().add(flat.scale(distance.get())).add(0, 0.25 + look.y * distance.get() * 0.6, 0).add(right.scale(side));
        return new Phrase(line, layout(text, LINE_HEIGHT * scale, MAX_ROW * scale, WORLD_ROW_GAP, false), LINE_HEIGHT * scale, true, anchor, right, now);
    }

    private void leave(Phrase phrase, long now) {
        phrase.leftAt = now;
        for (Word word : phrase.words) if (word.litAt < 0) word.litAt = now;
        leaving.add(phrase);
        while (leaving.size() > MAX_LEAVING) leaving.removeFirst();
    }

    /**
     * Wraps a line into rows and centres them around the origin. {@code unit} is one line of text, in whatever the mode
     * measures in; {@code downward} tells whether later rows go down the screen or up into the sky.
     */
    private static List<Word> layout(String text, float unit, float maxRow, float rowGap, boolean downward) {
        float space = unit * SPACE;
        List<List<Word>> rows = new ArrayList<>();
        List<Word> row = new ArrayList<>();
        float used = 0;
        int index = 0;
        boolean previousWide = false;
        for (String part : Lyrics.words(text)) {
            float width = FONT.width(part, unit);
            boolean wide = Lyrics.ideographic(part);
            // Ideographs are single characters, so they sit next to each other instead of a word apart.
            float gap = row.isEmpty() ? 0 : wide && previousWide ? unit * WIDE_SPACE : space;
            if (!row.isEmpty() && used + gap + width > maxRow) {
                rows.add(row);
                row = new ArrayList<>();
                used = 0;
                gap = 0;
            }
            row.add(new Word(part, used + gap + width / 2, 0, width, index++ * 0.7f));
            used += gap + width;
            previousWide = wide;
        }
        if (!row.isEmpty()) rows.add(row);
        List<Word> placed = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            List<Word> words = rows.get(i);
            Word last = words.getLast();
            float rowWidth = last.x + last.width / 2;
            float y = (i - (rows.size() - 1) / 2f) * unit * rowGap * (downward ? 1 : -1);
            for (Word word : words) placed.add(new Word(word.text, word.x - rowWidth / 2, y, word.width, word.phase));
        }
        return placed;
    }

    private static void light(Phrase phrase, float sung, long now) {
        int letters = 0;
        for (Word word : phrase.words) letters += word.text.length();
        float fill = sung * letters;
        int seen = 0;
        for (Word word : phrase.words) {
            if (word.litAt < 0 && fill > seen) word.litAt = now;
            seen += word.text.length();
        }
    }

    private void draw(Renderer2D r, Phrase phrase, long now, float pulse, float gone, int accent) {
        if (phrase.world && (phrase.anchor == null || phrase.right == null)) return;
        float age = (now - phrase.born) / 1000f;
        float time = now / 1000f;
        float centerX = r.width() / 2;
        float centerY = r.height() * height.getFloat();
        float fadeOut = 1 - Animation.easeInOutCubic(gone);
        float lift = Animation.easeInOutCubic(gone);
        for (int i = 0; i < phrase.words.size(); i++) {
            Word word = phrase.words.get(i);
            float enter = Animation.easeOutCubic(Animation.clamp01((age - i * STAGGER) / 0.5f));
            if (enter <= 0.01f) continue;
            float lit = word.litAt < 0 ? 0 : Animation.clamp01((now - word.litAt) / 1000f / POP_SECONDS);
            float pop = word.litAt < 0 ? 0 : Animation.easeOutBack(lit);
            float grow = (0.85f + 0.15f * (word.litAt < 0 ? 0 : Math.min(pop, 1.2f))) * (1 + 0.06f * pulse) * (1 - 0.25f * lift);
            float alpha = enter * fadeOut * (word.litAt < 0 ? 0.32f : 0.32f + 0.68f * lit);

            float x;
            float y;
            float px;
            float tilt;
            if (phrase.world) {
                double scale = phrase.unit / LINE_HEIGHT;
                double bob = Math.sin(time * 1.6 + word.phase) * 0.03 * scale;
                double spread = 1 + 0.45 * lift;
                double rise = (1 - enter) * -0.25 * scale + bob + lift * (0.9 + 0.15 * Math.sin(word.phase * 3)) * scale;
                Vec3 at = phrase.anchor.add(phrase.right.scale(word.x * spread)).add(0, word.y + rise, 0);
                if (!Projector.toScreen(at, point) || !Projector.toScreen(at.add(0, phrase.unit, 0), top)) continue;
                float pixels = Math.abs(point[1] - top[1]);
                if (pixels < 2) continue;
                x = point[0];
                y = point[1];
                px = pixels * grow;
                tilt = (float) Math.sin(time * 1.2 + word.phase) * 2.5f + (1 - enter) * 8;
            } else {
                float bob = (float) Math.sin(time * 1.6 + word.phase) * 0.1f * phrase.unit;
                float spread = 1 + 0.25f * lift;
                float rise = (1 - enter) * 0.8f * phrase.unit + bob - lift * (3.2f + 0.5f * (float) Math.sin(word.phase * 3)) * phrase.unit;
                x = centerX + word.x * spread;
                y = centerY + word.y + rise;
                px = phrase.unit * grow;
                tilt = (float) Math.sin(time * 1.2 + word.phase) * 1.6f + (1 - enter) * 5;
            }

            float wordWidth = FONT.width(word.text, px);
            float textY = Theme.textY(FONT, px, y);
            r.push();
            r.rotate(tilt, x, y);
            if (glow.isEnabled() && word.litAt >= 0) {
                float flash = 1 - lit;
                float strength = Math.clamp(0.4f + 0.6f * flash + 0.4f * pulse, 0, 1);
                r.text(FONT, word.text, x - wordWidth / 2, textY, px, Color.withAlpha(accent, alpha * strength * 0.85f), 0.24f, 0.3f);
            }
            r.text(FONT, word.text, x - wordWidth / 2, textY, px, Color.withAlpha(Color.lerp(0xFFFFFFFF, accent, 0.25f * (1 - lit)), alpha));
            r.pop();
        }
    }
}
