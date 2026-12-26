package dev.features.music;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MusicLibrary {
    public static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/music");
    private static final MusicLibrary INSTANCE = new MusicLibrary();
    private static final int RECENT_SIZE = 50;
    private static final int COVER_CACHE = 160;

    public record Track(String id, String title, String artist, String album, String artwork, long durationMs, String genre, @Nullable String source) {
        public String key() {
            String base = id.isEmpty() ? (artist + " - " + title).toLowerCase(Locale.ROOT) : id;
            return source == null ? base : source + ":" + base;
        }
    }

    private final ExecutorService covers = Executors.newFixedThreadPool(3, runnable -> {
        Thread thread = new Thread(runnable, "ruhtles music covers");
        thread.setDaemon(true);
        return thread;
    });
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Map<String, CoverEntry> coverCache = new java.util.LinkedHashMap<>(64, 0.75f, true);
    private final List<Track> favorites = new ArrayList<>();
    private final List<Track> recent = new ArrayList<>();
    private boolean loaded;
    private int coverIds;

    private static final class CoverEntry {
        volatile @Nullable Identifier texture;
        volatile boolean done;
    }

    private MusicLibrary() {
    }

    public static MusicLibrary get() {
        return INSTANCE;
    }

    public @Nullable Identifier cover(Track track) {
        if (track.artwork().isEmpty()) return null;
        CoverEntry entry = coverCache.get(track.artwork());
        if (entry == null) {
            entry = new CoverEntry();
            coverCache.put(track.artwork(), entry);
            trimCovers();
            loadCover(track.artwork(), entry);
        }
        return entry.texture;
    }

    private void loadCover(String url, CoverEntry entry) {
        CompletableFuture.runAsync(() -> {
            try {
                byte[] bytes = MusicHttp.bytes(url);
                Minecraft.getInstance().execute(() -> {
                    try {
                        NativeImage image = decode(bytes);
                        Identifier id = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "dynamic/music_cover_" + coverIds++);
                        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "ruhtles music cover", image));
                        entry.texture = id;
                    } catch (Exception e) {
                        LOGGER.debug("Could not read a cover", e);
                    }
                    entry.done = true;
                });
            } catch (Exception e) {
                LOGGER.debug("Could not load a cover: {}", url, e);
                entry.done = true;
            }
        }, covers);
    }

    private static NativeImage decode(byte[] bytes) {
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            data.put(bytes).flip();
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            IntBuffer channels = stack.mallocInt(1);
            ByteBuffer pixels = STBImage.stbi_load_from_memory(data, width, height, channels, 4);
            if (pixels == null) throw new IllegalStateException("not an image: " + STBImage.stbi_failure_reason());
            try {
                int w = width.get(0);
                int h = height.get(0);
                NativeImage image = new NativeImage(w, h, false);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int i = (y * w + x) * 4;
                        int r = pixels.get(i) & 0xFF;
                        int g = pixels.get(i + 1) & 0xFF;
                        int b = pixels.get(i + 2) & 0xFF;
                        image.setPixel(x, y, 0xFF000000 | r << 16 | g << 8 | b);
                    }
                }
                return image;
            } finally {
                STBImage.stbi_image_free(pixels);
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private void trimCovers() {
        while (coverCache.size() > COVER_CACHE) {
            var eldest = coverCache.entrySet().iterator().next();
            Identifier texture = eldest.getValue().texture;
            if (texture == null && !eldest.getValue().done) break;
            if (texture != null) Minecraft.getInstance().getTextureManager().release(texture);
            coverCache.remove(eldest.getKey());
        }
    }

    public synchronized List<Track> favorites() {
        load();
        return Collections.unmodifiableList(new ArrayList<>(favorites));
    }

    public synchronized List<Track> recent() {
        load();
        return Collections.unmodifiableList(new ArrayList<>(recent));
    }

    public synchronized boolean isFavorite(Track track) {
        load();
        String key = track.key();
        for (Track favorite : favorites) {
            if (favorite.key().equals(key)) return true;
        }
        return false;
    }

    public synchronized boolean toggleFavorite(Track track) {
        load();
        String key = track.key();
        boolean removed = favorites.removeIf(favorite -> favorite.key().equals(key));
        if (!removed) favorites.add(0, track);
        save();
        return !removed;
    }

    public synchronized void played(Track track) {
        load();
        String key = track.key();
        recent.removeIf(other -> other.key().equals(key));
        recent.add(0, track);
        while (recent.size() > RECENT_SIZE) recent.remove(recent.size() - 1);
        save();
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("music.json");
    }

    private record Saved(List<Track> favorites, List<Track> recent) {
    }

    private void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(file())) return;
            Saved saved = gson.fromJson(Files.readString(file(), StandardCharsets.UTF_8), new TypeToken<Saved>() { }.getType());
            if (saved == null) return;
            if (saved.favorites() != null) favorites.addAll(saved.favorites());
            if (saved.recent() != null) recent.addAll(saved.recent());
        } catch (Exception e) {
            LOGGER.warn("Could not read the music library", e);
        }
    }

    private void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), gson.toJson(new Saved(favorites, recent)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Could not save the music library", e);
        }
    }
}
