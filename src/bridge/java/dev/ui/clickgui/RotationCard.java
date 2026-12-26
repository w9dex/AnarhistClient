package dev.ui.clickgui;

import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import dev.ui.kit.Animation;
import com.mojang.blaze3d.platform.InputConstants;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.game.rotation.RotationProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class RotationCard {
    private static final float RADIUS = 10;
    private static final float GRAPH_HEIGHT = 128;
    private static final float CHIP_HEIGHT = 17;
    private static final float SLIDER_HEIGHT = 27;
    private static final float MIN_VALUE = -0.3f;
    private static final float MAX_VALUE = 1.3f;

    private record Slider(String name, String hint, float min, float max, String unit) {
    }

    private static final Slider[] SLIDERS = {
        new Slider("Duration", "How long a turn of about 90 degrees takes", 50, 1000, "ms"),
        new Slider("Distance Scale", "How much bigger turns take longer", 0, 1, ""),
        new Slider("Tracking", "How closely the aim keeps on a moving target after the turn", 0.05f, 1, ""),
        new Slider("Jitter Static", "Steady jitter, in degrees", 0, 3, "°"),
        new Slider("Jitter Dynamic", "Jitter that grows with the speed of the aim", 0, 1, ""),
    };

    private float x;
    private float y;
    private float width;
    private float graphX;
    private float graphY;
    private float graphWidth;
    private float chipsY;
    private float chipsHeight;
    private float slidersY;
    private float resetY;
    private final List<float[]> chipBounds = new ArrayList<>();
    private int draggedPoint = -1;
    private int draggedSlider = -1;
    private boolean dirty;
    private final Animation[] sliderHover = new Animation[SLIDERS.length];
    private final Animation resetHover = new Animation(0);
    private final Animation graphHover = new Animation(0);
    private final List<Animation> pointShown = new ArrayList<>();
    private final List<Animation> pointHover = new ArrayList<>();
    private final List<Animation> chipHover = new ArrayList<>();
    private final List<Spring> chipPop = new ArrayList<>();
    private final List<TextSwap> chipText = new ArrayList<>();
    private final Animation[] sliderFill = new Animation[SLIDERS.length];
    private final Spring resetPress = new Spring(0);
    private float removedX;
    private float removedY;
    private final Animation removed = new Animation(0);

    RotationCard() {
        for (int i = 0; i < SLIDERS.length; i++) sliderHover[i] = new Animation(0);
        for (int i = 0; i < SLIDERS.length; i++) sliderFill[i] = new Animation(Float.NaN);
    }

    private static RotationProfile profile() {
        return RotationProfile.get();
    }

    private float chipRowsHeight(float inner) {
        float cursorX = 0;
        int rows = 1;
        for (RotationProfile.Easing easing : profile().easings()) {
            float chip = Theme.MEDIUM.width("0 " + Lang.tr(easing.label), 8.5f) + 14;
            if (cursorX + chip > inner && cursorX > 0) {
                rows++;
                cursorX = 0;
            }
            cursorX += chip + 4;
        }
        return rows * (CHIP_HEIGHT + 4);
    }

    float height() {
        float inner = width > 0 ? width - ModuleCard.PADDING * 2 : 200;
        return ModuleCard.HEADER_HEIGHT + GRAPH_HEIGHT + 10 + chipRowsHeight(inner) + 6 + SLIDERS.length * SLIDER_HEIGHT + 26 + ModuleCard.PADDING;
    }

    private float toX(float time) {
        return graphX + time * graphWidth;
    }

    private float toY(float value) {
        return graphY + (MAX_VALUE - value) / (MAX_VALUE - MIN_VALUE) * GRAPH_HEIGHT;
    }

    private float fromX(float px) {
        return (px - graphX) / graphWidth;
    }

    private float fromY(float py) {
        return MAX_VALUE - (py - graphY) / GRAPH_HEIGHT * (MAX_VALUE - MIN_VALUE);
    }

    private float sliderValue(int i) {
        RotationProfile p = profile();
        return switch (i) {
            case 0 -> p.duration;
            case 1 -> p.distanceScale;
            case 2 -> p.tracking;
            case 3 -> p.jitterStatic;
            default -> p.jitterDynamic;
        };
    }

    private void setSlider(int i, float value) {
        RotationProfile p = profile();
        Slider s = SLIDERS[i];
        float v = Math.clamp(value, s.min, s.max);
        switch (i) {
            case 0 -> p.duration = Math.round(v / 5) * 5f;
            case 1 -> p.distanceScale = Math.round(v * 100) / 100f;
            case 2 -> p.tracking = Math.round(v * 100) / 100f;
            case 3 -> p.jitterStatic = Math.round(v * 100) / 100f;
            default -> p.jitterDynamic = Math.round(v * 100) / 100f;
        }
        dirty = true;
    }

    void render(GuiContext context, float x, float y, float width, float appear) {
        this.x = x;
        this.y = y;
        this.width = width;
        Renderer2D r = context.renderer;
        RotationProfile p = profile();
        float height = height();
        int accent = context.theme.accent;

        float eased = Animation.easeOutBack(appear);
        r.push();
        r.translate(0, (1 - eased) * 18);
        r.pushAlpha(Animation.clamp01(appear * 1.6f));
        r.rect(x, y, width, height, RADIUS, Theme.CARD);

        float textX = x + ModuleCard.PADDING;
        float inner = width - ModuleCard.PADDING * 2;
        r.text(Theme.MEDIUM, Lang.tr("Rotation Editor"), textX, Theme.baseline(Theme.MEDIUM, Theme.NAME_SIZE, y + 15.8f + Theme.CAP_HEIGHT * Theme.NAME_SIZE), Theme.NAME_SIZE, Theme.TEXT);
        r.text(Theme.REGULAR, Lang.tr("The aim of AttackAura with Rotation: Custom"), textX, Theme.baseline(Theme.REGULAR, Theme.DESCRIPTION_SIZE, y + 30.5f + Theme.CAP_HEIGHT * Theme.DESCRIPTION_SIZE), Theme.DESCRIPTION_SIZE, Theme.MUTED);

        graphX = textX;
        graphY = y + ModuleCard.HEADER_HEIGHT;
        graphWidth = inner;
        boolean overGraph = context.isHovered(graphX - 4, graphY - 4, graphWidth + 8, GRAPH_HEIGHT + 8);
        float hover = context.animate(graphHover, overGraph || draggedPoint >= 0 ? 1 : 0, 1.2f);
        if (overGraph) context.tooltip(Lang.tr("Curve"), Lang.tr("Click to add a point, drag to move, right click to remove"));
        r.rect(graphX, graphY, graphWidth, GRAPH_HEIGHT, 7, Color.withAlpha(0xFF000000, 0.25f));
        r.outline(graphX, graphY, graphWidth, GRAPH_HEIGHT, 7, 1, Color.lerp(Theme.CARD_BORDER, Color.withAlpha(accent, 0.4f), hover));
        for (int i = 1; i < 4; i++) r.rect(toX(i / 4f) - 0.25f, graphY + 3, 0.5f, GRAPH_HEIGHT - 6, 0x10FFFFFF);
        r.rect(graphX + 3, toY(0) - 0.25f, graphWidth - 6, 0.5f, 0x22FFFFFF);
        r.rect(graphX + 3, toY(1) - 0.25f, graphWidth - 6, 0.5f, Color.withAlpha(accent, 0.35f));
        r.text(Theme.REGULAR, Lang.tr("target"), graphX + 5, Theme.textY(Theme.REGULAR, 7, toY(1) - 5), 7, Color.withAlpha(accent, 0.6f));
        r.text(Theme.REGULAR, Lang.tr("start"), graphX + 5, Theme.textY(Theme.REGULAR, 7, toY(0) - 5), 7, Theme.MUTED);

        if (draggedPoint >= 0) {
            p.movePoint(draggedPoint, fromX(context.mouseX), fromY(context.mouseY));
            dirty = true;
        }

        int samples = 90;
        float prevX = toX(0);
        float prevY = toY(p.evaluate(0));
        for (int i = 1; i <= samples; i++) {
            float t = (float) i / samples;
            float cx = toX(t);
            float cy = toY(p.evaluate(t));
            r.line(prevX, prevY, cx, cy, 3.2f, Color.withAlpha(accent, 0.18f));
            r.line(prevX, prevY, cx, cy, 1.4f, accent);
            prevX = cx;
            prevY = cy;
        }
        float loop = (context.time % 1.8f) / 1.3f;
        if (loop <= 1) {
            float dotX = toX(loop);
            float dotY = toY(p.evaluate(loop));
            r.circle(dotX, dotY, 5, Color.withAlpha(accent, 0.25f));
            r.circle(dotX, dotY, 2.6f, Theme.TEXT);
        }
        List<RotationProfile.Point> points = p.points();
        while (pointShown.size() < points.size()) {
            pointShown.add(new Animation(1));
            pointHover.add(new Animation(0));
        }
        float gone = context.animate(removed, 0, 1.4f);
        if (gone > 0.01f) r.circle(removedX, removedY, 5 * gone, Color.multiplyAlpha(accent, gone));
        for (int i = 0; i < points.size(); i++) {
            RotationProfile.Point point = points.get(i);
            float px = toX(point.time);
            float py = toY(point.value);
            boolean end = i == 0 || i == points.size() - 1;
            boolean near = Math.hypot(context.mouseX - px, context.mouseY - py) < 7 && overGraph;
            float grown = context.animate(pointHover.get(i), near || draggedPoint == i ? 1 : 0, 1.6f);
            float shown = Animation.easeOutBack(context.animate(pointShown.get(i), 1, 1.2f));
            float radius = (end ? 3 : 4 + grown) * shown;
            r.circle(px, py, radius + 1.5f * shown, 0xCC000000);
            r.circle(px, py, radius, end ? Theme.MUTED : Color.lerp(accent, Theme.TEXT, draggedPoint == i ? grown : 0));
        }

        chipsY = graphY + GRAPH_HEIGHT + 10;
        chipBounds.clear();
        float cursorX = textX;
        float cursorY = chipsY;
        List<RotationProfile.Easing> easings = p.easings();
        for (int i = 0; i < easings.size(); i++) {
            String label = (i + 1) + " " + Lang.tr(easings.get(i).label);
            float chip = Theme.MEDIUM.width(label, 8.5f) + 14;
            if (cursorX + chip > textX + inner && cursorX > textX) {
                cursorX = textX;
                cursorY += CHIP_HEIGHT + 4;
            }
            boolean over = context.isHovered(cursorX, cursorY, chip, CHIP_HEIGHT);
            if (over) context.tooltip(Lang.format("Stretch %d", i + 1), Lang.tr("Click for the next easing, right click for the one before"));
            while (chipHover.size() <= i) {
                chipHover.add(new Animation(0));
                chipPop.add(new Spring(0));
                chipText.add(new TextSwap());
            }
            float lit = context.animate(chipHover.get(i), over ? 1 : 0, 1.5f);
            float pop = context.spring(chipPop.get(i), 0, 600, 15);
            float chipScale = 1 + pop * 0.35f;
            r.push();
            r.translate(cursorX + chip / 2, cursorY + CHIP_HEIGHT / 2);
            r.scale(chipScale, chipScale);
            r.translate(-(cursorX + chip / 2), -(cursorY + CHIP_HEIGHT / 2));
            r.rect(cursorX, cursorY, chip, CHIP_HEIGHT, CHIP_HEIGHT / 2, Color.lerp(Theme.FIELD, Color.withAlpha(accent, 0.22f), lit));
            r.outline(cursorX, cursorY, chip, CHIP_HEIGHT, CHIP_HEIGHT / 2, 1, Color.lerp(Theme.FIELD_BORDER, Color.withAlpha(accent, 0.6f), lit));
            TextSwap swap = chipText.get(i);
            swap.update(label, context.delta);
            boolean rolling = swap.progress() < 1;
            if (rolling) r.pushClip(cursorX, cursorY, chip, CHIP_HEIGHT);
            swap.draw(r, Theme.MEDIUM, cursorX + 7, Theme.textY(Theme.MEDIUM, 8.5f, cursorY + CHIP_HEIGHT / 2), 8.5f, Theme.TEXT_80, 0);
            if (rolling) r.popClip();
            r.pop();
            chipBounds.add(new float[] { cursorX, cursorY, chip, CHIP_HEIGHT, i });
            cursorX += chip + 4;
        }
        chipsHeight = cursorY + CHIP_HEIGHT + 4 - chipsY;

        slidersY = chipsY + chipsHeight + 6;
        for (int i = 0; i < SLIDERS.length; i++) {
            Slider s = SLIDERS[i];
            float sy = slidersY + i * SLIDER_HEIGHT;
            float trackY = sy + 18;
            boolean over = context.isHovered(textX, sy, inner, SLIDER_HEIGHT);
            if (over) context.tooltip(Lang.tr(s.name), Lang.tr(s.hint));
            float sh = context.animate(sliderHover[i], over || draggedSlider == i ? 1 : 0, 1.4f);
            if (draggedSlider == i) setSlider(i, s.min + Math.clamp((context.mouseX - textX) / inner, 0, 1) * (s.max - s.min));
            float value = sliderValue(i);
            float target = (value - s.min) / (s.max - s.min);
            if (Float.isNaN(sliderFill[i].get())) sliderFill[i].set(target);
            float fraction = context.animate(sliderFill[i], target, draggedSlider == i ? 3 : 1.2f);
            r.text(Theme.MEDIUM, Lang.tr(s.name), textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, sy + 7), Theme.LABEL_SIZE, Theme.LABEL);
            String text = s.max >= 100 ? String.format(Locale.ROOT, "%.0f%s", value, Lang.tr(s.unit)) : String.format(Locale.ROOT, "%.2f%s", value, Lang.tr(s.unit));
            float tw = Theme.MEDIUM.width(text, Theme.LABEL_SIZE);
            r.text(Theme.MEDIUM, text, textX + inner - tw, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, sy + 7), Theme.LABEL_SIZE, Theme.TEXT);
            r.rect(textX, trackY - 1.5f, inner, 3, 1.5f, Theme.TRACK);
            r.rect(textX, trackY - 1.5f, Math.max(3, inner * fraction), 3, 1.5f, accent);
            r.circle(textX + inner * fraction, trackY, 4.5f + sh, accent);
        }

        resetY = slidersY + SLIDERS.length * SLIDER_HEIGHT + 4;
        boolean overReset = context.isHovered(textX, resetY, inner, 18);
        float rh = context.animate(resetHover, overReset ? 1 : 0, 1.4f);
        float pressed = context.spring(resetPress, 0, 600, 16);
        r.push();
        float resetScale = 1 - pressed * 0.25f;
        r.translate(textX + inner / 2, resetY + 9);
        r.scale(resetScale, resetScale);
        r.translate(-(textX + inner / 2), -(resetY + 9));
        r.rect(textX, resetY, inner, 18, 9, Color.lerp(Theme.FIELD, Color.withAlpha(accent, 0.2f), rh));
        r.centeredText(Theme.MEDIUM, Lang.tr("Reset curve"), textX + inner / 2, Theme.textY(Theme.MEDIUM, 9, resetY + 9), 9, Theme.TEXT_80);
        r.pop();

        r.popAlpha();
        r.pop();
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;
        RotationProfile p = profile();
        boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        boolean right = button == InputConstants.MOUSE_BUTTON_RIGHT;
        if (mouseX >= graphX - 6 && mouseX <= graphX + graphWidth + 6 && mouseY >= graphY - 6 && mouseY <= graphY + GRAPH_HEIGHT + 6) {
            List<RotationProfile.Point> points = p.points();
            for (int i = 1; i < points.size() - 1; i++) {
                if (Math.hypot(mouseX - toX(points.get(i).time), mouseY - toY(points.get(i).value)) < 7) {
                    if (left) draggedPoint = i;
                    if (right) {
                        removedX = toX(points.get(i).time);
                        removedY = toY(points.get(i).value);
                        removed.set(1);
                        p.removePoint(i);
                        p.save();
                        if (i < pointShown.size()) {
                            pointShown.remove(i);
                            pointHover.remove(i);
                        }
                    }
                    return true;
                }
            }
            if (left) {
                int added = p.addPoint(Math.clamp(fromX(mouseX), 0, 1), fromY(mouseY));
                if (added >= 0) {
                    draggedPoint = added;
                    dirty = true;
                    pointShown.add(Math.min(added, pointShown.size()), new Animation(0));
                    pointHover.add(Math.min(added, pointHover.size()), new Animation(1));
                }
            }
            return true;
        }
        for (float[] chip : chipBounds) {
            if (mouseX >= chip[0] && mouseX < chip[0] + chip[2] && mouseY >= chip[1] && mouseY < chip[1] + chip[3]) {
                int index = (int) chip[4];
                if (left || right) {
                    p.easings().set(index, p.easings().get(index).next(left ? 1 : -1));
                    p.save();
                    if (index < chipPop.size()) {
                        chipPop.get(index).kick(left ? 4 : -4);
                        if (right) chipText.get(index).backwards();
                    }
                }
                return true;
            }
        }
        for (int i = 0; i < SLIDERS.length; i++) {
            float sy = slidersY + i * SLIDER_HEIGHT;
            if (mouseY >= sy && mouseY < sy + SLIDER_HEIGHT && left) {
                draggedSlider = i;
                return true;
            }
        }
        if (mouseY >= resetY && mouseY < resetY + 18 && left) {
            resetPress.kick(5);
            p.defaults();
            p.save();
            return true;
        }
        return true;
    }

    void mouseReleased(float mouseX, float mouseY, int button) {
        draggedPoint = -1;
        draggedSlider = -1;
        if (dirty) {
            profile().save();
            dirty = false;
        }
    }
}
