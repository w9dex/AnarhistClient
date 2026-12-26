package dev.ui.clickgui;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Particles;
import dev.ui.kit.Sakura;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.component.Component;
import dev.ui.kit.component.Components;
import dev.features.visuals.screen.ClickGui;
import dev.core.module.setting.Setting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

import java.util.ArrayList;
import java.util.List;

final class ThemeCard {
    private static final float RADIUS = 10;
    private static final float SWATCH_ROW = 30;
    private static final float SWATCH_RADIUS = 7.5f;
    private static final int[] PRESETS = {
        0xFFFFFFFF, 0xFF8B7CFF, 0xFF5B9BFF, 0xFF4FD1E8, 0xFF4ADE9A, 0xFFFFD166, 0xFFFF9A62, 0xFFFF6FB5
    };
    private static final String[] PRESET_NAMES = { "White", "Violet", "Blue", "Sky", "Mint", "Gold", "Peach", "Pink" };
    private static final String[] THEMES = { "Russia", "Sakura", "Torii", "Matcha", "Rainbow" };
    private static final int SWATCHES = PRESETS.length + THEMES.length;

    private int swatchColor(int index, float position) {
        if (index < PRESETS.length) return PRESETS[index];
        dev.core.module.setting.ModeSetting style = new dev.core.module.setting.ModeSetting("", "", THEMES[index - PRESETS.length], java.util.List.of(THEMES));
        return dev.gfx.world.ColorFx.color(style, module.accent, module.accent, position, (System.currentTimeMillis() % 10_000_000L) / 1000f);
    }

    private boolean swatchPicked(int index) {
        if (index >= PRESETS.length) return module.accentStyle.is(THEMES[index - PRESETS.length]);
        return module.accentStyle.is("Static") && Color.withAlpha(module.accent.getColor(), 255) == PRESETS[index];
    }

    private void pick(int index) {
        if (index >= PRESETS.length) {
            module.accentStyle.set(THEMES[index - PRESETS.length]);
        } else {
            module.accentStyle.set("Static");
            module.accent.set(PRESETS[index]);
        }
    }

    private final ClickGui module;
    private final List<Component<?>> components = new ArrayList<>();
    private final List<Animation> visibility = new ArrayList<>();
    private final Animation[] swatchHover = new Animation[SWATCHES];
    private final Animation[] swatchPicked = new Animation[SWATCHES];
    private final Spring[] swatchPop = new Spring[SWATCHES];
    private float x;
    private float y;
    private float width;
    private float swatchY;
    private int burst = -1;

    ThemeCard(ClickGui module) {
        this.module = module;
        for (Setting<?> setting : module.getSettings()) {
            if (setting == module.accent || setting == module.accentStyle) continue;
            components.add(setting == module.mode ? new dev.ui.kit.component.SegmentedComponent(module.mode)
                : setting == module.language ? new dev.ui.kit.component.SegmentedComponent(module.language) : Components.create(setting));
            visibility.add(new Animation(setting.isVisible() ? 1 : 0));
        }
        for (int i = 0; i < SWATCHES; i++) {
            swatchHover[i] = new Animation(0);
            swatchPicked[i] = new Animation(0);
            swatchPop[i] = new Spring(0);
        }
    }

    private static float spacing(Component.Kind previous, Component.Kind current) {
        if (current != Component.Kind.CHECK) return previous == Component.Kind.CHECK && current == Component.Kind.SLIDER ? 2 : 0;
        if (previous == null) return 4;
        return previous == Component.Kind.INLINE ? 0 : 8;
    }

    private float settingsHeight() {
        float height = 0;
        Component.Kind previous = null;
        for (int i = 0; i < components.size(); i++) {
            float shown = Animation.easeInOutCubic(visibility.get(i).get());
            if (shown <= 0) continue;
            Component<?> component = components.get(i);
            height += (spacing(previous, component.kind()) + component.height()) * shown;
            previous = component.kind();
        }
        return height;
    }

    float height() {
        return ModuleCard.HEADER_HEIGHT + SWATCH_ROW + settingsHeight() + ModuleCard.PADDING;
    }

