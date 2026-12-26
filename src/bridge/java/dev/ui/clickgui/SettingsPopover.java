package dev.ui.clickgui;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Theme;
import dev.ui.kit.component.Component;
import dev.ui.kit.component.Components;
import dev.core.module.setting.Setting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class SettingsPopover implements Popover, PopoverHost {
    public record Entry(Setting<?> setting, BooleanSupplier shown, boolean segmented) {
        public Entry(Setting<?> setting, BooleanSupplier shown) {
            this(setting, shown, false);
        }
    }

    private static final float WIDTH = 190;
    private static final float PADDING = 10;
    private static final float TITLE = 24;
    private static final float GAP = 8;
    private static final float RADIUS = 8;

    private final Object owner;
    private final String title;
    private final List<Entry> entries;
    private final List<Component<?>> components = new ArrayList<>();
    private final List<Animation> rowShown = new ArrayList<>();
    private final float anchorX;
    private final float anchorY;
    private @Nullable Popover child;
    private final Animation childOpen = new Animation(0);
    private @Nullable Popover closingChild;
    private final Animation closingOpen = new Animation(0);

    private float x;
    private float y;
    private float height;

    public SettingsPopover(Object owner, String title, List<Entry> entries, float anchorX, float anchorY) {
        this.owner = owner;
        this.title = title;
        this.entries = entries;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        for (Entry entry : entries) {
            components.add(entry.segmented() && entry.setting() instanceof dev.core.module.setting.ModeSetting mode
                ? new dev.ui.kit.component.SegmentedComponent(mode, false) : Components.create(entry.setting()));
            rowShown.add(new Animation(entry.shown().getAsBoolean() ? 1 : 0));
        }
    }

    private float top() {
        return title.isEmpty() ? PADDING - 4 : TITLE;
    }

    private float contentHeight() {
        float h = 0;
        boolean first = true;
        for (int i = 0; i < entries.size(); i++) {
            float shown = Animation.easeInOutCubic(rowShown.get(i).get());
            if (shown <= 0.001f) continue;
            h += ((first ? 0 : GAP) + components.get(i).height()) * shown;
            first = false;
        }
        return h;
    }

    @Override
    public Object owner() {
        return owner;
    }

    @Override
    public void render(GuiContext context, float open) {
        Renderer2D r = context.renderer;
        for (int i = 0; i < entries.size(); i++) context.animate(rowShown.get(i), entries.get(i).shown().getAsBoolean() ? 1 : 0, 1.3f);
        height = top() + contentHeight() + PADDING;
        x = Math.min(anchorX + 8, context.screenWidth - WIDTH - 6);
        y = Math.max(6, Math.min(anchorY - 10, context.screenHeight - height - 6));

        float eased = Animation.easeOutCubic(open);
        float grow = Animation.easeOutBack(open);
        r.pushAlpha(Math.min(1, open * 1.8f));
        r.push();
        float scale = 0.85f + 0.15f * grow;
        float pivotX = Math.clamp(anchorX, x, x + WIDTH);
        float pivotY = Math.clamp(anchorY, y, y + height);
        r.translate(pivotX, pivotY);
        r.scale(scale, scale);
        r.translate(-pivotX, -pivotY);
        r.shadow(x, y + 6, WIDTH, height, RADIUS, 18, Color.multiplyAlpha(0xB0000000, eased));
        r.rect(x, y, WIDTH, height, RADIUS, Theme.POPOVER);
        if (!title.isEmpty()) r.text(Theme.MEDIUM, title, x + PADDING + 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + TITLE / 2 + 1), Theme.LABEL_SIZE, Theme.TEXT);

        PopoverHost host = context.popovers;
        boolean hoverAllowed = context.hoverAllowed;
        context.popovers = this;
        context.hoverAllowed = open > 0.9f && (child == null || !child.isOver(context.mouseX, context.mouseY));
        float rowY = y + top();
        boolean first = true;
        for (int i = 0; i < entries.size(); i++) {
            float shown = Animation.easeInOutCubic(rowShown.get(i).get());
            if (shown <= 0.001f) continue;
            boolean visible = entries.get(i).shown().getAsBoolean();
            if (!first) rowY += GAP * shown;
            Component<?> component = components.get(i);
            float row = Animation.easeOutCubic(Animation.stagger(open, 0.1f + i * 0.08f, 0.5f));
            boolean hover = context.hoverAllowed;
            if (!visible) context.hoverAllowed = false;
            r.push();
            r.translate((1 - row) * 8, (1 - shown) * -4);
            r.pushAlpha(row * shown * shown);
            component.render(context, x + PADDING + 2, rowY, WIDTH - PADDING * 2 - 4);
            r.popAlpha();
            r.pop();
            context.hoverAllowed = hover;
            rowY += component.height() * shown;
            first = false;
        }
        context.hoverAllowed = open > 0.9f;
        Popover leaving = closingChild;
        if (leaving != null) {
            boolean hover = context.hoverAllowed;
            context.hoverAllowed = false;
            float fold = context.animate(closingOpen, 0, 1.8f);
            if (fold <= 0.01f) closingChild = null;
            else leaving.render(context, fold);
            context.hoverAllowed = hover;
        }
        Popover shownChild = child;
        if (shownChild != null) shownChild.render(context, context.animate(childOpen, 1, 1.3f));
        context.hoverAllowed = hoverAllowed;
        context.popovers = host;
        r.pop();
        r.popAlpha();
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (child != null) {
            if (child.mouseClicked(mouseX, mouseY, button)) return true;
            dismissChild();
            if (overPanel(mouseX, mouseY)) return true;
        }
        if (!overPanel(mouseX, mouseY)) return false;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).shown().getAsBoolean() && components.get(i).mouseClicked(mouseX, mouseY, button)) break;
        }
        return true;
    }

    @Override
    public void mouseReleased(float mouseX, float mouseY, int button) {
        if (child != null) child.mouseReleased(mouseX, mouseY, button);
        for (Component<?> component : components) component.mouseReleased(mouseX, mouseY, button);
    }

    private boolean overPanel(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + height;
    }

    @Override
    public boolean isOver(float mouseX, float mouseY) {
        return overPanel(mouseX, mouseY) || (child != null && child.isOver(mouseX, mouseY));
    }

    @Override
    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (child != null && child.mouseScrolled(mouseX, mouseY, amount)) return true;
        return overPanel(mouseX, mouseY);
    }

    public boolean isCapturingKeys() {
        for (Component<?> component : components) {
            if (component.isCapturingKeys()) return true;
        }
        return false;
    }

    public void keyPressed(int key) {
        for (Component<?> component : components) {
            if (component.isCapturingKeys()) component.keyPressed(key);
        }
    }

    public void charTyped(int codepoint) {
        for (Component<?> component : components) {
            if (component.isCapturingKeys()) component.charTyped(codepoint);
        }
    }

    @Override
    public void toggle(Popover popover) {
        if (child != null && child.owner() == popover.owner()) {
            dismissChild();
            return;
        }
        dismissChild();
        child = popover;
        childOpen.set(0);
    }

    @Override
    public void close() {
        dismissChild();
    }

    private void dismissChild() {
        if (child == null) return;
        closingChild = child;
        closingOpen.set(childOpen.get());
        child = null;
    }

    @Override
    public @Nullable Popover current() {
        return child;
    }
}
