package dev.features.visuals.screen;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.boot.Ruhtles;
import dev.core.module.Module;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

final class ModeStates {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("ruhtles").resolve("mode_states.json");

    private ModeStates() {
    }

    private static JsonObject read() {
        try {
            if (Files.isRegularFile(FILE)) return JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ignored) {
        }
        return new JsonObject();
    }

    static void remember(String mode) {
        JsonObject all = read();
        JsonArray on = new JsonArray();
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (module.isEnabled() && module.savesEnabledState()) on.add(module.name);
        }
        all.add(mode, on);
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, new Gson().toJson(all), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    static void restore(String mode) {
        JsonObject all = read();
        if (!all.has(mode)) return;
        Set<String> on = new HashSet<>();
        for (var name : all.getAsJsonArray(mode)) on.add(name.getAsString());
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (!module.savesEnabledState()) continue;
            boolean wanted = on.contains(module.name);
            if (module.isEnabled() != wanted) module.setEnabled(wanted);
        }
    }
}
