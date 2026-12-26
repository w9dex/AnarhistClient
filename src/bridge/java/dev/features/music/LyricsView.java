package dev.features.music;

import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.Font;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class LyricsView {
    private static final Font FONT = Theme.BOLD;
    private static final float SIZE = 16;
    private static final float ROW_GAP = 3;
    private static final float LINE_GAP = 14;
    private static final float HEADER = 30;
    private static final float FOCUS_AT = 0.3f;
    private static final float RESTING_SCALE = 0.88f;
    private static final long MANUAL_HOLD_MS = 2500;
    private static final int DIM = 0x59FFFFFF;
    private static final int UNSUNG = 0x4DFFFFFF;

    private record Word(String text, float x, float width, int from, int to) {
    }

    private record Row(List<Word> words) {
    }

    private record Layout(List<Row> rows, float height, int chars) {
    }

    private Lyrics.@Nullable Song laidOut;
    private float laidWidth;
    private List<Layout> layouts = List.of();
    private float[] tops = new float[0];
    private float[] focus = new float[0];
    private final Animation shown = new Animation(0);
    private float scroll;
    private float manual;
    private long manualAt;
    private int hoveredLine = -1;
    private final LyricsBeat beat = new LyricsBeat();

    int hoveredLine() {
        return hoveredLine;
    }

    void scrollBy(float amount) {
        manual -= amount;
        manualAt = System.currentTimeMillis();
    }

    long lineStart(int index) {
        return laidOut == null || index < 0 || index >= laidOut.lines().size() ? -1 : laidOut.lines().get(index).startMs();
    }

    void render(GuiContext context, Renderer2D r, Theme theme, MediaSession.@Nullable Track track, float left, float top, float width, float height,
                float appear, boolean hover) {
        Lyrics.Song song = Lyrics.get().song(track);
        float in = Animation.easeOutCubic(context.animate(shown, song.state() == Lyrics.State.SYNCED || song.state() == Lyrics.State.PLAIN ? 1 : 0, 0.8f));
        renderHeader(r, song, left, top, width, appear);
        hoveredLine = -1;
        float bodyTop = top + HEADER;
        float bodyHeight = height - HEADER;
        if (song.lines().isEmpty()) {
            renderEmpty(context, r, song.state(), left + width / 2, bodyTop + bodyHeight * 0.42f, appear);
            return;
        }
        layout(song, width);
        long position = track == null ? 0 : track.position() + Lyrics.LEAD_MS;
        int current = Lyrics.lineAt(song, position);
        float target = current < 0 ? 0 : tops[current] + layouts.get(current).height() / 2 - bodyHeight * FOCUS_AT;
        if (System.currentTimeMillis() - manualAt > MANUAL_HOLD_MS) manual *= (float) Math.exp(-context.delta * 4);
        float follow = 1 - (float) Math.exp(-context.delta * 7);
        scroll += (target - scroll) * follow;
        float maxScroll = Math.max(0, tops[tops.length - 1] + layouts.getLast().height() - bodyHeight * 0.6f);
        float offset = Math.clamp(scroll + manual, -bodyHeight * FOCUS_AT, maxScroll);

        float currentSung = Lyrics.sung(song, current, position);
        int word = current < 0 ? -1 : Lyrics.wordAt(song.lines().get(current).text(), currentSung);
        float pulseNow = beat.update(context.delta, current, word, currentSung < 1);

        r.pushClip(left - 8, bodyTop, width + 16, bodyHeight);
        r.pushAlpha(Math.min(appear, in));
        float settle = 1 - (float) Math.exp(-context.delta * 10);
        for (int i = 0; i < layouts.size(); i++) {
            focus[i] += ((i == current ? 1 : 0) - focus[i]) * settle;
            float lineTop = bodyTop + tops[i] - offset;
            Layout line = layouts.get(i);
            if (lineTop + line.height() < bodyTop - 40 || lineTop > bodyTop + bodyHeight + 40) continue;
            float center = lineTop + line.height() / 2;
            float distance = Math.abs(center - (bodyTop + bodyHeight * FOCUS_AT)) / bodyHeight;
            float fade = Math.clamp(1.15f - distance * 1.3f, 0.12f, 1);
            boolean over = hover && song.state() == Lyrics.State.SYNCED && context.isHovered(left, lineTop - LINE_GAP / 2, width, line.height() + LINE_GAP);
            if (over) hoveredLine = i;
            float sung = i < current ? 1 : i > current ? 0 : currentSung;
            float pulse = i == current ? pulseNow : 0;
            drawLine(r, theme, line, left, lineTop, focus[i], sung, fade, pulse, over, song.state() == Lyrics.State.PLAIN);
        }
        r.popAlpha();
        r.popClip();
    }

    private void renderHeader(Renderer2D r, Lyrics.Song song, float left, float top, float width, float appear) {
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.1f, 0.5f));
        float centerY = top + 10;
        r.pushAlpha(in);
        r.text(Theme.MEDIUM, Lang.tr("Lyrics"), left, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE + 1, centerY), Theme.LABEL_SIZE + 1, Theme.TEXT);
        String note = switch (song.state()) {
            case SYNCED -> Lang.tr("Synced · LRCLIB");
            case PLAIN -> Lang.tr("Not synced · LRCLIB");
            default -> "";
        };
        if (!note.isEmpty()) {
            float noteWidth = Theme.REGULAR.width(note, Theme.HINT_SIZE + 1);
            r.text(Theme.REGULAR, note, left + width - noteWidth, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE + 1, centerY), Theme.HINT_SIZE + 1, Theme.MUTED);
        }
        r.popAlpha();
    }

    private void renderEmpty(GuiContext context, Renderer2D r, Lyrics.State state, float centerX, float centerY, float appear) {
        r.pushAlpha(Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f)));
        String title;
        String hint;
        switch (state) {
            case LOADING -> {
                float start = context.time * 360;
                Icons.arc(r, centerX, centerY - 26, 10, start, start + 260, 2, Theme.LABEL);
                title = Lang.tr("Looking for the lyrics");
                hint = "";
            }
            case MISSING -> {
                title = Lang.tr("No lyrics for this track");
                hint = Lang.tr("Instrumentals and rare tracks often have none");
            }
            default -> {
                title = Lang.tr("Nothing playing");
                hint = Lang.tr("Play a track and its lyrics show up here");
            }
        }
        r.centeredText(Theme.MEDIUM, title, centerX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE + 2, centerY), Theme.LABEL_SIZE + 2, Theme.TEXT);
        if (!hint.isEmpty()) {
            r.centeredText(Theme.REGULAR, hint, centerX, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE + 1, centerY + 20), Theme.HINT_SIZE + 1, Theme.MUTED);
        }
        r.popAlpha();
    }

    private void drawLine(Renderer2D r, Theme theme, Layout line, float left, float top, float focused, float sung, float fade, float pulse,
                          boolean over, boolean plain) {
        float scale = RESTING_SCALE + (1 - RESTING_SCALE) * Animation.easeOutCubic(focused) + 0.03f * pulse * focused;
        float rowHeight = FONT.lineHeight(SIZE) + ROW_GAP;
        float fill = sung * line.chars();
        float baseAlpha = plain ? 0.8f : fade * (0.55f + 0.45f * focused) + (over ? 0.15f : 0);
        r.push();
        r.translate(left, top);
        r.scale(scale, scale);
        r.translate(-left, -top);
        for (int rowIndex = 0; rowIndex < line.rows().size(); rowIndex++) {
            float rowTop = top + rowIndex * rowHeight;
            float textY = Theme.textY(FONT, SIZE, rowTop + rowHeight / 2);
            for (Word word : line.rows().get(rowIndex).words()) {
                float wordFill = plain ? 1 : Math.clamp((fill - word.from()) / Math.max(1, word.to() - word.from()), 0, 1);
                float singing = wordFill > 0 && wordFill < 1 ? (float) Math.sin(Math.PI * wordFill) : 0;
                float lift = -(1.6f * singing + 1.2f * pulse * singing) * focused;
                int unsung = focused > 0.01f ? Color.lerp(DIM, UNSUNG, focused) : DIM;
                int bright = Color.lerp(Theme.TEXT, theme.accent, 0.35f * singing * focused);
                float wx = left + word.x();
                r.text(FONT, word.text(), wx, textY + lift, SIZE, Color.multiplyAlpha(unsung, baseAlpha));
                if (wordFill <= 0) continue;
                r.pushClip(wx - 1, rowTop - 4, word.width() * wordFill + 1, rowHeight + 8);
                r.text(FONT, word.text(), wx, textY + lift, SIZE, Color.multiplyAlpha(bright, baseAlpha * (plain ? 1 : 0.35f + 0.65f * focused)));
                r.popClip();
            }
        }
        r.pop();
    }

    static void drawTag(Renderer2D r, Theme theme, float right, float top, float shown, boolean open) {
        if (shown <= 0.01f) return;
        String label = Lang.tr(open ? "Hide lyrics" : "Lyrics");
        float size = Theme.HINT_SIZE + 1;
        float width = Theme.MEDIUM.width(label, size) + 34;
        float tagX = right - width;
        float tagY = top - (1 - shown) * 4;
        int ink = open ? theme.onAccent() : Theme.TEXT;
        r.pushAlpha(shown);
        r.rect(tagX, tagY, width, 24, 12, open ? Color.multiplyAlpha(theme.accent, 0.9f) : 0xB3000000);
        r.icon(IconFont.MUSIC, tagX + 14, tagY + 12.5f, 10, ink);
        r.text(Theme.MEDIUM, label, tagX + 25, Theme.textY(Theme.MEDIUM, size, tagY + 12), size, ink);
        r.popAlpha();
    }

    private void layout(Lyrics.Song song, float width) {
        if (song == laidOut && width == laidWidth) return;
        laidOut = song;
        laidWidth = width;
        float rowHeight = FONT.lineHeight(SIZE) + ROW_GAP;
        float space = FONT.width(" ", SIZE);
        List<Layout> built = new ArrayList<>();
        tops = new float[song.lines().size()];
        float y = 0;
        for (int i = 0; i < song.lines().size(); i++) {
            List<Row> rows = new ArrayList<>();
            List<Word> row = new ArrayList<>();
            float x = 0;
            int chars = 0;
            String previous = "";
            for (String text : Lyrics.words(song.lines().get(i).text())) {
                float w = FONT.width(text, SIZE);
                // Ideographs are single characters, so they sit next to each other instead of a word apart.
                float gap = x > 0 ? Lyrics.ideographic(previous) && Lyrics.ideographic(text) ? SIZE * 0.04f : space : 0;
                if (x > 0 && x + gap + w > width) {
                    rows.add(new Row(List.copyOf(row)));
                    row.clear();
                    x = 0;
                    gap = 0;
                }
                row.add(new Word(text, x + gap, w, chars, chars + text.length()));
                x += gap + w;
                chars += text.length();
                previous = text;
            }
            if (!row.isEmpty()) rows.add(new Row(List.copyOf(row)));
            float height = Math.max(1, rows.size()) * rowHeight;
            built.add(new Layout(List.copyOf(rows), height, Math.max(1, chars)));
            tops[i] = y;
            y += height + LINE_GAP;
        }
        layouts = List.copyOf(built);
        focus = new float[layouts.size()];
        scroll = 0;
        manual = 0;
    }
}
