package dev.ui.kit;

import dev.boot.Ruhtles;
import dev.core.module.Module;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class GuiPrefs {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/gui");
    public static final int RECENT_SIZE = 5;

    private static final Set<String> FAVORITES = new LinkedHashSet<>();
    private static final List<String> RECENT = new ArrayList<>();
    private static final java.util.Map<String, List<String>> ORDERS = new java.util.TreeMap<>();
    private static boolean tutorialDone;
    private static boolean introDone;
    private static int gestureHints;
    private static int musicHints;
    private static boolean russian;
    private static boolean sidebarExpanded;
    private static boolean loaded;

    private GuiPrefs() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("gui.txt");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(file())) return;
            for (String line : Files.readAllLines(file(), StandardCharsets.UTF_8)) {
                int split = line.indexOf(':');
                if (split <= 0) continue;
                String key = line.substring(0, split).trim();
                String value = line.substring(split + 1).trim();
                switch (key) {
                    case "favorite" -> FAVORITES.add(value);
                    case "recent" -> {
                        if (RECENT.size() < RECENT_SIZE && !RECENT.contains(value)) RECENT.add(value);
                    }
                    case "tutorial" -> tutorialDone = value.equals("done");
                    case "intro" -> introDone = value.equals("done");
                    case "gesture" -> gestureHints = parse(value);
                    case "music" -> musicHints = parse(value);
                    case "language" -> russian = value.equals("ru");
                    case "sidebar" -> sidebarExpanded = value.equals("expanded");
                    case "order" -> {
                        int split2 = value.indexOf(':');
                        if (split2 > 0) ORDERS.put(value.substring(0, split2), new ArrayList<>(List.of(value.substring(split2 + 1).split(","))));
                    }
                    default -> {
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read the menu preferences", e);
        }
    }

    private static int parse(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void save() {
        List<String> lines = new ArrayList<>();
        for (String name : FAVORITES) lines.add("favorite:" + name);
        for (String name : RECENT) lines.add("recent:" + name);
        if (tutorialDone) lines.add("tutorial:done");
        if (introDone) lines.add("intro:done");
        lines.add("gesture:" + gestureHints);
        lines.add("music:" + musicHints);
        lines.add("language:" + (russian ? "ru" : "en"));
        lines.add("sidebar:" + (sidebarExpanded ? "expanded" : "icons"));
        ORDERS.forEach((page, names) -> lines.add("order:" + page + ":" + String.join(",", names)));
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Could not save the menu preferences", e);
        }
    }

    private static @Nullable Module byName(String name) {
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (module.name.equals(name)) return module;
        }
        return null;
    }

    public static synchronized boolean isFavorite(Module module) {
        load();
        return FAVORITES.contains(module.name);
    }

    public static synchronized boolean toggleFavorite(Module module) {
        load();
        boolean now = !FAVORITES.remove(module.name);
        if (now) FAVORITES.add(module.name);
        save();
        return now;
    }

    public static synchronized List<Module> favorites() {
        load();
        List<Module> list = new ArrayList<>();
        for (String name : FAVORITES) {
            Module module = byName(name);
            if (module != null) list.add(module);
        }
        return list;
    }

    public static synchronized void touch(Module module) {
        load();
        if (!RECENT.isEmpty() && RECENT.getFirst().equals(module.name)) return;
        RECENT.remove(module.name);
        RECENT.addFirst(module.name);
        while (RECENT.size() > RECENT_SIZE) RECENT.removeLast();
        save();
    }

    public static synchronized List<Module> recent() {
        load();
        List<Module> list = new ArrayList<>();
        for (String name : RECENT) {
            Module module = byName(name);
            if (module != null) list.add(module);
        }
        return list;
    }

    public static synchronized void setOrder(String page, List<String> names) {
        load();
        ORDERS.put(page, new ArrayList<>(names));
        save();
    }

    public static synchronized List<Module> sorted(String page, List<Module> modules) {
        load();
        List<String> order = ORDERS.get(page);
        if (order == null) return modules;
        List<Module> list = new ArrayList<>(modules);
        list.sort(java.util.Comparator.comparingInt(module -> {
            int index = order.indexOf(module.name);
            return index < 0 ? order.size() + modules.indexOf(module) : index;
        }));
        return list;
    }

    public static synchronized boolean tutorialDone() {
        load();
        return tutorialDone;
    }

    public static synchronized void finishTutorial() {
        load();
        tutorialDone = true;
        save();
    }

    public static synchronized boolean introDone() {
        load();
        return introDone;
    }

    public static synchronized void finishIntro() {
        load();
        if (introDone) return;
        introDone = true;
        save();
    }

    public static synchronized int gestureHints() {
        load();
        return gestureHints;
    }

    public static synchronized void gestureHintShown() {
        load();
        gestureHints++;
        save();
    }

    public static synchronized int musicHints() {
        load();
        return musicHints;
    }

    public static synchronized void musicHintShown() {
        load();
        musicHints++;
        save();
    }

    public static synchronized boolean russian() {
        load();
        return russian;
    }

    public static synchronized void setRussian(boolean value) {
        load();
        russian = value;
        save();
    }

    public static synchronized boolean sidebarExpanded() {
        load();
        return sidebarExpanded;
    }

    public static synchronized void setSidebarExpanded(boolean value) {
        load();
        sidebarExpanded = value;
        save();
    }
}
