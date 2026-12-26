package dev.ui.kit;

import com.mojang.blaze3d.platform.InputConstants;

public final class Keys {
    private static final int NUMPAD_MINUS = 86;
    private static final int NUMPAD_DOT = 99;

    private Keys() {
    }

    public static int digit(int key) {
        if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9) return key - InputConstants.KEY_1 + 1;
        if (key == InputConstants.KEY_0 || key == InputConstants.KEY_NUMPAD0) return 0;
        if (key >= InputConstants.KEY_NUMPAD1 && key <= InputConstants.KEY_NUMPAD9) return key - InputConstants.KEY_NUMPAD1 + 1;
        return -1;
    }

    public static boolean isMinus(int key) {
        return key == InputConstants.KEY_MINUS || key == NUMPAD_MINUS;
    }

    public static boolean isDot(int key) {
        return key == InputConstants.KEY_PERIOD || key == InputConstants.KEY_COMMA || key == NUMPAD_DOT || key == InputConstants.KEY_NUMPADCOMMA;
    }

    public static boolean isEnter(int key) {
        return key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
    }

    public static boolean shiftDown() {
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }
}
