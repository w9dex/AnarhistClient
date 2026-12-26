package dev.features.music;

import dev.ui.kit.*;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.core.config.Profile;
import dev.boot.Ruhtles;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ClassicMusicLibrary {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/music");
    private static final ClassicMusicLibrary INSTANCE = new ClassicMusicLibrary();
    private static final int RECENT_SIZE = 30;
    private static final int COVER_SIZE = 200;
    private static final int COVER_CACHE = 160;

    public record Track(String id, String title, String artist, String album, String artwork, long durationMs, String genre) {
        public String key() {
            return id.isEmpty() ? (artist + " - " + title).toLowerCase(Locale.ROOT) : id;
        }
    }

    public record Category(String name, String store, int genre) {
    }

    public static final List<Category> CATEGORIES = List.of(
            new Category("Top", "us", 0),
            new Category("Pop", "us", 14),
            new Category("Hip-Hop", "us", 18),
            new Category("Rock", "us", 21),
            new Category("Electronic", "us", 7),
            new Category("Dance", "us", 17),
            new Category("R&B", "us", 15),
            new Category("Alternative", "us", 20),
            new Category("Русское", "ru", 0));

    public static final class Result {
        private volatile @Nullable List<Track> tracks;
        private volatile boolean failed;

        public @Nullable List<Track> tracks() {
            return tracks;
        }

        public boolean loading() {
            return tracks == null && !failed;
        }

        public boolean failed() {
            return failed;
        }
    }

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final ExecutorService covers = Executors.newFixedThreadPool(3, runnable -> {
        Thread thread = new Thread(runnable, "ruhtles music covers");
        thread.setDaemon(true);
        return thread;
    });
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Map<String, Result> charts = new HashMap<>();
    private final Map<String, Result> searches = new HashMap<>();
    private final Map<String, CoverEntry> coverCache = new java.util.LinkedHashMap<>(64, 0.75f, true);
    private final List<Track> favorites = new ArrayList<>();
    private final List<Track> recent = new ArrayList<>();
    private boolean loaded;
    private int coverIds;

    private static final class CoverEntry {
        volatile @Nullable Identifier texture;
        volatile boolean done;
    }

    private ClassicMusicLibrary() {
    }

    public static ClassicMusicLibrary get() {
        return INSTANCE;
    }

    public Result chart(Category category) {
        String key = category.store() + "/" + category.genre();
        return charts.computeIfAbsent(key, k -> {
            Result result = new Result();
            String url = "https://itunes.apple.com/" + category.store() + "/rss/topsongs/limit=50"
                    + (category.genre() > 0 ? "/genre=" + category.genre() : "") + "/json";
            fetch(url, result, this::parseChart);
            return result;
        });
    }

    public Result search(String query) {
        String clean = query.trim().replaceAll("\\s+", " ");
        String key = clean.toLowerCase(Locale.ROOT);
        return searches.computeIfAbsent(key, k -> {
            Result result = new Result();
            String url = "https://itunes.apple.com/search?media=music&entity=song&limit=50&term=" + URLEncoder.encode(clean, StandardCharsets.UTF_8);
            fetch(url, result, this::parseSearch);
            return result;
        });
    }

    public void retry(Result result) {
        if (!result.failed()) return;
        charts.values().removeIf(r -> r == result);
        searches.values().removeIf(r -> r == result);
    }

    private void fetch(String url, Result result, java.util.function.Function<JsonObject, List<Track>> parser) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12))
                .header("Accept", "application/json").GET().build();
        http.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).whenComplete((response, error) -> {
            try {
                if (error != null || response.statusCode() != 200) throw new IllegalStateException(error != null ? error.toString() : "status " + response.statusCode());
                List<Track> tracks = parser.apply(JsonParser.parseString(response.body()).getAsJsonObject());
                result.tracks = Collections.unmodifiableList(tracks);
            } catch (Exception e) {
                LOGGER.debug("Music lookup failed: {}", url, e);
                result.failed = true;
            }
        });
    }

    private List<Track> parseSearch(JsonObject json) {
        List<Track> tracks = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray("results")) {
            JsonObject item = element.getAsJsonObject();
            if (!"song".equals(string(item, "kind"))) continue;
            String artwork = string(item, "artworkUrl100");
            tracks.add(new Track(string(item, "trackId"), string(item, "trackName"), string(item, "artistName"),
                    string(item, "collectionName"), sized(artwork), item.has("trackTimeMillis") ? item.get("trackTimeMillis").getAsLong() : -1,
                    string(item, "primaryGenreName")));
        }
        return tracks;
    }

    private List<Track> parseChart(JsonObject json) {
        List<Track> tracks = new ArrayList<>();
        JsonObject feed = json.getAsJsonObject("feed");
        if (feed == null || !feed.has("entry")) return tracks;
        JsonElement entries = feed.get("entry");
        JsonArray list = entries.isJsonArray() ? entries.getAsJsonArray() : new JsonArray();
        if (!entries.isJsonArray()) list.add(entries);
        for (JsonElement element : list) {
            JsonObject entry = element.getAsJsonObject();
            String id = entry.has("id") ? entry.getAsJsonObject("id").getAsJsonObject("attributes").get("im:id").getAsString() : "";
            String artwork = "";
            JsonArray images = entry.getAsJsonArray("im:image");
            if (images != null && !images.isEmpty()) artwork = label(images.get(images.size() - 1));
            long duration = -1;
            String genre = "";
            if (entry.has("category")) genre = entry.getAsJsonObject("category").getAsJsonObject("attributes").get("label").getAsString();
            String album = entry.has("im:collection") ? label(entry.getAsJsonObject("im:collection").get("im:name")) : "";
            tracks.add(new Track(id, label(entry.get("im:name")), label(entry.get("im:artist")), album, sized(artwork), duration, genre));
        }
        return tracks;
    }

    private static String label(@Nullable JsonElement element) {
        if (element == null || !element.isJsonObject()) return "";
        JsonElement label = element.getAsJsonObject().get("label");
        return label == null ? "" : label.getAsString();
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? "" : value.getAsString();
    }

    private static String sized(String artwork) {
        if (artwork.isEmpty()) return artwork;
        int slash = artwork.lastIndexOf('/');
        return slash < 0 ? artwork : artwork.substring(0, slash + 1) + COVER_SIZE + "x" + COVER_SIZE + "bb.png";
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
                HttpResponse<byte[]> response = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12)).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) throw new IllegalStateException("status " + response.statusCode());
                byte[] png = response.body();
                Minecraft.getInstance().execute(() -> {
                    try {
                        NativeImage image = NativeImage.read(png);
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

    private void trimCovers() {
        while (coverCache.size() > COVER_CACHE) {
            var eldest = coverCache.entrySet().iterator().next();
            Identifier texture = eldest.getValue().texture;
            if (texture == null && !eldest.getValue().done) break;
            if (texture != null) Minecraft.getInstance().getTextureManager().release(texture);
            coverCache.remove(eldest.getKey());
        }
    }

    public List<Track> favorites() {
        load();
        return Collections.unmodifiableList(favorites);
    }

    public List<Track> recent() {
        load();
        return Collections.unmodifiableList(recent);
    }

    public boolean isFavorite(Track track) {
        load();
        String key = track.key();
        for (Track favorite : favorites) {
            if (favorite.key().equals(key)) return true;
        }
        return false;
    }

    public boolean toggleFavorite(Track track) {
        load();
        String key = track.key();
        boolean removed = favorites.removeIf(favorite -> favorite.key().equals(key));
        if (!removed) favorites.add(0, track);
        save();
        return !removed;
    }

    public void play(Track track) {
        load();
        String key = track.key();
        recent.removeIf(other -> other.key().equals(key));
        recent.add(0, track);
        while (recent.size() > RECENT_SIZE) recent.remove(recent.size() - 1);
        save();

        MediaSession.Track playing = MediaSession.get().systemTrack();
        if (playing != null && playing.playing()) MediaSession.get().toggleSystem();
        String query = (track.artist() + " " + track.title()).trim();
        com.mojang.blaze3d.Blaze3D.openUri(URI.create("https://music.youtube.com/search?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8)));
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
