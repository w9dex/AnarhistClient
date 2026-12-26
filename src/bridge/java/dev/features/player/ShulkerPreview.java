package dev.features.player;

import dev.boot.Ruhtles;
import dev.ui.kit.Keys;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

public class ShulkerPreview extends Module {
    private static final int COLUMNS = 9;
    private static final int ROWS = 3;
    private static final int CELL = 18;
    private static final int PAD = 5;
    private static final int TITLE = 13;
    private static final int PLAIN = 0xFF976997;
    private static final long APPEAR_MS = 140;

    private final BooleanSetting shift = add(new BooleanSetting("Hold Shift", "Only show the contents while Shift is held", false));
    private final BooleanSetting tint = add(new BooleanSetting("Tint", "Tint the panel in the colour of the box", true));
    private final BooleanSetting name = add(new BooleanSetting("Name", "Show the name of the box above the grid", true));

    private ItemStack shown = ItemStack.EMPTY;
    private long shownAt;

    public ShulkerPreview() {
        super("ShulkerPreview", "Shows the contents of shulker boxes in their tooltip", Category.PLAYER);
    }

    private static ShulkerPreview instance() {
        return Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(ShulkerPreview.class);
    }

    public static boolean extract(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int mouseX, int mouseY) {
        ShulkerPreview self = instance();
        if (self == null || !self.isEnabled()) return false;
        if (stack.isEmpty()) {
            self.shown = ItemStack.EMPTY;
            return false;
        }
        if (!(stack.getItem() instanceof BlockItem block) || !(block.getBlock() instanceof ShulkerBoxBlock box)) {
            self.shown = ItemStack.EMPTY;
            return false;
        }
        if (self.shift.isEnabled() && !Keys.shiftDown()) {
            self.shown = ItemStack.EMPTY;
            return false;
        }
        self.draw(graphics, font, stack, box.getColor(), mouseX, mouseY);
        return true;
    }

    private void draw(GuiGraphicsExtractor g, Font font, ItemStack stack, DyeColor dye, int mouseX, int mouseY) {
        NonNullList<ItemStack> items = NonNullList.withSize(COLUMNS * ROWS, ItemStack.EMPTY);
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null) contents.copyInto(items);
        int filled = 0;
        for (ItemStack item : items) if (!item.isEmpty()) filled++;

        long now = System.currentTimeMillis();
        if (shown != stack) {
            shown = stack;
            shownAt = now;
        }
        float t = Mth.clamp((now - shownAt) / (float) APPEAR_MS, 0, 1);
        float c1 = 1.4f;
        float ease = 1 + (c1 + 1) * (float) Math.pow(t - 1, 3) + c1 * (float) Math.pow(t - 1, 2);
        float scale = 0.9f + 0.1f * ease;
        float fade = Math.min(1, t * 1.6f);

        int header = name.isEnabled() ? TITLE : 0;
        int width = COLUMNS * CELL + PAD * 2;
        int height = ROWS * CELL + PAD * 2 + header;
        int x = mouseX + 12;
        int y = mouseY - 12;
        if (x + width > g.guiWidth() - 4) x = mouseX - 16 - width;
        if (y + height > g.guiHeight() - 4) y = g.guiHeight() - 4 - height;
        x = Math.max(4, x);
        y = Math.max(4, y);

        int color = (dye == null ? PLAIN : dye.getTextureDiffuseColor()) | 0xFF000000;
        int accent = tint.isEnabled() ? color : Theme.accentNow();
        int panel = Color.lerp(0xFF0C0C0E, accent, tint.isEnabled() ? 0.16f : 0.04f);
        int edge = Color.lerp(0xFF1C1C1F, accent, 0.5f);
        int cell = Color.withAlpha(Color.lerp(0xFFFFFFFF, accent, 0.35f), 0x16);

        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate(x + width / 2f, y + height / 2f);
        g.pose().scale(scale, scale);
        g.pose().translate(-width / 2f, -height / 2f);

