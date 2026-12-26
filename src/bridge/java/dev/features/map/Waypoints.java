package dev.features.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.boot.Ruhtles;
import dev.core.config.ConfigManager;
import dev.ui.kit.Lang;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Waypoints {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-waypoints");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Type TYPE = new TypeToken<LinkedHashMap<String, ArrayList<Point>>>() { }.getType();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_DEATHS = 10;
    public static final int MAX_NAME = 32;

    public enum Kind { USER, DEATH }

    public static final class Point {
        public String name = "";
        public int x;
        public int y;
        public int z;
        public String dimension = "minecraft:overworld";
        public Kind kind = Kind.USER;
        public long created;
    }

    private static Map<String, ArrayList<Point>> worlds;

    private Waypoints() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("waypoints.json");
    }

    public static String worldKey() {
        String server = ConfigManager.currentServer();
        if (server != null) return "server:" + server;
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer local = mc.getSingleplayerServer();
        if (mc.isLocalServer() && local != null) return "world:" + local.getWorldData().getLevelName();
        return "unknown";
    }

    private static Map<String, ArrayList<Point>> worlds() {
        if (worlds != null) return worlds;
        worlds = new LinkedHashMap<>();
        Path file = file();
        if (Files.isRegularFile(file)) {
            try {
                Map<String, ArrayList<Point>> read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), TYPE);
                if (read != null) {
                    read.forEach((key, list) -> {
                        if (list == null) return;
                        list.removeIf(p -> p == null || p.kind == null || p.name == null || p.dimension == null);
                        worlds.put(key, list);
                    });
                }
            } catch (IOException | JsonParseException e) {
                LOGGER.warn("Failed to read {}", file, e);
            }
        }
        return worlds;
    }

    private static ArrayList<Point> current() {
        return worlds().computeIfAbsent(worldKey(), key -> new ArrayList<>());
    }

    public static List<Point> list() {
        return Collections.unmodifiableList(current());
    }

    public static Point add(String name, int x, int y, int z, String dimension, Kind kind) {
        Point point = new Point();
        point.name = name;
        point.x = x;
        point.y = y;
        point.z = z;
        point.dimension = dimension;
        point.kind = kind;
        point.created = System.currentTimeMillis();
        ArrayList<Point> list = current();
        list.add(point);
        if (kind == Kind.DEATH) {
            int deaths = 0;
            for (Point p : list) if (p.kind == Kind.DEATH) deaths++;
            for (int i = 0; i < list.size() && deaths > MAX_DEATHS; ) {
                if (list.get(i).kind == Kind.DEATH) {
                    list.remove(i);
                    deaths--;
                } else {
                    i++;
                }
            }
        }
        save();
        return point;
    }

    public static void death(int x, int y, int z, String dimension) {
        add(Lang.tr("Death") + " " + LocalTime.now().format(TIME), x, y, z, dimension, Kind.DEATH);
    }

    public static String nextName() {
        List<Point> list = current();
        for (int n = 1; ; n++) {
            String name = Lang.format("Point %d", n);
            boolean taken = false;
            for (Point p : list) {
                if (p.name.equalsIgnoreCase(name)) {
                    taken = true;
                    break;
                }
            }
            if (!taken) return name;
        }
    }

    public static void rename(Point point, String name) {
        String clean = name.strip();
        if (clean.isEmpty() || clean.equals(point.name)) return;
        point.name = clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME) : clean;
        save();
    }

    public static void remove(Point point) {
        if (current().remove(point)) save();
    }

    public static int clearDeaths() {
        ArrayList<Point> list = current();
        int before = list.size();
        list.removeIf(p -> p.kind == Kind.DEATH);
        int removed = before - list.size();
        if (removed > 0) save();
        return removed;
    }

    private static void save() {
        Map<String, ArrayList<Point>> all = worlds();
        all.values().removeIf(List::isEmpty);
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling("waypoints.json.tmp");
            Files.writeString(temp, GSON.toJson(all, TYPE), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOGGER.warn("Failed to save {}", file, e);
        }
    }
}
