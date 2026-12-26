package dev.ui.clickgui;

import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.ui.kit.Animation;
import dev.ui.kit.TextSwap;
import com.mojang.blaze3d.platform.InputConstants;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class MenuPopover implements Popover {
    record Item(String label, @Nullable String detail, boolean checked, boolean enabled, @Nullable String confirm, boolean keepOpen,
                @Nullable Runnable action) {
        static Item of(String label, Runnable action) {
            return new Item(label, null, false, true, null, false, action);
        }

        static Item separator() {
            return new Item("", null, false, false, null, false, null);
        }

        boolean isSeparator() {
            return action == null && label.isEmpty();
        }

        Item detail(@Nullable String text) {
            return new Item(label, text, checked, enabled, confirm, keepOpen, action);
        }

        Item checked(boolean value) {
            return new Item(label, detail, value, enabled, confirm, keepOpen, action);
        }

        Item enabled(boolean value) {
            return new Item(label, detail, checked, value, confirm, keepOpen, action);
        }

        Item confirm(String text) {
            return new Item(label, detail, checked, enabled, text, keepOpen, action);
        }
    }

    private static final float MIN_WIDTH = 190;
    private static final float MAX_WIDTH = 260;
    private static final float PADDING = 10;
    private static final float TITLE = 24;
    private static final float ROW = ConfigCard.ROW_HEIGHT;
    private static final float SEPARATOR = 9;
    private static final float RADIUS = 8;
    private static final long CONFIRM_MS = 3000;

    private final Object owner;
    private final String title;
    private final List<Item> items;
    private final List<Animation> hovers = new ArrayList<>();
    private final List<Animation> confirms = new ArrayList<>();
    private final List<TextSwap> labels = new ArrayList<>();
    private final Spring nudge = new Spring(0);
    private final float anchorX;
    private final float anchorY;
    private final @Nullable String empty;
    private @Nullable PopoverHost host;
    private int pending = -1;
    private long pendingAt;
    private float x;
    private float y;
    private float width;
    private float height;

    MenuPopover(Object owner, String title, List<Item> items, float anchorX, float anchorY, @Nullable String empty) {
        this.owner = owner;
        this.title = title;
        this.items = items;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.empty = empty;
        for (int i = 0; i < items.size(); i++) {
            hovers.add(new Animation(0));
            confirms.add(new Animation(0));
            labels.add(new TextSwap());
        }
    }

    @Override
    public Object owner() {
        return owner;
    }

    private float top() {
        return title.isEmpty() ? PADDING - 4 : TITLE;
    }

    private float rowsHeight() {
        if (items.isEmpty()) return empty == null ? 0 : ROW;
        float h = 0;
        for (Item item : items) h += item.isSeparator() ? SEPARATOR : ROW;
        return h;
    }

    private float measure() {
        float widest = title.isEmpty() ? 0 : Theme.MEDIUM.width(title, Theme.LABEL_SIZE) + PADDING * 2 + 4;
        for (Item item : items) {
            float label = Theme.MEDIUM.width(item.label(), Theme.LABEL_SIZE);
            if (item.confirm() != null) label = Math.max(label, Theme.MEDIUM.width(item.confirm(), Theme.LABEL_SIZE));
            float w = label
                + (item.detail() == null ? 0 : Theme.REGULAR.width(item.detail(), Theme.DESCRIPTION_SIZE) + 12)
                + (item.checked() ? 18 : 0) + PADDING * 2 + 8;
            widest = Math.max(widest, w);
        }
        if (items.isEmpty() && empty != null) widest = Math.max(widest, Theme.REGULAR.width(empty, Theme.DESCRIPTION_SIZE) + PADDING * 2 + 8);
        return Math.clamp(widest, MIN_WIDTH, MAX_WIDTH);
    }

    @Override
    public void render(GuiContext context, float open) {
        Renderer2D r = context.renderer;
        host = context.popovers;
        if (pending >= 0 && System.currentTimeMillis() - pendingAt > CONFIRM_MS) pending = -1;
        width = measure();
        height = top() + rowsHeight() + PADDING - 4;
        x = Math.min(anchorX + 8, context.screenWidth - width - 6);
        y = Math.max(6, Math.min(anchorY - 10, context.screenHeight - height - 6));

        float eased = Animation.easeOutCubic(open);
        float grow = Animation.easeOutBack(open);
        r.pushAlpha(Math.min(1, open * 1.8f));
        r.push();
        float scale = 0.85f + 0.15f * grow;
        float pivotX = Math.clamp(anchorX, x, x + width);
        float pivotY = Math.clamp(anchorY, y, y + height);
        r.translate(pivotX, pivotY);
        r.scale(scale, scale);
        r.translate(-pivotX, -pivotY);
        r.shadow(x, y + 6, width, height, RADIUS, 18, Color.multiplyAlpha(0xB0000000, eased));
        r.rect(x, y, width, height, RADIUS, Theme.POPOVER);
        if (!title.isEmpty()) {
            r.text(Theme.MEDIUM, Theme.MEDIUM.trim(title, Theme.LABEL_SIZE, width - PADDING * 2 - 4), x + PADDING + 2,
                Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + TITLE / 2 + 1), Theme.LABEL_SIZE, Theme.TEXT);
        }

        float rowY = y + top();
        if (items.isEmpty() && empty != null) {
            r.text(Theme.REGULAR, empty, x + PADDING + 2, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, rowY + ROW / 2), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }
        boolean allowed = context.hoverAllowed && open > 0.9f;
        float shake = context.spring(nudge, 0, 700, 12);
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (item.isSeparator()) {
                r.rect(x + PADDING, rowY + SEPARATOR / 2 - 0.5f, width - PADDING * 2, 1, Theme.CARD_BORDER);
                rowY += SEPARATOR;
                continue;
            }
            float shown = Animation.easeOutCubic(Animation.stagger(open, 0.1f + i * 0.05f, 0.5f));
            boolean over = allowed && item.enabled() && context.mouseX >= x + 4 && context.mouseX < x + width - 4 && context.mouseY >= rowY && context.mouseY < rowY + ROW;
            float hover = context.animate(hovers.get(i), over ? 1 : 0, 1.3f);
            boolean confirming = pending == i;
            float asking = context.animate(confirms.get(i), confirming ? 1 : 0, 1.5f);
            r.push();
            r.translate((1 - shown) * 8 + (confirming ? shake : 0), 0);
            r.pushAlpha(shown);
            if (hover > 0.01f) r.rect(x + 4, rowY + 1, width - 8, ROW - 2, 7, Color.multiplyAlpha(0x08FFFFFF, hover));
            if (asking > 0.01f) r.rect(x + 4, rowY + 1, width - 8, ROW - 2, 7, Color.multiplyAlpha(Theme.ERROR, 0.08f * asking));
            float centerY = rowY + ROW / 2;
            int color;
            if (!item.enabled()) color = Theme.MUTED;
            else color = Color.lerp(Color.lerp(item.checked() ? Theme.TEXT : Theme.LABEL, Theme.TEXT, hover), Theme.ERROR, asking);
            String label = confirming && item.confirm() != null ? item.confirm() : item.label();
            float textX = x + PADDING + 2 + hover * 2;
            float right = x + width - PADDING - 2;
            if (item.checked()) {
                Icons.check(r, right - 5, centerY, 12, 1, context.theme.accent);
                right -= 18;
            }
            if (item.detail() != null && asking < 0.99f) {
                float detailWidth = Theme.REGULAR.width(item.detail(), Theme.DESCRIPTION_SIZE);
                r.text(Theme.REGULAR, item.detail(), right - detailWidth + asking * 6, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, centerY), Theme.DESCRIPTION_SIZE,
                    Color.multiplyAlpha(Theme.MUTED, 1 - asking));
                if (!confirming) right -= detailWidth + 10;
            }
            String shownLabel = Theme.MEDIUM.trim(label, Theme.LABEL_SIZE, right - textX);
            if (shownLabel.length() < label.length()) shownLabel = shownLabel.stripTrailing() + "…";
            TextSwap swap = labels.get(i);
            swap.update(shownLabel, context.delta);
            swap.draw(r, Theme.MEDIUM, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, color, 0);
            r.popAlpha();
            r.pop();
            rowY += ROW;
        }
        r.pop();
        r.popAlpha();
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return true;
        float rowY = y + top();
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            float rowHeight = item.isSeparator() ? SEPARATOR : ROW;
            if (mouseY >= rowY && mouseY < rowY + rowHeight) {
                if (item.isSeparator() || !item.enabled() || item.action() == null) return true;
                if (item.confirm() != null && pending != i) {
                    pending = i;
                    pendingAt = System.currentTimeMillis();
                    nudge.kick(60);
                    return true;
                }
                pending = -1;
                if (!item.keepOpen() && host != null) host.close();
                item.action().run();
                return true;
            }
            rowY += rowHeight;
        }
        return true;
    }

    @Override
    public boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }
}
