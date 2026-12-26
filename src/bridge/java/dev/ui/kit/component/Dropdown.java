package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.clickgui.Popover;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntConsumer;

final class Dropdown {
    static final float BOX_HEIGHT = 24;
    static final float MIN_WIDTH = 90;
    private static final float TEXT_PADDING = 12;
    private static final float CHEVRON_INSET = 14;

    private Dropdown() {
    }

    static float boxWidth(String text) {
        return Math.max(MIN_WIDTH, Theme.REGULAR.width(text, Theme.LABEL_SIZE) + TEXT_PADDING + CHEVRON_INSET + 12);
    }

    static void drawBox(Renderer2D r, float x, float y, float width, String text, float hover, float open, TextSwap swap, float delta) {
        r.rect(x, y, width, BOX_HEIGHT, 6, Color.lerp(Theme.FIELD, 0x17FFFFFF, Math.max(hover, open)));
        r.outline(x, y, width, BOX_HEIGHT, 6, 1, Color.lerp(Theme.FIELD_BORDER, 0x33FFFFFF, open));

        String shown = Theme.REGULAR.trim(text, Theme.LABEL_SIZE, width - TEXT_PADDING - CHEVRON_INSET - 8);
        if (shown.length() < text.length()) shown += "…";
        swap.update(shown, delta);
        boolean rolling = swap.progress() < 1;
        if (rolling) r.pushClip(x + 1, y + 1, width - 2, BOX_HEIGHT - 2);
        swap.draw(r, Theme.REGULAR, x + TEXT_PADDING, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, y + BOX_HEIGHT / 2), Theme.LABEL_SIZE, Theme.TEXT, 0);
        if (rolling) r.popClip();
        Icons.chevron(r, x + width - CHEVRON_INSET, y + BOX_HEIGHT / 2, 6, Animation.easeInOutCubic(open), Color.lerp(0x8CFFFFFF, Theme.TEXT, open));
    }

    static final class Menu implements Popover {
        private static final float ITEM_HEIGHT = 22;
        private static final float PADDING = 4;
        private static final float FADE = 14;
        private static final float MARGIN = 6;

        private final Object owner;
        private final List<String> options;
        private final IntPredicate selected;
        private final IntConsumer pick;
        private final boolean multiple;
        private final Anchor anchor;
        private final List<Animation> hovers = new ArrayList<>();
        private final List<Animation> checks = new ArrayList<>();
        private final Runnable close;

        private float x;
        private float y;
        private float width;
        private float height;
        private boolean above;
        private float contentHeight;
        private float scroll;
        private float scrollTarget;

        interface Anchor {
            float boxX();

            float boxY();

            float boxWidth();
        }

        Menu(Object owner, List<String> options, IntPredicate selected, IntConsumer pick, boolean multiple, Anchor anchor, Runnable close) {
            this.owner = owner;
            this.options = options;
            this.selected = selected;
            this.pick = pick;
            this.multiple = multiple;
            this.anchor = anchor;
            this.close = close;
            for (int i = 0; i < options.size(); i++) {
                hovers.add(new Animation(0));
                checks.add(new Animation(selected.test(i) ? 1 : 0));
            }
        }

        @Override
        public Object owner() {
            return owner;
        }

        @Override
        public void render(GuiContext context, float open) {
            Renderer2D r = context.renderer;
            width = Math.max(anchor.boxWidth(), widest() + (multiple ? 46 : 40));
            float natural = options.size() * ITEM_HEIGHT + PADDING * 2;
            x = anchor.boxX() + anchor.boxWidth() - width;
            float below = anchor.boxY() + BOX_HEIGHT + 4;
            float spaceBelow = context.screenHeight - MARGIN - below;
            float spaceAbove = anchor.boxY() - 4 - MARGIN;
            above = natural > spaceBelow && spaceAbove > spaceBelow;
            float room = Math.max(ITEM_HEIGHT * 3 + PADDING * 2, above ? spaceAbove : spaceBelow);
            boolean scrolls = natural > room;
            height = scrolls ? room : natural;
            // a scrolling list ends with padding as tall as the fade, so the last option clears it
            contentHeight = scrolls ? options.size() * ITEM_HEIGHT + PADDING + FADE : natural;
            float maxScroll = Math.max(0, contentHeight - height);
            scrollTarget = Math.clamp(scrollTarget, 0, maxScroll);
            scroll += (scrollTarget - scroll) * Math.min(1, context.delta * 18);
            if (Math.abs(scrollTarget - scroll) < 0.05f) scroll = scrollTarget;
            y = above ? anchor.boxY() - 4 - height : below;

            float eased = Animation.easeOutCubic(open);
            float shown = height * eased;
            float top = above ? y + height - shown : y;
            r.pushAlpha(Math.min(1, open * 1.6f));
            r.shadow(x, top + 4, width, shown, 8, 14, Color.multiplyAlpha(0xB0000000, eased));
            r.rect(x, top, width, shown, 8, Theme.POPOVER);
            r.outline(x, top, width, shown, 8, 1, Theme.FIELD_BORDER);

            r.pushClip(x, top, width, shown, 8);
            for (int i = 0; i < options.size(); i++) {
                float itemY = y + PADDING + i * ITEM_HEIGHT - scroll;
                if (itemY + ITEM_HEIGHT < top || itemY > top + shown) continue;
                float item = Animation.easeOutBack(Animation.stagger(open, i * 0.07f, 0.55f));
                boolean hovered = context.isHovered(x, itemY, width, ITEM_HEIGHT) && context.isHovered(x, y, width, height) && open > 0.9f;
                float hover = context.animate(hovers.get(i), hovered ? 1 : 0, 1.5f);
                boolean isSelected = selected.test(i);
                float check = context.animate(checks.get(i), isSelected ? 1 : 0, 1.4f);

                r.pushAlpha(Animation.clamp01(item));
                float offset = (1 - item) * (above ? 6 : -6);
                if (hover > 0.01f) r.rect(x + PADDING, itemY + offset, width - PADDING * 2, ITEM_HEIGHT, 5, Color.multiplyAlpha(0x12FFFFFF, hover));

                float centerY = itemY + offset + ITEM_HEIGHT / 2;
                float textX = x + PADDING + 9 + hover * 2;
                if (multiple) {
                    float box = 11;
                    float boxX = x + PADDING + 8;
                    if (check < 0.999f) r.outline(boxX + 0.5f, centerY - box / 2 + 0.5f, box - 1, box - 1, 3, 1, Theme.CHECK_BORDER);
                    if (check > 0.001f) {
                        float fill = box * Animation.easeOutBack(check);
                        r.rect(boxX + box / 2 - fill / 2, centerY - fill / 2, fill, fill, 3 * fill / box, context.theme.accent);
                    }
                    Icons.check(r, boxX + box / 2, centerY, box, check, context.theme.onAccent());
                    textX = boxX + box + 8 + hover * 2;
                }

                int color = Color.lerp(Theme.LABEL, Theme.TEXT, Math.max(check, hover));
                r.text(Theme.REGULAR, Lang.tr(options.get(i)), textX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, color);

                if (!multiple && check > 0.01f) {
                    Icons.check(r, x + width - PADDING - 12, centerY, 13, check, Theme.TEXT);
                }
                r.popAlpha();
            }
            // fades only where more options are hidden, so nothing is ever covered at the ends
            float topFade = Animation.clamp01(scroll / FADE);
            float bottomFade = Animation.clamp01((maxScroll - scroll) / FADE);
            if (topFade > 0.01f) r.verticalGradient(x, top, width, FADE, 0, Color.multiplyAlpha(Theme.POPOVER, topFade), Color.withAlpha(Theme.POPOVER, 0));
            if (bottomFade > 0.01f) r.verticalGradient(x, top + shown - FADE, width, FADE, 0, Color.withAlpha(Theme.POPOVER, 0), Color.multiplyAlpha(Theme.POPOVER, bottomFade));
            r.popClip();
            r.popAlpha();
        }

        private float widest() {
            float widest = 0;
            for (String option : options) widest = Math.max(widest, Theme.REGULAR.width(Lang.tr(option), Theme.LABEL_SIZE));
            return widest;
        }

        @Override
        public boolean mouseClicked(float mouseX, float mouseY, int button) {
            if (!isOver(mouseX, mouseY)) return false;
            if (button != InputConstants.MOUSE_BUTTON_LEFT) return true;

            float local = mouseY - y - PADDING + scroll;
            if (local < 0) return true;
            int index = (int) (local / ITEM_HEIGHT);
            if (index < 0 || index >= options.size()) return true;

            pick.accept(index);
            if (!multiple) close.run();
            return true;
        }

        @Override
        public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
            if (!isOver(mouseX, mouseY)) return false;
            scrollTarget = Math.clamp(scrollTarget - (float) amount * ITEM_HEIGHT * 2, 0, Math.max(0, contentHeight - height));
            return true;
        }

        @Override
        public boolean isOver(float mouseX, float mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }
}
