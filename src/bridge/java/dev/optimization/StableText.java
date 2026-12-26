package dev.optimization;

import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.jspecify.annotations.Nullable;

public final class StableText implements FormattedCharSequence {
    private static volatile int fontGeneration;

    private final FormattedCharSequence text;
    private volatile @Nullable Prepared prepared;

    private record Prepared(float x, float y, int color, boolean shadow, boolean includeEmpty, int background, int generation, Font.PreparedText glyphs) {
        boolean fits(float x, float y, int color, boolean shadow, boolean includeEmpty, int background) {
            return generation == fontGeneration && this.x == x && this.y == y && this.color == color && this.shadow == shadow
                && this.includeEmpty == includeEmpty && this.background == background;
        }
    }

    public StableText(FormattedCharSequence text) {
        this.text = text;
    }

    public static void fontsChanged() {
        fontGeneration++;
    }

    public Font.@Nullable PreparedText prepared(float x, float y, int color, boolean shadow, boolean includeEmpty, int background) {
        Prepared known = prepared;
        return known != null && known.fits(x, y, color, shadow, includeEmpty, background) ? known.glyphs : null;
    }

    public void prepared(float x, float y, int color, boolean shadow, boolean includeEmpty, int background, Font.PreparedText glyphs) {
        prepared = new Prepared(x, y, color, shadow, includeEmpty, background, fontGeneration, glyphs);
    }

    @Override
    public boolean accept(FormattedCharSink sink) {
        return text.accept(sink);
    }
}
