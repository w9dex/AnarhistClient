package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Particles;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.core.module.setting.BooleanSetting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

public class BooleanComponent extends Component<BooleanSetting> {
    private static final float BOX = 14;
    private static final float LABEL_OFFSET = 22.5f;

    private final Animation state;
    private final Animation stroke;
    private final Spring pop = new Spring(0);
    private boolean burst;

    public BooleanComponent(BooleanSetting setting) {
        super(setting);
        state = new Animation(setting.isEnabled() ? 1 : 0);
        stroke = new Animation(setting.isEnabled() ? 1 : 0);
    }

    @Override
    public float height() {
        return BOX;
    }

    @Override
    public Kind kind() {
        return Kind.CHECK;
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        boolean enabled = setting.isEnabled();
        float on = context.animate(state, enabled ? 1 : 0, 1.4f);
        float checked = enabled ? stroke.update(1, context.delta, context.theme.speed * 0.7f) : context.animate(stroke, 0, 2);
        float bounce = context.spring(pop, 0, 600, 16);

        float centerX = x + BOX / 2;
        float centerY = y + BOX / 2;
        float size = BOX * (1 + bounce * 0.5f);

        if (burst) {
            burst = false;
            context.particles.burst(centerX, centerY, 5, Particles.Kind.SPARKLE, context.theme.accent, 34);
        }

        float boxX = centerX - size / 2;
        float boxY = centerY - size / 2;
        float radius = 4 * size / BOX;
        if (on < 0.999f) r.outline(boxX + 0.5f, boxY + 0.5f, size - 1, size - 1, radius - 0.4f, 1, Color.lerp(Theme.CHECK_BORDER, 0x66FFFFFF, hover.get()));
        if (on > 0.001f) {
            float fill = size * Animation.easeOutBack(on);
            r.rect(centerX - fill / 2, centerY - fill / 2, fill, fill, radius * fill / size, Color.multiplyAlpha(context.theme.accent, Math.min(1, on * 1.5f)));
        }
        Icons.check(r, centerX, centerY, size, checked, context.theme.onAccent());

        int labelColor = Color.lerp(Theme.LABEL, Theme.TEXT, hover.get() * 0.45f);
        r.text(Theme.REGULAR, Lang.tr(setting.name), x + LABEL_OFFSET, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, labelColor);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT || !isOver(mouseX, mouseY)) return false;

        setting.toggle();
        dev.features.visuals.world.Sounds.ui(setting.isEnabled() ? dev.game.ClientSounds.Sound.CHECKBOX_ON : dev.game.ClientSounds.Sound.CHECKBOX_OFF);
        pop.kick(setting.isEnabled() ? 7 : -5);
        if (setting.isEnabled()) burst = true;
        return true;
    }
}
