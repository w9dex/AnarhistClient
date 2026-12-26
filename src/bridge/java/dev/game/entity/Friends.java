package dev.game.entity;

import dev.boot.Ruhtles;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public final class Friends {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/friends");
    private static final Set<String> NAMES = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private static boolean loaded;

    private Friends() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("friends.txt");
    }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (Files.exists(file())) {
                for (String line : Files.readAllLines(file(), StandardCharsets.UTF_8)) {
                    if (!line.isBlank()) NAMES.add(line.trim());
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read the friend list", e);
        }
    }

    private static synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), new ArrayList<>(NAMES), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Could not save the friend list", e);
        }
    }

    public static synchronized boolean isFriend(String name) {
        load();
        return NAMES.contains(name);
    }

    public static synchronized boolean add(String name) {
        load();
        boolean added = NAMES.add(name.trim());
        if (added) {
            save();
            dev.features.visuals.world.Sounds.alert(dev.game.ClientSounds.Sound.FRIEND_ADD);
        }
        return added;
    }

    public static synchronized boolean remove(String name) {
        load();
        boolean removed = NAMES.remove(name.trim());
        if (removed) {
            save();
            dev.features.visuals.world.Sounds.alert(dev.game.ClientSounds.Sound.FRIEND_REMOVE);
        }
        return removed;
    }

    public static synchronized List<String> all() {
        load();
        return new ArrayList<>(NAMES);
    }

    public static synchronized void clear() {
        load();
        NAMES.clear();
        save();
    }

    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    static Collection<String> raw() {
        return NAMES;
    }
}
