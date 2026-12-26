package dev.core.event.game;

import com.mojang.blaze3d.platform.InputConstants;

public enum KeyAction {
    Press,
    Release,
    Repeat;

    public static KeyAction get(int action) {
        return switch (action) {
            case InputConstants.RELEASE -> Release;
            case InputConstants.REPEAT -> Repeat;
            default -> Press;
        };
    }
}
