package dev.core.module.setting;

import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public abstract class Setting<T> {
    public final String name;
    public final String description;
    public final T defaultValue;

    protected T value;
    private BooleanSupplier visibility = () -> true;
    private final List<Consumer<T>> listeners = new ArrayList<>();
    private final List<String> aliases = new ArrayList<>();

    protected Setting(String name, String description, T defaultValue) {
        this.name = name;
        this.description = description;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public T get() {
        return value;
    }

    public void set(T value) {
        T next = validate(value);
        if (next.equals(this.value)) return;

        this.value = next;
        for (Consumer<T> listener : listeners) listener.accept(next);
    }

    public void reset() {
        set(defaultValue);
    }

    protected T validate(T value) {
        return value;
    }

    public abstract JsonElement save();

    public abstract boolean load(JsonElement element);

    public BooleanSupplier visibility() {
        return visibility;
    }

    public boolean isVisible() {
        return visibility.getAsBoolean();
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S visibleWhen(BooleanSupplier condition) {
        visibility = condition;
        return (S) this;
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S onChange(Consumer<T> listener) {
        listeners.add(listener);
        return (S) this;
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S alias(String... names) {
        Collections.addAll(aliases, names);
        return (S) this;
    }

    public List<String> aliases() {
        return Collections.unmodifiableList(aliases);
    }
}
