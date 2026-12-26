package dev.core.module.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class MultiModeSetting extends Setting<Set<String>> {
    public final List<String> modes;

    public MultiModeSetting(String name, String description, List<String> modes, Collection<String> defaults) {
        super(name, description, Set.copyOf(defaults));
        this.modes = new java.util.concurrent.CopyOnWriteArrayList<>(modes);
        if (!this.modes.containsAll(defaults)) throw new IllegalArgumentException(defaults + " are not all in " + this.modes);
        this.value = validate(defaultValue);
    }

    public MultiModeSetting(String name, String description, List<String> modes, String... defaults) {
        this(name, description, modes, List.of(defaults));
    }

    @Override
    protected Set<String> validate(Set<String> value) {
        Set<String> valid = new LinkedHashSet<>();
        for (String mode : modes) {
            if (value.contains(mode)) valid.add(mode);
        }
        return Collections.unmodifiableSet(valid);
    }

    /** Saved entries no mode matches yet (HUD elements of scripts that load later), kept and saved back. */
    private final Set<String> pending = new LinkedHashSet<>();

    /** Adds a mode at runtime; it is on when a config saved it on, otherwise when on is true. */
    public void addMode(String mode, boolean on) {
        if (modes.contains(mode)) return;
        modes.add(mode);
        boolean saved = pending.removeIf(name -> name.equalsIgnoreCase(mode));
        if (saved || on) {
            Set<String> next = new LinkedHashSet<>(value);
            next.add(mode);
            set(next);
        }
    }

    /** Takes a runtime mode out, remembering whether it was on. */
    public void removeMode(String mode) {
        if (!modes.remove(mode)) return;
        if (value.contains(mode)) pending.add(mode);
        Set<String> next = new LinkedHashSet<>(value);
        next.remove(mode);
        value = Collections.unmodifiableSet(next);
    }

    public boolean isEnabled(String mode) {
        return value.contains(mode);
    }

    public void toggle(String mode) {
        Set<String> next = new LinkedHashSet<>(value);
        if (!next.remove(mode)) next.add(mode);
        set(next);
    }

    @Override
    public JsonElement save() {
        JsonArray array = new JsonArray();
        for (String mode : value) array.add(mode);
        for (String mode : pending) array.add(mode);
        return array;
    }

    @Override
    public boolean load(JsonElement element) {
        if (!(element instanceof JsonArray array)) return false;

        Set<String> loaded = new LinkedHashSet<>();
        pending.clear();
        for (JsonElement entry : array) {
            if (!(entry instanceof JsonPrimitive primitive) || !primitive.isString()) continue;
            for (String mode : modes) {
                if (mode.equalsIgnoreCase(primitive.getAsString())) loaded.add(mode);
            }
            if (modes.stream().noneMatch(mode -> mode.equalsIgnoreCase(primitive.getAsString()))) pending.add(primitive.getAsString());
        }

        set(loaded);
        return true;
    }
}
