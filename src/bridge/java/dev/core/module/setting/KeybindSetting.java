package dev.core.module.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;

public class KeybindSetting extends Setting<Integer> {
    public static final int NONE = -1;
    public static final int MOUSE = 100000;

    public static int mouse(int button) {
        return MOUSE + button;
    }

    public static boolean isMouse(int value) {
        return value >= MOUSE;
    }
    private static final String NONE_NAME = "none";

    public KeybindSetting(String name, String description, int defaultValue) {
        super(name, description, defaultValue);
    }

    public KeybindSetting(String name, int defaultValue) {
        this(name, "", defaultValue);
    }

    public boolean isBound() {
        return value != NONE;
    }

    public boolean matches(int key) {
        return value != NONE && value == key;
    }

    public String keyName() {
        if (value == NONE) return "None";
        if (isMouse(value)) return "Mouse " + (value - MOUSE + 1);
        return InputConstants.Type.KEYBOARD.getOrCreate(value).getDisplayName().getString();
    }

    @Override
    public JsonElement save() {
        if (value == NONE) return new JsonPrimitive(NONE_NAME);
        if (isMouse(value)) return new JsonPrimitive("mouse." + (value - MOUSE));
        return new JsonPrimitive(InputConstants.Type.KEYBOARD.getOrCreate(value).getName());
    }

    @Override
    public boolean load(JsonElement element) {
        if (!(element instanceof JsonPrimitive primitive)) return false;

        if (primitive.isNumber()) {
            int key = primitive.getAsInt();
            set(key < 0 ? NONE : key);
            return true;
        }

        if (!primitive.isString()) return false;
        String name = primitive.getAsString().trim();
        if (name.equalsIgnoreCase(NONE_NAME) || name.isEmpty()) {
            set(NONE);
            return true;
        }
        if (name.startsWith("mouse.")) {
            try {
                set(mouse(Integer.parseInt(name.substring(6))));
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        try {
            InputConstants.Key key = InputConstants.getKey(name);
            if (key.getType() != InputConstants.Type.KEYBOARD || key == InputConstants.UNKNOWN) return false;
            set(key.getValue());
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
