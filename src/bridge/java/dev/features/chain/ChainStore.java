package dev.features.chain;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.boot.Ruhtles;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ChainStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-chains");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Type TYPE = new TypeToken<ArrayList<Chain>>() { }.getType();
    private static @Nullable List<Chain> chains;

    private ChainStore() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("chains.json");
    }

    public static synchronized List<Chain> all() {
        if (chains != null) return chains;
        chains = new ArrayList<>();
        Path file = file();
        if (Files.isRegularFile(file)) {
            try {
                List<Chain> read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), TYPE);
                if (read != null) {
                    for (Chain chain : read) {
                        if (chain == null || chain.name == null) continue;
                        if (chain.steps == null) chain.steps = new ArrayList<>();
                        chain.steps.removeIf(step -> step == null || step.type == null);
                        for (Chain.Step step : chain.steps) {
                            if (step.text == null) step.text = "";
                            if (step.item == null) step.item = "";
                        }
                        chains.add(chain);
                    }
                }
            } catch (Exception e) {
                LOGGER.warn("Could not read chains.json", e);
            }
        }
        return chains;
    }

    public static synchronized @Nullable Chain find(String name) {
        String key = name.strip().toLowerCase(Locale.ROOT);
        for (Chain chain : all()) if (chain.name.toLowerCase(Locale.ROOT).equals(key)) return chain;
        for (Chain chain : all()) if (chain.name.toLowerCase(Locale.ROOT).startsWith(key)) return chain;
        return null;
    }

    public static synchronized String freeName(String base) {
        String name = base;
        int n = 2;
        while (exact(name)) name = base + " " + n++;
        return name;
    }

    private static boolean exact(String name) {
        for (Chain chain : all()) if (chain.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    public static synchronized void save() {
        if (chains == null) return;
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling("chains.json.tmp");
            Files.writeString(temp, GSON.toJson(chains, TYPE), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            LOGGER.warn("Could not save chains.json", e);
        }
    }
}
