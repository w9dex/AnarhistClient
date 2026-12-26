package dev.core.module.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.lib.Color;
import dev.ui.kit.Theme;

public class ColorSetting extends Setting<Integer> {
    private static final String THEME = "theme";

    private boolean themeable = true;
    private boolean themed;

    public ColorSetting(String name, String description, int defaultValue) {
        super(name, description, defaultValue);
    }

    public ColorSetting(String name, int defaultValue) {
        this(name, "", defaultValue);
    }

    public int getColor() {
        return themed ? Color.withAlpha(Theme.accentNow(), Color.alpha(value)) : value;
    }

    public boolean isThemed() {
        return themed;
    }

    public boolean isThemeable() {
        return themeable;
    }

    public void setThemed(boolean themed) {
        this.themed = themeable && themed;
    }

    public ColorSetting withoutTheme() {
        themeable = false;
        return this;
    }

    @Override
    public void set(Integer value) {
        themed = false;
        super.set(value);
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(themed ? THEME : String.format("#%08X", value));
    }

    @Override
    public boolean load(JsonElement element) {
        if (!(element instanceof JsonPrimitive primitive)) return false;

        if (primitive.isString() && primitive.getAsString().equals(THEME)) {
            setThemed(true);
            return true;
        }

        if (primitive.isNumber()) {
            set((int) primitive.getAsLong());
            return true;
        }

        if (!primitive.isString()) return false;
        String text = primitive.getAsString().trim();
        if (text.startsWith("#")) text = text.substring(1);

        try {
            if (text.length() == 6) {
                set(0xFF000000 | Integer.parseInt(text, 16));
                return true;
            }

            if (text.length() == 8) {
                set((int) Long.parseLong(text, 16));
                return true;
            }
        } catch (NumberFormatException ignored) {
        }

        return false;
    }
}
