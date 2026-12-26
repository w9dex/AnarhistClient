package dev.core.module.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.gfx.canvas.Renderer2D;

public class PreviewSetting extends Setting<Boolean> {
    public interface Painter {
        void paint(Renderer2D r, float x, float y, float width, float height, float time, float mouseX, float mouseY);

        default boolean press(float mouseX, float mouseY, int button) {
            return false;
        }

        default void release(float mouseX, float mouseY) {
        }

        default void host(dev.ui.clickgui.PopoverHost host) {
        }
    }

    public final Painter painter;
    public final float height;

    public PreviewSetting(String name, float height, Painter painter) {
        super(name, "", true);
        this.height = height;
        this.painter = painter;
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(true);
    }

    @Override
    public boolean load(JsonElement element) {
        return true;
    }
}
