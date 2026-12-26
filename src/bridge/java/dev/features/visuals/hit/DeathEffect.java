package dev.features.visuals.hit;

import dev.core.event.render.RenderOverlayEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import dev.mixin.gui.DeathScreenAccessor;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.game.ClientSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class DeathEffect extends Module {
    private static final Identifier KANJI = Theme.texture("gui/kanji_shi");
    private static final Identifier SPLAT = Theme.texture("gui/ink_splat");
    private static final int PAPER = 0xFFEDE3CC;
    private static final int INK = 0xFF16100F;
    private static final int VERMILION = 0xFFD8323C;

    private final BooleanSetting petals = add(new BooleanSetting("Petals", "Petals drift down the screen", true));
    private final BooleanSetting bell = add(new BooleanSetting("Bell", "A temple bell rings when you die", true));

    private static volatile DeathEffect instance;
    private Screen shownFor;
    private long shownAt;
    private long lastFrame;
    private final List<float[]> drift = new ArrayList<>();
    private final List<Animation> hovers = new ArrayList<>();
    private final Random random = new Random();

    public DeathEffect() {
        super("DeathScreen", "An ink painted death screen with 死", Category.RENDER);
        instance = this;
    }

    public static boolean active() {
        DeathEffect module = instance;
        return module != null && module.isEnabled();
    }

    private static float stage(float t, float from, float length) {
        return Animation.clamp01((t - from) / length);
    }

    @EventHandler
    private void onRender(RenderOverlayEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.gui.screen() instanceof DeathScreen screen)) {
            shownFor = null;
            return;
        }
        if (shownFor != screen) {
            shownFor = screen;
            shownAt = System.currentTimeMillis();
            drift.clear();
            hovers.clear();
            if (bell.isEnabled()) ClientSounds.play(ClientSounds.Sound.DEATH);
        }
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float t = (System.currentTimeMillis() - shownAt) / 1000f;
        Renderer2D r = event.renderer;
        float w = r.width();
        float h = r.height();
        float cx = w / 2;

        float paper = Animation.easeOutCubic(stage(t, 0, 0.9f));
        r.blur(0, 0, w, h, 0, 3 * paper);
        r.rect(0, 0, w, h, Color.withAlpha(PAPER, 0.84f * paper));
        int edge = Color.withAlpha(0xFF3A2A20, 0.28f * paper);
        int clear = Color.withAlpha(0xFF3A2A20, 0);
        r.verticalGradient(0, 0, w, h * 0.25f, 0, edge, clear);
        r.verticalGradient(0, h * 0.75f, w, h * 0.25f, 0, clear, edge);
        r.horizontalGradient(0, 0, w * 0.2f, h, 0, edge, clear);
        r.horizontalGradient(w * 0.8f, 0, w * 0.2f, h, 0, clear, edge);

        int buttons = 0;
        for (GuiEventListener child : screen.children()) if (child instanceof AbstractWidget widget && widget.visible) buttons++;
        float buttonsHeight = buttons * 26;
        float size = Math.clamp(h - 24 - 52 - buttonsHeight - 20, 70, 170);
        float column = size + 52 + 14 + buttonsHeight;
        float kanjiY = Math.max(12, (h - column) / 2);
        float splat = Animation.easeOutBack(stage(t, 0.25f, 0.35f));
        if (splat > 0) {
            float s = size * 1.25f * splat;
            r.texture(SPLAT, cx - s / 2 + size * 0.05f, kanjiY + size / 2 - s / 2, s, s, 0, Color.withAlpha(VERMILION, 0.2f * Math.min(1, splat)));
        }
        float write = Animation.easeInOutCubic(stage(t, 0.45f, 0.9f));
        if (write > 0) {
            float pop = 1 + 0.06f * (1 - Animation.easeOutCubic(stage(t, 0.45f, 1.2f)));
            float s = size * pop;
            float left = cx - s / 2;
            float top = kanjiY + (size - s) / 2;
            r.pushClip(left - 4, top - 4, s + 8, (s + 8) * write);
            r.texture(KANJI, left + 2, top + 3, s, s, 0, Color.withAlpha(0xFF000000, 0.18f));
            r.texture(KANJI, left, top, s, s, 0, INK);
            r.popClip();
        }
        float stamp = stage(t, 1.35f, 0.25f);
        if (stamp > 0) {
            float s = 26 * (1 + 0.6f * (1 - Animation.easeOutBack(stamp)));
            float sx = cx + size * 0.42f;
            float sy = kanjiY + size * 0.78f;
            r.push();
            r.rotate(-8, sx, sy);
            r.pushAlpha(Math.min(1, stamp * 2));
            r.rect(sx - s / 2, sy - s / 2, s, s, 3, VERMILION);
            r.outline(sx - s / 2 + 2.5f, sy - s / 2 + 2.5f, s - 5, s - 5, 2, 0.8f, Color.withAlpha(PAPER, 0.85f));
            float ts = s * 0.26f;
            float tw = Theme.BOLD.width("RUH", ts);
            r.text(Theme.BOLD, "RUH", sx - tw / 2, Theme.textY(Theme.BOLD, ts, sy - ts * 0.6f), ts, PAPER);
            tw = Theme.BOLD.width("TLES", ts);
            r.text(Theme.BOLD, "TLES", sx - tw / 2, Theme.textY(Theme.BOLD, ts, sy + ts * 0.6f), ts, PAPER);
            r.popAlpha();
            r.pop();
        }

        float words = Animation.easeOutCubic(stage(t, 1.1f, 0.6f));
        if (words > 0) {
            r.pushAlpha(words);
            float y = kanjiY + size + 10 + (1 - words) * 6;
            String title = screen.getTitle().getString();
            float tw = Theme.BOLD.width(title, 15);
            r.text(Theme.BOLD, title, cx - tw / 2, Theme.textY(Theme.BOLD, 15, y), 15, INK);
            DeathScreenAccessor accessor = (DeathScreenAccessor) screen;
            Component cause = accessor.ruhtles$causeOfDeath();
            if (cause != null) {
                String text = cause.getString();
                float cw = Theme.MEDIUM.width(text, 9);
                r.text(Theme.MEDIUM, text, cx - cw / 2, Theme.textY(Theme.MEDIUM, 9, y + 16), 9, Color.withAlpha(INK, 0.7f));
            }
            String score = accessor.ruhtles$deathScore().getString();
            float sw = Theme.MEDIUM.width(score, 8);
            r.text(Theme.MEDIUM, score, cx - sw / 2, Theme.textY(Theme.MEDIUM, 8, y + 28), 8, Color.withAlpha(INK, 0.5f));
            r.horizontalGradient(cx - 70 * words, y + 37, 140 * words, 1.2f, 0.6f, Color.withAlpha(INK, 0), Color.withAlpha(INK, 0.45f));
            r.popAlpha();
        }

        if (petals.isEnabled()) drawPetals(r, w, h, delta, paper);
        drawButtons(r, screen, event.mouseX, event.mouseY, t, delta, cx, kanjiY + size + 52 + 14);
    }

    private void drawPetals(Renderer2D r, float w, float h, float delta, float alpha) {
        while (drift.size() < 28) {
            drift.add(new float[] { random.nextFloat() * w, -random.nextFloat() * h, 14 + random.nextFloat() * 20, random.nextFloat() * 6.28f, 2 + random.nextFloat() * 2.2f, random.nextFloat() * 360 });
        }
        for (float[] p : drift) {
            p[1] += p[2] * delta;
            p[3] += delta * 1.4f;
            p[5] += delta * 60;
            if (p[1] > h + 10) {
                p[1] = -10;
                p[0] = random.nextFloat() * w;
            }
            float x = p[0] + (float) Math.sin(p[3]) * 12;
            r.push();
            r.rotate(p[5], x, p[1]);
            r.rect(x - p[4], p[1] - p[4] * 0.55f, p[4] * 2, p[4] * 1.1f, p[4] * 0.55f, Color.withAlpha(0xFFF4A3BC, 0.75f * alpha));
            r.pop();
        }
    }

    private void drawButtons(Renderer2D r, Screen screen, double mouseX, double mouseY, float t, float delta, float centerX, float top) {
        int index = 0;
        for (GuiEventListener child : screen.children()) {
            if (!(child instanceof AbstractWidget widget) || !widget.visible) continue;
            if (hovers.size() <= index) hovers.add(new Animation(0));
            float in = Animation.easeOutBack(stage(t, 1.5f + index * 0.1f, 0.5f));
            if (in <= 0) {
                index++;
                continue;
            }
            boolean over = widget.active && mouseX >= widget.getX() && mouseX < widget.getX() + widget.getWidth()
                && mouseY >= widget.getY() && mouseY < widget.getY() + widget.getHeight();
            float hover = hovers.get(index).update(over ? 1 : 0, delta, 16);
            widget.setWidth(160);
            widget.setHeight(20);
            widget.setX(Math.round(centerX - 80));
            widget.setY(Math.round(top + index * 26));
            float x = widget.getX();
            float y = widget.getY() + (1 - in) * 10;
            float bw = widget.getWidth();
            float bh = widget.getHeight();
            r.pushAlpha(Math.min(1, in) * (widget.active ? 1 : 0.45f));
            r.shadow(x, y + 2, bw, bh, 4, 8, 0x33000000);
            r.rect(x, y, bw, bh, 4, Color.lerp(0xF0201615, 0xF02A1A19, hover));
            r.rect(x, y, 3 + 3 * hover, bh, 4, 0, 0, 4, VERMILION);
            if (hover > 0.01f) r.outline(x, y, bw, bh, 4, 0.8f, Color.withAlpha(VERMILION, hover));
            String label = widget.getMessage().getString();
            float lw = Theme.MEDIUM.width(label, 9.5f);
            r.text(Theme.MEDIUM, label, x + bw / 2 - lw / 2 + hover * 2, Theme.textY(Theme.MEDIUM, 9.5f, y + bh / 2), 9.5f, PAPER);
            r.popAlpha();
            index++;
        }
    }
}