    void render(GuiContext context, float x, float y, float width, float appear) {
        this.x = x;
        this.y = y;
        this.width = width;
        Renderer2D r = context.renderer;
        for (int i = 0; i < components.size(); i++) {
            context.animate(visibility.get(i), components.get(i).setting().isVisible() ? 1 : 0, 0.9f);
        }
        float height = height();

        float eased = Animation.easeOutBack(appear);
        r.push();
        r.translate(0, (1 - eased) * 18);
        r.pushAlpha(Animation.clamp01(appear * 1.6f));
        r.rect(x, y, width, height, RADIUS, Theme.CARD);

        float textX = x + ModuleCard.PADDING;
        float inner = width - ModuleCard.PADDING * 2;
        r.text(Theme.MEDIUM, Lang.tr("Theme"), textX, Theme.baseline(Theme.MEDIUM, Theme.NAME_SIZE, y + 15.8f + Theme.CAP_HEIGHT * Theme.NAME_SIZE), Theme.NAME_SIZE, Theme.TEXT);
        r.text(Theme.REGULAR, Lang.tr("Colors and the feel of the menu"), textX, Theme.baseline(Theme.REGULAR, Theme.DESCRIPTION_SIZE, y + 30.5f + Theme.CAP_HEIGHT * Theme.DESCRIPTION_SIZE), Theme.DESCRIPTION_SIZE, Theme.MUTED);

        swatchY = y + ModuleCard.HEADER_HEIGHT + SWATCH_ROW / 2;
        float step = inner / SWATCHES;
        for (int i = 0; i < SWATCHES; i++) {
            float cx = textX + step * i + step / 2;
            boolean hovered = context.isHovered(cx - step / 2, swatchY - SWATCH_ROW / 2, step, SWATCH_ROW);
            boolean theme = i >= PRESETS.length;
            if (hovered) context.tooltip(Lang.tr(theme ? THEMES[i - PRESETS.length] : PRESET_NAMES[i]), Lang.tr(theme ? "A theme that flows through its colors" : "Use this accent color"));
            float hover = context.animate(swatchHover[i], hovered ? 1 : 0, 1.4f);
            float picked = context.animate(swatchPicked[i], swatchPicked(i) ? 1 : 0, 1.2f);
            float pop = context.spring(swatchPop[i], 0, 520, 13);
            float entered = Animation.easeOutBack(Animation.stagger(appear, 0.2f + i * 0.04f, 0.5f));
            float radius = SWATCH_RADIUS * 0.9f * entered * (1 + hover * 0.12f + pop * 0.1f);
            if (radius <= 0.05f) continue;
            int color = swatchColor(i, 0);
            if (picked > 0.01f) r.circleOutline(cx, swatchY, radius + 2 + 1.5f * picked, 1.2f, Color.withAlpha(color, 0.8f * picked));
            r.circle(cx, swatchY, radius, color);
            if (theme) r.circle(cx, swatchY, radius * 0.55f, swatchColor(i, 0.5f));
            if (picked > 0.01f) Icons.check(r, cx, swatchY, radius * 1.6f, picked, color == 0xFFFFFFFF || color == 0xFFFFD166 ? Color.BLACK : Color.WHITE);
            if (burst == i) {
                burst = -1;
                context.particles.burst(cx, swatchY, 6, Particles.Kind.SPARKLE, color, 36);
            }
        }

        renderSettings(context, r, textX, y + ModuleCard.HEADER_HEIGHT + SWATCH_ROW, inner, appear);
        r.popAlpha();
        r.pop();
    }

    private void renderSettings(GuiContext context, Renderer2D r, float innerX, float top, float innerWidth, float appear) {
        boolean hoverAllowed = context.hoverAllowed;
        float componentY = top;
        Component.Kind previous = null;
        int index = 0;
        for (int i = 0; i < components.size(); i++) {
            float shown = Animation.easeInOutCubic(visibility.get(i).get());
            if (shown <= 0.001f) continue;
            Component<?> component = components.get(i);
            componentY += spacing(previous, component.kind()) * shown;
            float height = component.height() * shown;
            context.hoverAllowed = hoverAllowed && shown > 0.99f;
            float delay = Math.min(0.5f, 0.15f + index * 0.03f);
            float row = Animation.easeOutCubic(Animation.stagger(appear, delay, 1 - delay));
            r.push();
            r.translate((1 - row) * 8, 0);
            r.pushAlpha(shown * row);
            if (shown < 0.999f) r.pushClip(x, componentY - 2, width, height + 4);
            component.render(context, innerX, componentY, innerWidth);
            if (shown < 0.999f) r.popClip();
            r.popAlpha();
            r.pop();
            index++;
            componentY += height;
            previous = component.kind();
        }
        context.hoverAllowed = hoverAllowed;
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;

        if (Math.abs(mouseY - swatchY) < SWATCH_ROW / 2 && button == InputConstants.MOUSE_BUTTON_LEFT) {
            float inner = width - ModuleCard.PADDING * 2;
            float step = inner / SWATCHES;
            int index = (int) ((mouseX - x - ModuleCard.PADDING) / step);
            if (index >= 0 && index < SWATCHES) {
                if (!swatchPicked(index)) burst = index;
                pick(index);
                swatchPop[index].kick(8);
                return true;
            }
        }

        boolean used = false;
        for (int i = 0; i < components.size(); i++) {
            if (visibility.get(i).get() < 0.99f) continue;
            used |= components.get(i).mouseClicked(mouseX, mouseY, button);
        }
        return true;
    }

    void mouseReleased(float mouseX, float mouseY, int button) {
        for (Component<?> component : components) component.mouseReleased(mouseX, mouseY, button);
    }

    boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY)) return false;
        for (int i = 0; i < components.size(); i++) {
            if (visibility.get(i).get() >= 0.99f && components.get(i).mouseScrolled(mouseX, mouseY, amount)) return true;
        }
        return false;
    }
}
