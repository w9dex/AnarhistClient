package dev.core.event.render;

import dev.gfx.canvas.Renderer2D;

public class RenderOverlayEvent {
    private static final RenderOverlayEvent INSTANCE = new RenderOverlayEvent();

    public Renderer2D renderer;
    public float tickDelta;
    public double mouseX;
    public double mouseY;

    public static RenderOverlayEvent get(Renderer2D renderer, float tickDelta, double mouseX, double mouseY) {
        INSTANCE.renderer = renderer;
        INSTANCE.tickDelta = tickDelta;
        INSTANCE.mouseX = mouseX;
        INSTANCE.mouseY = mouseY;
        return INSTANCE;
    }
}
