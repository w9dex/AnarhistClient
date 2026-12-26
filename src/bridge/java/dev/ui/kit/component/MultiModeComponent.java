package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.clickgui.PopoverHost;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.core.module.setting.MultiModeSetting;
import dev.gfx.canvas.Renderer2D;

public class MultiModeComponent extends Component<MultiModeSetting> {
    private static final float HEIGHT = 34;
    private static final float BOX_Y = 5;

    private final Animation open = new Animation(0);
    private final Animation boxWidth;
    private final Animation boxHover = new Animation(0);
    private final Spring pop = new Spring(0);
    private final TextSwap value = new TextSwap();
    private PopoverHost popovers;
    private boolean wantsOpen;
    private @org.jspecify.annotations.Nullable String lastSummary;

    public MultiModeComponent(MultiModeSetting setting) {
        super(setting);
        boxWidth = new Animation(Dropdown.boxWidth(summary()));
    }

    @Override
    public float height() {
        return HEIGHT;
    }

    @Override
    public Kind kind() {
        return Kind.INLINE;
    }

    private String summary() {
        int count = setting.get().size();
        if (count == 0) return Lang.tr("None");
        if (count == setting.modes.size() && count > 1) return Lang.tr("All");
        if (count == 1) return Lang.tr(setting.get().iterator().next());
        return Lang.format("%d selected", count);
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        popovers = context.popovers;
        if (wantsOpen) {
            wantsOpen = false;
            boolean wasOpen = popovers.isOpen(this);
            popovers.toggle(new Dropdown.Menu(this, setting.modes, i -> setting.isEnabled(setting.modes.get(i)),
                i -> {
                    setting.toggle(setting.modes.get(i));
                    dev.features.visuals.world.Sounds.ui(setting.isEnabled(setting.modes.get(i)) ? dev.game.ClientSounds.Sound.CHECKBOX_ON : dev.game.ClientSounds.Sound.CHECKBOX_OFF);
                }, true, anchor(), popovers::close));
            dev.features.visuals.world.Sounds.ui(wasOpen ? dev.game.ClientSounds.Sound.DROPDOWN_CLOSE : dev.game.ClientSounds.Sound.DROPDOWN_OPEN);
        }

        float progress = context.animate(open, popovers.isOpen(this) ? 1 : 0, 1.3f);
        label(r, x, y + HEIGHT / 2, progress);

        String summary = summary();
        if (!summary.equals(lastSummary)) {
            if (lastSummary != null) pop.kick(3);
            lastSummary = summary;
        }
        float width = context.animate(boxWidth, Dropdown.boxWidth(summary), 1.2f);
        float boxX = this.x + this.width - width;
        boolean overBox = context.isHovered(boxX, y + BOX_Y, width, Dropdown.BOX_HEIGHT);
        float boxLight = context.animate(boxHover, overBox ? 1 : hover.get() * 0.4f, 1.5f);
        float bounce = context.spring(pop, 0, 600, 16);
        float centerX = boxX + width / 2;
        float centerY = y + BOX_Y + Dropdown.BOX_HEIGHT / 2;
        float scale = 1 + bounce * 0.25f;
        r.push();
        r.translate(centerX, centerY);
        r.scale(scale, scale);
        r.translate(-centerX, -centerY);
        Dropdown.drawBox(r, boxX, y + BOX_Y, width, summary, boxLight, progress, value, context.delta);
        r.pop();
    }

    private Dropdown.Menu.Anchor anchor() {
        return new Dropdown.Menu.Anchor() {
            @Override
            public float boxX() {
                return x + width - boxWidth.get();
            }

            @Override
            public float boxY() {
                return y + BOX_Y;
            }

            @Override
            public float boxWidth() {
                return boxWidth.get();
            }
        };
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;
        if (button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) return false;
        wantsOpen = true;
        return true;
    }
}
