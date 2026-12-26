package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.core.module.setting.ModeSetting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

public class SegmentedComponent extends Component<ModeSetting> {
    private static final float HEIGHT = 34;
    private static final float BOX_Y = 5;
    private static final float BOX_HEIGHT = 24;

    private final Animation picked;
    private final Spring pop = new Spring(0);
    private final boolean labeled;
    private float boxX;
    private float boxWidth;

    public SegmentedComponent(ModeSetting setting) {
        this(setting, true);
    }

    public SegmentedComponent(ModeSetting setting, boolean labeled) {
        super(setting);
        this.labeled = labeled;
        picked = new Animation(Math.max(0, setting.modes.indexOf(setting.get())));
    }

    @Override
    public float height() {
        return HEIGHT;
    }

    @Override
    public Kind kind() {
        return Kind.INLINE;
    }

    private float segmentWidth() {
        float widest = 0;
        for (String mode : setting.modes) widest = Math.max(widest, Theme.MEDIUM.width(Lang.tr(mode), Theme.LABEL_SIZE - 1));
        return widest + 20;
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        if (labeled) label(r, x, y + HEIGHT / 2, 0);
        int count = setting.modes.size();
        float segment = labeled ? segmentWidth() : width / count;
        boxWidth = segment * count;
        boxX = x + width - boxWidth;
        float boxY = y + BOX_Y;
        r.rect(boxX, boxY, boxWidth, BOX_HEIGHT, 6, Theme.FIELD);

        int target = Math.max(0, setting.modes.indexOf(setting.get()));
        float at = context.animate(picked, target, 1.3f);
        float bounce = context.spring(pop, 0, 600, 15);
        float stretch = Math.min(1, Math.abs(target - at)) * segment * 0.35f;
        float squash = bounce * 10;
        r.rect(boxX + at * segment + 2 - stretch / 2 + squash, boxY + 2 + squash * 0.5f, segment - 4 + stretch - squash * 2, BOX_HEIGHT - 4 - squash, 5, 0x30FFFFFF);
        for (int i = 0; i < count; i++) {
            String mode = Lang.tr(setting.modes.get(i));
            float near = Animation.clamp01(1 - Math.abs(at - i));
            float size = Theme.LABEL_SIZE - 1;
            float textX = boxX + i * segment + segment / 2 - Theme.MEDIUM.width(mode, size) / 2;
            r.text(Theme.MEDIUM, mode, textX, Theme.textY(Theme.MEDIUM, size, boxY + BOX_HEIGHT / 2), size, Color.lerp(Theme.MUTED, Theme.TEXT, near));
        }
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT || boxWidth <= 0) return false;
        if (mouseX < boxX || mouseX >= boxX + boxWidth || mouseY < y + BOX_Y || mouseY >= y + BOX_Y + BOX_HEIGHT) return false;
        int index = (int) ((mouseX - boxX) / (boxWidth / setting.modes.size()));
        if (index >= 0 && index < setting.modes.size()) {
            if (!setting.is(setting.modes.get(index))) {
                pop.kick(4);
                boolean forward = index > setting.modes.indexOf(setting.get());
                dev.features.visuals.world.Sounds.ui(forward ? dev.game.ClientSounds.Sound.MODE_NEXT : dev.game.ClientSounds.Sound.MODE_PREV);
            }
            setting.set(setting.modes.get(index));
        }
        return true;
    }
}
