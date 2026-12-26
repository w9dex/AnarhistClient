package dev.core.module.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class TextSetting extends Setting<String> {
    public static final int DEFAULT_MAX_LENGTH = 256;

    public final int maxLength;
    public final String placeholder;

    public TextSetting(String name, String description, String defaultValue, int maxLength, String placeholder) {
        super(name, description, defaultValue);
        this.maxLength = Math.max(1, maxLength);
        this.placeholder = placeholder;
        this.value = validate(defaultValue);
    }

    public TextSetting(String name, String description, String defaultValue) {
        this(name, description, defaultValue, DEFAULT_MAX_LENGTH, "");
    }

    public TextSetting(String name, String defaultValue) {
        this(name, "", defaultValue);
    }

    public boolean isEmpty() {
        return value.isBlank();
    }

    @Override
    protected String validate(String value) {
        if (value == null) return "";
        String line = value.replaceAll("[\\r\\n\\t]+", " ");
        if (line.codePointCount(0, line.length()) > maxLength) line = line.substring(0, line.offsetByCodePoints(0, maxLength));
        return line;
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement element) {
        if (!(element instanceof JsonPrimitive primitive)) return false;
        set(primitive.getAsString());
        return true;
    }
}
