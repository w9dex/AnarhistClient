package dev.core.module.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class BooleanSetting extends Setting<Boolean> {
    public BooleanSetting(String name, String description, boolean defaultValue) {
        super(name, description, defaultValue);
    }

    public BooleanSetting(String name, boolean defaultValue) {
        this(name, "", defaultValue);
    }

    public boolean isEnabled() {
        return value;
    }

    public void toggle() {
        set(!value);
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement element) {
        if (!(element instanceof JsonPrimitive primitive)) return false;

        if (primitive.isBoolean()) {
            set(primitive.getAsBoolean());
            return true;
        }

        if (primitive.isString()) {
            String text = primitive.getAsString();
            if (text.equalsIgnoreCase("true") || text.equalsIgnoreCase("false")) {
                set(Boolean.parseBoolean(text));
                return true;
            }
        }

        return false;
    }
}
