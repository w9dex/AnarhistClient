package dev.mixin.optimization.block;

import dev.optimization.LineWidths;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SignText.class)
public abstract class SignWidthsMixin implements LineWidths {
    @Unique
    private static final int LINES = 4;

    @Unique
    private final FormattedCharSequence[] ruhtles$measured = new FormattedCharSequence[LINES];
    @Unique
    private final int[] ruhtles$widths = new int[LINES];
    @Unique
    private int ruhtles$next;

    @Override
    public int ruhtles$width(FormattedCharSequence line) {
        for (int slot = 0; slot < LINES; slot++) {
            if (ruhtles$measured[slot] == line) return ruhtles$widths[slot];
        }
        return -1;
    }

    @Override
    public void ruhtles$width(FormattedCharSequence line, int width) {
        ruhtles$measured[ruhtles$next] = line;
        ruhtles$widths[ruhtles$next] = width;
        ruhtles$next = (ruhtles$next + 1) % LINES;
    }
}
