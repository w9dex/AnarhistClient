package dev.core.event.render;

import net.minecraft.client.Camera;

public class Render3DEvent {
    private static final Render3DEvent INSTANCE = new Render3DEvent();

    public Camera camera;
    public float tickDelta;

    public static Render3DEvent get(Camera camera, float tickDelta) {
        INSTANCE.camera = camera;
        INSTANCE.tickDelta = tickDelta;
        return INSTANCE;
    }
}
