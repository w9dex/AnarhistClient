package dev.tools;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Tune {
    private static final Map<String, Float> VALUES = new ConcurrentHashMap<>();

    private Tune() {
    }

    public static float get(String key, float fallback) {
        Float value = VALUES.get(key);
        return value != null ? value : fallback;
    }

    public static void set(String key, float value) {
        VALUES.put(key, value);
    }

    public static void clear() {
        VALUES.clear();
    }

    public static Map<String, Float> all() {
        return Map.copyOf(VALUES);
    }
}