        roundRect(g, -2, -1, width + 4, height + 4, 9, Color.multiplyAlpha(0x50000000, fade));
        roundRect(g, 0, 0, width, height, 7, Color.multiplyAlpha(edge, fade));
        float px = 1f / Minecraft.getInstance().getWindow().getGuiScale();
        roundRect(g, px, px, width - px * 2, height - px * 2, 7 - px, Color.multiplyAlpha(panel, fade));
        g.fillGradient(PAD, 1, width - PAD, header + PAD, Color.withAlpha(accent, (int) (0x30 * fade)), 0);

        if (header > 0) {
            String title = stack.getHoverName().getString();
            String count = filled + "/" + items.size();
            int countWidth = font.width(count);
            String cut = font.plainSubstrByWidth(title, width - PAD * 2 - countWidth - 8);
            if (cut.length() < title.length()) cut = font.plainSubstrByWidth(title, width - PAD * 2 - countWidth - 8 - font.width("...")) + "...";
            g.text(font, cut, PAD + 1, PAD, Color.multiplyAlpha(0xFFFFFFFF, fade), true);
            g.text(font, count, width - PAD - countWidth, PAD, Color.multiplyAlpha(filled == 0 ? 0x66FFFFFF : 0xA6FFFFFF, fade), false);
        }

        int gridY = PAD + header;
        for (int i = 0; i < items.size(); i++) {
            int cx = PAD + (i % COLUMNS) * CELL;
            int cy = gridY + (i / COLUMNS) * CELL;
            roundRect(g, cx + 0.5f, cy + 0.5f, CELL - 1, CELL - 1, 3, Color.multiplyAlpha(cell, fade));
        }
        if (fade >= 0.5f) {
            for (int i = 0; i < items.size(); i++) {
                ItemStack item = items.get(i);
                if (item.isEmpty()) continue;
                int cx = PAD + (i % COLUMNS) * CELL + 1;
                int cy = gridY + (i / COLUMNS) * CELL + 1;
                g.item(item, cx, cy);
                g.itemDecorations(font, item, cx, cy);
            }
        }
        if (filled == 0) {
            String empty = Lang.tr("Empty");
            g.text(font, empty, width / 2 - font.width(empty) / 2, gridY + ROWS * CELL / 2 - 4, Color.multiplyAlpha(0x8CFFFFFF, fade), false);
        }
        g.pose().popMatrix();
    }

    private static void roundRect(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int color) {
        if (Color.alpha(color) == 0 || w <= 0 || h <= 0) return;
        float s = Minecraft.getInstance().getWindow().getGuiScale();
        g.pose().pushMatrix();
        g.pose().scale(1 / s, 1 / s);
        int x0 = Math.round(x * s);
        int y0 = Math.round(y * s);
        int pw = Math.round(w * s);
        int ph = Math.round(h * s);
        float pr = Math.min(r * s, Math.min(pw, ph) / 2f);
        int band = (int) Math.ceil(pr);
        if (ph - band * 2 > 0) g.fill(x0, y0 + band, x0 + pw, y0 + ph - band, color);
        for (int j = 0; j < Math.min(band, (ph + 1) / 2); j++) {
            float dy = pr - (j + 0.5f);
            float inset = dy <= 0 ? 0 : pr - (float) Math.sqrt(Math.max(0, pr * pr - dy * dy));
            int full = (int) Math.ceil(inset);
            int edge = Color.multiplyAlpha(color, full - inset);
            int top = y0 + j;
            int bottom = y0 + ph - 1 - j;
            g.fill(x0 + full, top, x0 + pw - full, top + 1, color);
            if (bottom != top) g.fill(x0 + full, bottom, x0 + pw - full, bottom + 1, color);
            if (full > 0 && Color.alpha(edge) > 2) {
                g.fill(x0 + full - 1, top, x0 + full, top + 1, edge);
                g.fill(x0 + pw - full, top, x0 + pw - full + 1, top + 1, edge);
                if (bottom != top) {
                    g.fill(x0 + full - 1, bottom, x0 + full, bottom + 1, edge);
                    g.fill(x0 + pw - full, bottom, x0 + pw - full + 1, bottom + 1, edge);
                }
            }
        }
        g.pose().popMatrix();
    }
}
