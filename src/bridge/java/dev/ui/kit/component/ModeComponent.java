package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.clickgui.PopoverHost;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.core.module.setting.ModeSetting;
import dev.gfx.canvas.Renderer2D;

public class ModeComponent extends Component<ModeSetting> {
    private static final float HEIGHT = 34;
    private static final float BOX_Y = 5;

    private final Animation open = new Animation(0);
    private final Animation boxWidth;
    private final Animation boxHover = new Animation(0);
    private final Spring pop = new Spring(0);
    private final TextSwap value = new TextSwap();
    private PopoverHost popovers;
    private boolean wantsOpen;

    public ModeComponent(ModeSetting setting) {
        super(setting);
        boxWidth = new Animation(Dropdown.boxWidth(Lang.tr(setting.get())));
    }

    @Override
    public float height() {
        return HEIGHT;
    }

    @Override
    public Kind kind() {
        return Kind.INLINE;
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        popovers = context.popovers;
        if (wantsOpen) {
            wantsOpen = false;
            boolean wasOpen = popovers.isOpen(this);
            popovers.toggle(new Dropdown.Menu(this, setting.modes, i -> setting.is(setting.modes.get(i)),
                i -> {
                    setting.set(setting.modes.get(i));
                    dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.MODE_TOGGLE);
                }, false, anchor(), popovers::close));
            dev.features.visuals.world.Sounds.ui(wasOpen ? dev.game.ClientSounds.Sound.DROPDOWN_CLOSE : dev.game.ClientSounds.Sound.DROPDOWN_OPEN);
        }

        float progress = context.animate(open, popovers.isOpen(this) ? 1 : 0, 1.3f);
        label(r, x, y + HEIGHT / 2, progress);

        String shown = Lang.tr(setting.get());
        float width = context.animate(boxWidth, Dropdown.boxWidth(shown), 1.2f);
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
        Dropdown.drawBox(r, boxX, y + BOX_Y, width, shown, boxLight, progress, value, context.delta);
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

        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            wantsOpen = true;
        } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            setting.cycle(1);
            dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.MODE_NEXT);
            pop.kick(5);
        } else {
            return false;
        }

        return true;
    }

    @Override
    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        float boxX = x + width - boxWidth.get();
        if (mouseX < boxX || !isOver(mouseX, mouseY)) return false;
        setting.cycle(amount > 0 ? -1 : 1);
        if (amount > 0) value.backwards();
        pop.kick(amount > 0 ? -4 : 4);
        return true;
    }
}
