package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import dev.core.module.setting.KeybindSetting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

public class KeybindComponent extends Component<KeybindSetting> {
    private static final float HEIGHT = 30;
    private static final float CAP_HEIGHT = 20;
    private static final float CAP_MIN_WIDTH = 23;

    private final Animation listen = new Animation(0);
    private final Animation capWidth;
    private final Spring press = new Spring(0);
    private final Animation bound;
    private final TextSwap keyText = new TextSwap();
    private boolean listening;

    public KeybindComponent(KeybindSetting setting) {
        super(setting);
        capWidth = new Animation(width(text()));
        bound = new Animation(setting.isBound() ? 1 : 0);
    }

    @Override
    public float height() {
        return HEIGHT;
    }

    @Override
    public Kind kind() {
        return Kind.INLINE;
    }

    private String text() {
        return setting.isBound() ? setting.keyName() : Lang.tr("None");
    }

    private static float width(String text) {
        return Math.max(CAP_MIN_WIDTH, Theme.MEDIUM.width(text, Theme.LABEL_SIZE) + 14);
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        float waiting = context.animate(listen, listening ? 1 : 0, 1.3f);
        label(r, x, y + HEIGHT / 2, waiting);

        String text = text();
        context.animate(bound, setting.isBound() ? 1 : 0, 1.3f);
        if (!listening) keyText.update(text, context.delta);
        float targetWidth = listening ? Math.max(width(text), 34) : width(text);
        float capWidth = context.animate(this.capWidth, targetWidth, 1.3f);
        float pressed = context.spring(press, 0, 700, 20);
        float capX = x + width - capWidth;
        float capY = y + (HEIGHT - CAP_HEIGHT) / 2 + pressed * 2;

        r.rect(capX, capY, capWidth, CAP_HEIGHT, 5, Color.lerp(Theme.KEY, 0x1FFFFFFF, Math.max(hover.get(), waiting)));
        if (waiting > 0.01f) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(context.time * 6);
            r.outline(capX, capY, capWidth, CAP_HEIGHT, 5, 1, Color.multiplyAlpha(context.theme.accent, waiting * pulse));
        }

        float centerY = capY + CAP_HEIGHT / 2;
        if (listening) {
            for (int i = 0; i < 3; i++) {
                float hop = (float) Math.max(0, Math.sin(context.time * 7 - i * 0.7)) * 2.2f;
                r.circle(capX + capWidth / 2 + (i - 1) * 5, centerY - hop, 1.3f, Color.multiplyAlpha(Theme.TEXT, waiting));
            }
        } else {
            int color = Color.lerp(Theme.MUTED, Theme.TEXT, bound.get());
            r.pushAlpha(1 - waiting);
            boolean rolling = keyText.progress() < 1;
            if (rolling) r.pushClip(capX, capY, capWidth, CAP_HEIGHT);
            keyText.draw(r, Theme.MEDIUM, capX + capWidth / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, color, 0.5f);
            if (rolling) r.popClip();
            r.popAlpha();
        }
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) {
            listening = false;
            return false;
        }

        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            listening = !listening;
            dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.BIND_CLICK);
            if (listening) dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.BIND_LISTEN, 0.8f);
        } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            listening = false;
            setting.set(KeybindSetting.NONE);
            dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.BIND_CANCEL);
        } else {
            return false;
        }

        press.kick(3);
        return true;
    }

    @Override
    public boolean keyPressed(int key) {
        if (!listening) return false;
        listening = false;
        press.kick(4);

        if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_ESCAPE) {
            if (key != InputConstants.KEY_ESCAPE) setting.set(KeybindSetting.NONE);
            dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.BIND_CANCEL);
            return true;
        }
        setting.set(key);
        dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.BIND_SET);
        return true;
    }

    @Override
    public void cancelInput() {
        listening = false;
    }

    @Override
    public boolean isCapturingKeys() {
        return listening;
    }
}
