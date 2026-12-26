package dev.core.module.presets;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.core.module.Module;
import dev.core.module.setting.Setting;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Named presets of a module's settings, stored as {@code <gameDir>/ruhtles/presets/<module>.json}:
 * {@code {"Preset name": {"Setting": value, ...}, ...}} in insertion order. Values are written by
 * {@link Setting#save()} and read back by {@link Setting#load(JsonElement)}, the same as configs.
 */
public final class ModulePresets {
    public static final String PREFIX = "ruhtles-preset:";
    public static final int MAX_NAME = 32;
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-presets");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

    /** The outcome of an import: how many settings were applied and which names were skipped. */
    public record Import(String module, @Nullable String name, JsonObject settings, int applied, List<String> skipped) {}

    private ModulePresets() {
    }

    private static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("ruhtles").resolve("presets");
    }

    private static Path file(Module module) {
        return dir().resolve(module.name.replaceAll("[^A-Za-z0-9_\\- ]", "_") + ".json");
    }

    private static JsonObject readAll(Module module) {
        Path file = file(module);
        if (!Files.isRegularFile(file)) return new JsonObject();
        try {
            JsonElement json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            return json.isJsonObject() ? json.getAsJsonObject() : new JsonObject();
        } catch (Exception e) {
            LOGGER.warn("Could not read presets of {}", module.name, e);
            return new JsonObject();
        }
    }

    private static boolean writeAll(Module module, JsonObject all) {
        try {
            Files.createDirectories(dir());
            Path file = file(module);
            if (all.isEmpty()) {
                Files.deleteIfExists(file);
                return true;
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(all), StandardCharsets.UTF_8);
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (Exception e) {
            LOGGER.warn("Could not save presets of {}", module.name, e);
            return false;
        }
    }

    public static String cleanName(String name) {
        String n = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        return n.length() > MAX_NAME ? n.substring(0, MAX_NAME) : n;
    }

    public static List<String> list(Module module) {
        return new ArrayList<>(readAll(module).keySet());
    }

    public static boolean exists(Module module, String name) {
        return readAll(module).has(name);
    }

    /** The module's current settings, every one (the bind is not part of a preset). */
    public static JsonObject capture(Module module) {
        JsonObject json = new JsonObject();
        for (Setting<?> setting : module.getSettings()) json.add(setting.name, setting.save());
        return json;
    }

    public static boolean save(Module module, String name) {
        name = cleanName(name);
        if (name.isEmpty()) return false;
        JsonObject all = readAll(module);
        all.add(name, capture(module));
        return writeAll(module, all);
    }

    public static boolean saveRaw(Module module, String name, JsonObject settings) {
        name = cleanName(name);
        if (name.isEmpty()) return false;
        JsonObject all = readAll(module);
        all.add(name, settings);
        return writeAll(module, all);
    }

    public static boolean apply(Module module, String name) {
        JsonElement preset = readAll(module).get(name);
        if (preset == null || !preset.isJsonObject()) return false;
        applyJson(module, preset.getAsJsonObject(), new ArrayList<>());
        return true;
    }

    public static boolean delete(Module module, String name) {
        JsonObject all = readAll(module);
        if (all.remove(name) == null) return false;
        return writeAll(module, all);
    }

    public static boolean rename(Module module, String from, String to) {
        to = cleanName(to);
        if (to.isEmpty()) return false;
        JsonObject all = readAll(module);
        if (!all.has(from) || all.has(to) && !to.equals(from)) return false;
        JsonObject renamed = new JsonObject();
        for (Map.Entry<String, JsonElement> e : all.entrySet()) renamed.add(e.getKey().equals(from) ? to : e.getKey(), e.getValue());
        return writeAll(module, renamed);
    }

    /** Applies matching settings, returns how many loaded; unknown or invalid names go to {@code skipped}. */
    public static int applyJson(Module module, JsonObject settings, List<String> skipped) {
        int applied = 0;
        for (Map.Entry<String, JsonElement> e : settings.entrySet()) {
            Setting<?> setting = find(module, e.getKey());
            if (setting == null) {
                skipped.add(e.getKey());
                continue;
            }
            try {
                if (setting.load(e.getValue())) applied++;
                else skipped.add(e.getKey());
            } catch (Exception ex) {
                skipped.add(e.getKey());
            }
        }
        return applied;
    }

    private static @Nullable Setting<?> find(Module module, String key) {
        for (Setting<?> setting : module.getSettings()) {
            if (setting.name.equalsIgnoreCase(key)) return setting;
            for (String alias : setting.aliases()) if (alias.equalsIgnoreCase(key)) return setting;
        }
        return null;
    }

    /** A clipboard code of a saved preset, or of the current settings when {@code name} is null. */
    public static @Nullable String export(Module module, @Nullable String name) {
        JsonObject settings;
        if (name == null) settings = capture(module);
        else {
            JsonElement preset = readAll(module).get(name);
            if (preset == null || !preset.isJsonObject()) return null;
            settings = preset.getAsJsonObject();
        }
        JsonObject json = new JsonObject();
        json.addProperty("module", module.name);
        if (name != null) json.addProperty("name", name);
        json.add("settings", settings);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(COMPACT.toJson(json).getBytes(StandardCharsets.UTF_8));
    }

    /** Decodes a clipboard code, or returns null when it is not a preset code. Throws nothing. */
    public static @Nullable JsonObject decode(String code) {
        if (code == null) return null;
        String text = code.strip();
        if (!text.startsWith(PREFIX)) return null;
        try {
            String body = text.substring(PREFIX.length()).replaceAll("\\s", "");
            byte[] bytes;
            try {
                bytes = Base64.getUrlDecoder().decode(body);
            } catch (IllegalArgumentException e) {
                bytes = Base64.getDecoder().decode(body);
            }
            JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!json.isJsonObject()) return null;
            JsonObject object = json.getAsJsonObject();
            if (!object.has("module") || !object.has("settings") || !object.get("settings").isJsonObject()) return null;
            return object;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Applies a clipboard code to the module. Returns null when the code is not a preset or belongs to another
     * module (check {@link #decode} for which). When {@code saveAs} is not null it is also stored as that preset.
     */
    public static @Nullable Import importCode(Module module, String code, boolean apply) {
        JsonObject json = decode(code);
        if (json == null) return null;
        String target = json.get("module").getAsString();
        if (!target.equalsIgnoreCase(module.name)) return null;
        String name = json.has("name") && json.get("name").isJsonPrimitive() ? cleanName(json.get("name").getAsString()) : null;
        JsonObject settings = json.getAsJsonObject("settings");
        List<String> skipped = new ArrayList<>();
        int applied = 0;
        if (apply) applied = applyJson(module, settings, skipped);
        else for (String key : settings.keySet()) if (find(module, key) == null) skipped.add(key);
        JsonObject known = new JsonObject();
        for (Map.Entry<String, JsonElement> e : settings.entrySet()) if (find(module, e.getKey()) != null) known.add(e.getKey(), e.getValue());
        return new Import(target, name == null || name.isEmpty() ? null : name, known, applied, skipped);
    }

    public static String uniqueName(Module module, String base) {
        List<String> names = list(module);
        String name = cleanName(base);
        if (name.isEmpty()) name = "Preset";
        if (!names.contains(name)) return name;
        for (int i = 2; ; i++) {
            String candidate = cleanName(name + " " + i);
            if (!names.contains(candidate)) return candidate;
        }
    }
}
