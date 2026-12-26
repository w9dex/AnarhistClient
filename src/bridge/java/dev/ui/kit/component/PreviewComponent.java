package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.GuiContext;
import dev.core.module.setting.PreviewSetting;
import dev.gfx.canvas.Renderer2D;

public class PreviewComponent extends Component<PreviewSetting> {
    private static final long START = System.nanoTime();

    public PreviewComponent(PreviewSetting setting) {
        super(setting);
    }

    @Override
    public float height() {
        return setting.height + 8;
    }

    @Override
    public Kind kind() {
        return Kind.SLIDER;
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        setting.painter.host(context.popovers);
        float top = y + 4;
        float h = setting.height;
        r.rect(x, top, width, h, 6, 0x40000000);
        r.pushClip(x, top, width, h, 6);
        setting.painter.paint(r, x, top, width, h, (System.nanoTime() - START) / 1.0e9f, context.mouseX, context.mouseY);
        r.popClip();
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        return isOver(mouseX, mouseY) && setting.painter.press(mouseX, mouseY, button);
    }

    @Override
    public void mouseReleased(float mouseX, float mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) setting.painter.release(mouseX, mouseY);
    }
}
