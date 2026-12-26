package dev.core.module.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.List;

public class ModeSetting extends Setting<String> {
    public final List<String> modes;

    public ModeSetting(String name, String description, String defaultValue, List<String> modes) {
        super(name, description, defaultValue);
        this.modes = List.copyOf(modes);
        if (!this.modes.contains(defaultValue)) throw new IllegalArgumentException(defaultValue + " is not one of " + this.modes);
    }

    public ModeSetting(String name, String defaultValue, String... modes) {
        this(name, "", defaultValue, List.of(modes));
    }

    @Override
    protected String validate(String value) {
        return modes.contains(value) ? value : this.value;
    }

    public boolean is(String mode) {
        return value.equals(mode);
    }

    public void cycle(int direction) {
        int index = Math.floorMod(modes.indexOf(value) + direction, modes.size());
        set(modes.get(index));
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement element) {
        if (!(element instanceof JsonPrimitive primitive) || !primitive.isString()) return false;

        String saved = primitive.getAsString();
        for (String mode : modes) {
            if (mode.equalsIgnoreCase(saved)) {
                set(mode);
                return true;
            }
        }

        return false;
    }
}
