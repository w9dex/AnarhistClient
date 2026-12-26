package dev.features.browser;

import com.mojang.blaze3d.platform.InputConstants;

import java.awt.event.KeyEvent;

final class KeyMap {
    private static final int[] SCAN = new int[256];
    private static final int[] VK = new int[256];

    private KeyMap() {
    }

    private static void put(int key, int scan, int vk) {
        SCAN[key] = scan;
        VK[key] = vk;
    }

    static {
        int[] letters = { 0x1E, 0x30, 0x2E, 0x20, 0x12, 0x21, 0x22, 0x23, 0x17, 0x24, 0x25, 0x26, 0x32, 0x31, 0x18, 0x19, 0x10, 0x13, 0x1F, 0x14, 0x16, 0x2F, 0x11, 0x2D, 0x15, 0x2C };
        for (int i = 0; i < 26; i++) put(InputConstants.KEY_A + i, letters[i], KeyEvent.VK_A + i);
        for (int i = 0; i < 9; i++) put(InputConstants.KEY_1 + i, 0x02 + i, KeyEvent.VK_1 + i);
        put(InputConstants.KEY_0, 0x0B, KeyEvent.VK_0);
        for (int i = 0; i < 10; i++) put(InputConstants.KEY_F1 + i, 0x3B + i, KeyEvent.VK_F1 + i);
        put(InputConstants.KEY_F11, 0x57, KeyEvent.VK_F11);
        put(InputConstants.KEY_F12, 0x58, KeyEvent.VK_F12);

        put(InputConstants.KEY_RETURN, 0x1C, KeyEvent.VK_ENTER);
        put(InputConstants.KEY_NUMPADENTER, 0x1C, KeyEvent.VK_ENTER);
        put(InputConstants.KEY_ESCAPE, 0x01, KeyEvent.VK_ESCAPE);
        put(InputConstants.KEY_BACKSPACE, 0x0E, KeyEvent.VK_BACK_SPACE);
        put(InputConstants.KEY_TAB, 0x0F, KeyEvent.VK_TAB);
        put(InputConstants.KEY_SPACE, 0x39, KeyEvent.VK_SPACE);
        put(InputConstants.KEY_MINUS, 0x0C, KeyEvent.VK_MINUS);
        put(InputConstants.KEY_EQUALS, 0x0D, KeyEvent.VK_EQUALS);
        put(InputConstants.KEY_LBRACKET, 0x1A, KeyEvent.VK_OPEN_BRACKET);
        put(InputConstants.KEY_RBRACKET, 0x1B, KeyEvent.VK_CLOSE_BRACKET);
        put(InputConstants.KEY_BACKSLASH, 0x2B, KeyEvent.VK_BACK_SLASH);
        put(InputConstants.KEY_SEMICOLON, 0x27, KeyEvent.VK_SEMICOLON);
        put(InputConstants.KEY_APOSTROPHE, 0x28, KeyEvent.VK_QUOTE);
        put(InputConstants.KEY_GRAVE, 0x29, KeyEvent.VK_BACK_QUOTE);
        put(InputConstants.KEY_COMMA, 0x33, KeyEvent.VK_COMMA);
        put(InputConstants.KEY_PERIOD, 0x34, KeyEvent.VK_PERIOD);
        put(InputConstants.KEY_SLASH, 0x35, KeyEvent.VK_SLASH);

        put(InputConstants.KEY_INSERT, 0x52, KeyEvent.VK_INSERT);
        put(InputConstants.KEY_DELETE, 0x53, KeyEvent.VK_DELETE);
        put(InputConstants.KEY_HOME, 0x47, KeyEvent.VK_HOME);
        put(InputConstants.KEY_END, 0x4F, KeyEvent.VK_END);
        put(InputConstants.KEY_PAGEUP, 0x49, KeyEvent.VK_PAGE_UP);
        put(InputConstants.KEY_PAGEDOWN, 0x51, KeyEvent.VK_PAGE_DOWN);
        put(InputConstants.KEY_UP, 0x48, KeyEvent.VK_UP);
        put(InputConstants.KEY_DOWN, 0x50, KeyEvent.VK_DOWN);
        put(InputConstants.KEY_LEFT, 0x4B, KeyEvent.VK_LEFT);
        put(InputConstants.KEY_RIGHT, 0x4D, KeyEvent.VK_RIGHT);

        put(InputConstants.KEY_LCONTROL, 0x1D, KeyEvent.VK_CONTROL);
        put(InputConstants.KEY_RCONTROL, 0x1D, KeyEvent.VK_CONTROL);
        put(InputConstants.KEY_LSHIFT, 0x2A, KeyEvent.VK_SHIFT);
        put(InputConstants.KEY_RSHIFT, 0x36, KeyEvent.VK_SHIFT);
        put(InputConstants.KEY_LALT, 0x38, KeyEvent.VK_ALT);
        put(InputConstants.KEY_RALT, 0x38, KeyEvent.VK_ALT);
        if (Chromium.MAC) {
            put(InputConstants.KEY_LGUI, 0x5B, KeyEvent.VK_META);
            put(InputConstants.KEY_RGUI, 0x5C, KeyEvent.VK_META);
        }
        put(InputConstants.KEY_MULTIPLY, 0x37, KeyEvent.VK_MULTIPLY);
        put(InputConstants.KEY_ADD, 0x4E, KeyEvent.VK_ADD);
    }

    static char macChar(int key) {
        if (key >= InputConstants.KEY_A && key <= InputConstants.KEY_Z) return (char) ('a' + key - InputConstants.KEY_A);
        if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9) return (char) ('1' + key - InputConstants.KEY_1);
        return switch (key) {
            case InputConstants.KEY_0 -> '0';
            case InputConstants.KEY_SPACE -> ' ';
            case InputConstants.KEY_MINUS -> '-';
            case InputConstants.KEY_EQUALS -> '=';
            case InputConstants.KEY_LBRACKET -> '[';
            case InputConstants.KEY_RBRACKET -> ']';
            case InputConstants.KEY_BACKSLASH -> '\\';
            case InputConstants.KEY_SEMICOLON -> ';';
            case InputConstants.KEY_APOSTROPHE -> '\'';
            case InputConstants.KEY_GRAVE -> '`';
            case InputConstants.KEY_COMMA -> ',';
            case InputConstants.KEY_PERIOD -> '.';
            case InputConstants.KEY_SLASH -> '/';
            default -> 0;
        };
    }

    static int scanCode(int key) {
        return key >= 0 && key < SCAN.length ? SCAN[key] : 0;
    }

    static int virtualKey(int key) {
        return key >= 0 && key < VK.length ? VK[key] : KeyEvent.VK_UNDEFINED;
    }

    static int location(int key) {
        if (key == InputConstants.KEY_LCONTROL || key == InputConstants.KEY_LSHIFT || key == InputConstants.KEY_LALT) return KeyEvent.KEY_LOCATION_LEFT;
        if (key == InputConstants.KEY_RCONTROL || key == InputConstants.KEY_RSHIFT || key == InputConstants.KEY_RALT) return KeyEvent.KEY_LOCATION_RIGHT;
        if (key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_MULTIPLY || key == InputConstants.KEY_ADD) return KeyEvent.KEY_LOCATION_NUMPAD;
        return KeyEvent.KEY_LOCATION_STANDARD;
    }
}
