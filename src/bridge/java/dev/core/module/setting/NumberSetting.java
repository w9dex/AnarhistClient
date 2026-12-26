package dev.core.module.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

public class NumberSetting extends Setting<Double> {
    public final double min;
    public final double max;
    public final double step;
    private final int decimals;

    public NumberSetting(String name, String description, double defaultValue, double min, double max, double step) {
        super(name, description, defaultValue);
        if (min >= max) throw new IllegalArgumentException("min must be smaller than max");
        if (step <= 0) throw new IllegalArgumentException("step must be positive");

        this.min = min;
        this.max = max;
        this.step = step;
        this.decimals = Math.max(0, BigDecimal.valueOf(step).stripTrailingZeros().scale());
        this.value = validate(defaultValue);
    }

    public NumberSetting(String name, double defaultValue, double min, double max, double step) {
        this(name, "", defaultValue, min, max, step);
    }

    @Override
    protected Double validate(Double value) {
        double snapped = min + Math.round((value - min) / step) * step;
        return BigDecimal.valueOf(Math.clamp(snapped, min, max)).setScale(decimals, RoundingMode.HALF_UP).doubleValue();
    }

    public float getFloat() {
        return value.floatValue();
    }

    public int getInt() {
        return (int) Math.round(value);
    }

    public double progress() {
        return (value - min) / (max - min);
    }

    public void setProgress(double progress) {
        set(min + Math.clamp(progress, 0, 1) * (max - min));
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement element) {
        if (!(element instanceof JsonPrimitive primitive)) return false;

        double number;
        if (primitive.isNumber()) {
            number = primitive.getAsDouble();
        } else if (primitive.isString()) {
            try {
                number = Double.parseDouble(primitive.getAsString().trim());
            } catch (NumberFormatException e) {
                return false;
            }
        } else {
            return false;
        }

        if (!Double.isFinite(number)) return false;
        set(number);
        return true;
    }

    public String format() {
        return decimals == 0 ? Long.toString(Math.round(value)) : String.format(Locale.ROOT, "%." + decimals + "f", value);
    }
}
