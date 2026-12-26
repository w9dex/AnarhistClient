package dev.features.characters.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.features.characters.Characters;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RemoteCosmetics {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-cosmetics");
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(4, r -> {
        Thread thread = new Thread(r, "ruhtles-cosmetics");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile List<Cosmetic> entries = List.of();
    private static volatile int version;
    private static boolean requested;

    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
    private static final Map<String, NativeImage> IMAGES = new ConcurrentHashMap<>();
    private static final Map<String, Identifier> TEXTURES = new ConcurrentHashMap<>();

    private RemoteCosmetics() {
    }

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("cosmetics");
    }

    private static Path file(String name) {
        return dir().resolve(name);
    }

    public static int version() {
        return version;
    }

    public static List<Cosmetic> entries() {
        request();
        return entries;
    }

    private static synchronized void request() {
        if (requested) return;
        requested = true;
        List<Cosmetic> cached = parse(readString(file("index.json")));
        if (!cached.isEmpty()) {
            entries = cached;
            version++;
        }
        WORKER.execute(() -> {
            try {
                String json = new String(Characters.fetch("cosmetics/index.json"), StandardCharsets.UTF_8);
                List<Cosmetic> list = parse(json);
                if (list.isEmpty()) return;
                Files.createDirectories(dir());
                Files.writeString(file("index.json"), json, StandardCharsets.UTF_8);
                entries = list;
                version++;
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not load the cosmetic list: {}", e.toString());
            }
        });
    }

    private static List<Cosmetic> parse(@Nullable String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonArray()) return List.of();
            List<Cosmetic> list = new ArrayList<>();
            for (JsonElement element : (JsonArray) root) {
                JsonObject o = element.getAsJsonObject();
                String type = o.get("type").getAsString().toLowerCase(Locale.ROOT);
                if (!Cosmetics.TYPES.contains(type)) continue;
                list.add(new Cosmetic(o.get("id").getAsString(), o.get("name").getAsString(), type,
                    o.has("frames") ? o.get("frames").getAsInt() : 1, true, true));
            }
            return Collections.unmodifiableList(list);
        } catch (RuntimeException e) {
            LOGGER.warn("Bad cosmetic list: {}", e.toString());
            return List.of();
        }
    }

    static boolean ensure(String name) {
        if (Files.isRegularFile(file(name))) return true;
        if (PENDING.add(name)) WORKER.execute(() -> fetch(name));
        return false;
    }

    private static void fetch(String name) {
        Path target = file(name);
        Path part = target.resolveSibling(target.getFileName() + ".part");
        try {
            byte[] bytes = Characters.fetch("cosmetics/" + name);
            Files.createDirectories(target.getParent());
            Files.write(part, bytes);
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            PENDING.remove(name);
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Could not fetch cosmetic file {}: {}", name, e.toString());
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) {
            }
            WORKER.execute(() -> {
                try {
                    Thread.sleep(30_000);
                } catch (InterruptedException ignored) {
                }
                PENDING.remove(name);
            });
        }
    }

    static @Nullable JsonElement readJson(String name) {
        if (!ensure(name)) return null;
        try {
            return JsonParser.parseString(Files.readString(file(name), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not read cosmetic file {}, fetching it again", name, e);
            try {
                Files.deleteIfExists(file(name));
            } catch (IOException ignored) {
            }
            return null;
        }
    }

    static @Nullable InputStream open(String name) throws IOException {
        return ensure(name) ? Files.newInputStream(file(name)) : null;
    }

    static @Nullable Identifier texture(String name) {
        Identifier ready = TEXTURES.get(name);
        if (ready != null) return ready;
        NativeImage image = IMAGES.remove(name);
        if (image != null) {
            String path = "cosmetics/remote/" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
            Identifier id = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, path);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "ruhtles cosmetic " + name, image));
            TEXTURES.put(name, id);
            return id;
        }
        if (!ensure(name)) return null;
        if (PENDING.add("read:" + name)) {
            WORKER.execute(() -> {
                try (InputStream in = Files.newInputStream(file(name))) {
                    IMAGES.put(name, NativeImage.read(in));
                    PENDING.remove("read:" + name);
                } catch (IOException | RuntimeException e) {
                    LOGGER.warn("Broken cosmetic picture {}, fetching it again", name);
                    try {
                        Files.deleteIfExists(file(name));
                    } catch (IOException ignored) {
                    }
                    PENDING.remove("read:" + name);
                }
            });
        }
        return null;
    }

    public static long downloadedBytes() {
        try (var files = Files.walk(dir())) {
            return files.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    private static @Nullable String readString(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
