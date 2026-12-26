package dev.features.characters;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.features.characters.cosmetic.Cosmetics;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Characters {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-characters");
    private static final String SERVER = "http://65.108.13.123:8088/";
    private static final String TOKEN = "4ff8300fef8cdf43ed88da95e06c8488";

    private static final CharacterAssets ASSETS = new CharacterAssets(SERVER, TOKEN);
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(3, r -> {
        Thread thread = new Thread(r, "ruhtles-characters");
        thread.setDaemon(true);
        return thread;
    });

    public record Entry(String id, String name, long size, String sha1, int version) {
    }

    public enum ListState { LOADING, READY, OFFLINE }

    public static final class Download {
        public volatile long done;
        public volatile long total;
        public volatile @Nullable String error;
        final AtomicBoolean cancelled = new AtomicBoolean();

        public float progress() {
            return total <= 0 ? 0 : Math.min(1, done / (float) total);
        }
    }

    private static volatile List<Entry> entries = List.of();
    private static volatile ListState listState = ListState.LOADING;
    private static volatile boolean listRequested;
    private static final Map<String, Download> DOWNLOADS = new ConcurrentHashMap<>();
    private static @Nullable Download wearAfterDownload;
    private static final Map<String, String> LOCAL_SHA = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> DOWNLOADED = new ConcurrentHashMap<>();
    private static final Map<String, Identifier> PREVIEWS = new ConcurrentHashMap<>();
    private static final Map<String, NativeImage> PREVIEW_IMAGES = new ConcurrentHashMap<>();
    private static final java.util.Set<String> PREVIEW_PENDING = ConcurrentHashMap.newKeySet();

    private static volatile @Nullable String loadingId;
    private static volatile @Nullable CharacterPack pack;
    private static volatile @Nullable CharacterPack pendingClose;

    private Characters() {
    }

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("characters");
    }

    private static Path zip(String id) {
        return dir().resolve(safe(id) + ".zip");
    }

    private static String safe(String id) {
        return id.replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    public static boolean isDownloaded(String id) {
        return DOWNLOADED.computeIfAbsent(id, key -> Files.isRegularFile(zip(key)));
    }

    public static boolean hasUpdate(Entry entry) {
        if (!isDownloaded(entry.id()) || entry.sha1().isEmpty()) return false;
        String local = LOCAL_SHA.computeIfAbsent(entry.id(), id -> sha1(zip(id)));
        return !local.isEmpty() && !local.equalsIgnoreCase(entry.sha1());
    }

    public static List<Entry> entries() {
        requestList(false);
        return entries;
    }

    public static ListState listState() {
        return listState;
    }

    public static @Nullable Entry get(String id) {
        for (Entry entry : entries()) if (entry.id().equals(id)) return entry;
        return null;
    }

    public static synchronized void requestList(boolean force) {
        if (listRequested && (!force || listState == ListState.LOADING)) return;
        listRequested = true;
        if (entries.isEmpty()) {
            List<Entry> cached = parse(readString(dir().resolve("index.json")));
            if (!cached.isEmpty()) entries = cached;
        }
        listState = ListState.LOADING;
        WORKER.execute(() -> {
            try {
                String json = new String(fetch("index.json"), StandardCharsets.UTF_8);
                List<Entry> list = parse(json);
                if (list.isEmpty()) throw new IOException("Empty character catalog");
                entries = list;
                listState = ListState.READY;
                try {
                    Files.createDirectories(dir());
                    Files.writeString(dir().resolve("index.json"), json, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    LOGGER.warn("Could not cache the character list: {}", e.toString());
                }
                loadStyles();
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not load the character list: {}", e.toString());
                listState = ListState.OFFLINE;
            }
        });
    }

    /** The Ruthless style profile of every pack (tools/characters/style.py), as JSON per id. */
    private static volatile Map<String, String> styles = Map.of();

    /** The profile the server wrote for a pack, or null. Any thread. */
    public static @Nullable String styleFor(String id) {
        if (styles.isEmpty()) {
            // before the list came in: the copy from last time
            Map<String, String> cached = parseStyles(readString(dir().resolve("styles.json")));
            if (!cached.isEmpty()) styles = cached;
        }
        return styles.get(id);
    }

    /** Fetches styles.json next to the list; without it the client picks every profile from the id alone. */
    private static void loadStyles() {
        try {
            String json = new String(fetch("styles.json"), StandardCharsets.UTF_8);
            Map<String, String> parsed = parseStyles(json);
            if (parsed.isEmpty()) return;
            styles = parsed;
            Files.writeString(dir().resolve("styles.json"), json, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LOGGER.info("No character styles from the server: {}", e.toString());
        }
    }

    private static Map<String, String> parseStyles(@Nullable String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) return Map.of();
            Map<String, String> out = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject().entrySet()) out.put(e.getKey(), e.getValue().toString());
            return Map.copyOf(out);
        } catch (RuntimeException e) {
            LOGGER.warn("Bad character styles: {}", e.toString());
            return Map.of();
        }
    }

    private static List<Entry> parse(@Nullable String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonArray()) return List.of();
            List<Entry> list = new ArrayList<>();
            for (JsonElement element : (JsonArray) root) {
                JsonObject o = element.getAsJsonObject();
                list.add(new Entry(o.get("id").getAsString(), o.get("name").getAsString(), o.has("size") ? o.get("size").getAsLong() : 0,
                    o.has("sha1") ? o.get("sha1").getAsString() : "", o.has("version") ? o.get("version").getAsInt() : 1));
            }
            return Collections.unmodifiableList(list);
        } catch (RuntimeException e) {
            LOGGER.warn("Bad character list: {}", e.toString());
            return List.of();
        }
    }

    public static byte[] fetch(String path) throws IOException {
        return ASSETS.fetch(path);
    }

    public static @Nullable Download download(String id) {
        return DOWNLOADS.get(id);
    }

    public static synchronized void toggleWear(Entry entry) {
        if (!isDownloaded(entry.id())) {
            wearAfterDownload = enqueueDownload(entry);
            return;
        }
        wearAfterDownload = null;
        Cosmetics.setCharacter(entry.id().equals(Cosmetics.character()) ? null : entry.id());
    }

    public static synchronized void startDownload(Entry entry) {
        enqueueDownload(entry);
    }

    private static Download enqueueDownload(Entry entry) {
        Download existing = DOWNLOADS.get(entry.id());
        if (existing != null && existing.error == null) return existing;
        Download download = new Download();
        download.total = entry.size();
        DOWNLOADS.put(entry.id(), download);
        WORKER.execute(() -> runDownload(entry, download));
        return download;
    }

    public static synchronized void cancelDownload(String id) {
        Download download = DOWNLOADS.remove(id);
        if (download != null) download.cancelled.set(true);
        if (wearAfterDownload == download) wearAfterDownload = null;
    }

    private static void runDownload(Entry entry, Download download) {
        Path part = null;
        try {
            Files.createDirectories(dir());
            part = Files.createTempFile(dir(), safe(entry.id()) + "-", ".zip.part");
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            try (OutputStream out = new DigestOutputStream(Files.newOutputStream(part), digest)) {
                ASSETS.transfer(safe(entry.id()) + ".zip", out, download);
            }
            if (download.cancelled.get()) return;
            String sha = HexFormat.of().formatHex(digest.digest());
            if (!entry.sha1().isEmpty() && !entry.sha1().equalsIgnoreCase(sha)) throw new IOException("the file came broken, try again");
            synchronized (Characters.class) {
                if (download.cancelled.get()) return;
                Path target = zip(entry.id());
                try {
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException | AccessDeniedException e) {
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                }
                LOCAL_SHA.put(entry.id(), sha);
                DOWNLOADED.put(entry.id(), true);
            }
            Minecraft.getInstance().execute(() -> finishDownload(entry.id(), download));
        } catch (Exception e) {
            if (download.cancelled.get()) return;
            LOGGER.warn("Could not download character {}: {}", entry.id(), e.toString());
            download.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        } finally {
            try {
                if (part != null) Files.deleteIfExists(part);
            } catch (IOException ignored) {
            }
        }
    }

    private static synchronized void finishDownload(String id, Download download) {
        if (!DOWNLOADS.remove(id, download)) return;
        if (wearAfterDownload == download) {
            wearAfterDownload = null;
            Cosmetics.setCharacter(id);
        }
        if (id.equals(Cosmetics.character())) reload();
    }

    public static synchronized void delete(String id) {
        cancelDownload(id);
        if (id.equals(Cosmetics.character())) Cosmetics.setCharacter(null);
        try {
            Files.deleteIfExists(zip(id));
        } catch (IOException e) {
            LOGGER.warn("Could not delete character {}: {}", id, e.toString());
        }
        LOCAL_SHA.remove(id);
        DOWNLOADED.remove(id);
    }

    public static long downloadedBytes() {
        long total = 0;
        try (var files = Files.list(dir())) {
            for (Path file : (Iterable<Path>) files::iterator) {
                if (file.toString().endsWith(".zip")) total += Files.size(file);
            }
        } catch (IOException ignored) {
        }
        return total;
    }

    public static @Nullable Identifier preview(String id) {
        Identifier ready = PREVIEWS.get(id);
        if (ready != null) return ready;
        NativeImage image = PREVIEW_IMAGES.remove(id);
        if (image != null) {
            Identifier texture = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "characters/preview/" + safe(id).toLowerCase(java.util.Locale.ROOT));
            Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(() -> "ruhtles character preview " + id, image));
            PREVIEWS.put(id, texture);
            return texture;
        }
        if (PREVIEW_PENDING.add(id)) WORKER.execute(() -> loadPreview(id));
        return null;
    }

    private static void loadPreview(String id) {
        Path file = dir().resolve("previews").resolve(safe(id) + ".png");
        try {
            if (Files.isRegularFile(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    PREVIEW_IMAGES.put(id, NativeImage.read(in));
                    return;
                } catch (IOException e) {
                    LOGGER.debug("Could not read cached character preview {}: {}", id, e.toString());
                }
            }
            byte[] png = fetch(safe(id) + ".png");
            try (InputStream in = new ByteArrayInputStream(png)) {
                PREVIEW_IMAGES.put(id, NativeImage.read(in));
            }
            try {
                Files.createDirectories(file.getParent());
                Files.write(file, png);
            } catch (IOException e) {
                LOGGER.debug("Could not cache character preview {}: {}", id, e.toString());
            }
        } catch (IOException | RuntimeException e) {
            CompletableFuture.delayedExecutor(60, TimeUnit.SECONDS).execute(() -> PREVIEW_PENDING.remove(id));
        }
    }

    public static @Nullable CharacterPack worn() {
        CharacterPack old = pendingClose;
        if (old != null) {
            pendingClose = null;
            old.close();
        }
        String id = Cosmetics.character();
        CharacterPack current = pack;
        if (id == null) {
            if (current != null) {
                pack = null;
                current.close();
            }
            return null;
        }
        if (current != null && current.id().equals(id)) return current;
        if (!id.equals(loadingId) && isDownloaded(id)) {
            loadingId = id;
            WORKER.execute(() -> load(id));
        }
        return null;
    }

    private static void load(String id) {
        try {
            CharacterPack loaded = CharacterPack.read(id, zip(id));
            if (!id.equals(Cosmetics.character())) {
                Minecraft.getInstance().execute(loaded::close);
                return;
            }
            CharacterPack previous = pack;
            pack = loaded;
            if (previous != null) pendingClose = previous;
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not load character {}", id, e);
        } finally {
            if (id.equals(loadingId)) loadingId = null;
        }
    }

    static void reload() {
        CharacterPack current = pack;
        if (current != null) {
            pack = null;
            pendingClose = current;
        }
    }

    private static final Map<String, CharacterPack> FRIEND_PACKS = new ConcurrentHashMap<>();
    private static final java.util.Set<String> FRIEND_LOADING = ConcurrentHashMap.newKeySet();
    private static volatile List<String> downloadedIds = List.of();
    private static volatile long downloadedAt;

    public static @Nullable CharacterPack forFriend(String name) {
        List<String> ids = downloadedIds();
        if (ids.isEmpty()) return null;
        String id = ids.get(Math.floorMod(name.toLowerCase(java.util.Locale.ROOT).hashCode() * 31 + 7, ids.size()));
        CharacterPack worn = pack;
        if (worn != null && worn.id().equals(id)) return worn;
        CharacterPack loaded = FRIEND_PACKS.get(id);
        if (loaded != null) return loaded;
        if (FRIEND_LOADING.add(id)) {
            WORKER.execute(() -> {
                try {
                    FRIEND_PACKS.put(id, CharacterPack.read(id, zip(id)));
                    FRIEND_LOADING.remove(id);
                } catch (IOException | RuntimeException e) {
                    LOGGER.error("Could not load character {} for a friend", id, e);
                }
            });
        }
        return null;
    }

    private static List<String> downloadedIds() {
        long now = System.currentTimeMillis();
        if (now - downloadedAt < 5000) return downloadedIds;
        downloadedAt = now;
        List<String> ids = new ArrayList<>();
        try (java.util.stream.Stream<Path> files = Files.list(dir())) {
            files.forEach(file -> {
                String name = file.getFileName().toString();
                if (name.endsWith(".zip") && Files.isRegularFile(file)) ids.add(name.substring(0, name.length() - 4));
            });
        } catch (IOException ignored) {
        }
        java.util.Collections.sort(ids);
        downloadedIds = List.copyOf(ids);
        return downloadedIds;
    }

    public static boolean isLoading() {
        return loadingId != null;
    }

    private static @Nullable String readString(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String sha1(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) >= 0) digest.update(buffer, 0, read);
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            return "";
        }
    }

    public static List<Entry> downloaded() {
        Map<String, Entry> map = new LinkedHashMap<>();
        for (Entry entry : entries()) if (isDownloaded(entry.id())) map.put(entry.id(), entry);
        return new ArrayList<>(map.values());
    }
}
