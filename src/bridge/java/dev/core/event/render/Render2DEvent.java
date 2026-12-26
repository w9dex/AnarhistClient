package dev.core.event.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public class Render2DEvent {
    private static final Render2DEvent INSTANCE = new Render2DEvent();

    public GuiGraphicsExtractor graphics;
    public float tickDelta;

    public static Render2DEvent get(GuiGraphicsExtractor graphics, float tickDelta) {
        INSTANCE.graphics = graphics;
        INSTANCE.tickDelta = tickDelta;
        return INSTANCE;
    }
}
