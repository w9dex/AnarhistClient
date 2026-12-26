package dev.ui.kit;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.boot.Ruhtles;
import dev.core.module.Module;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Lang {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/lang");
    private static final String TARGET = "ru";

    private static final Map<String, String> DICTIONARY = new ConcurrentHashMap<>();
    private static final Map<String, String> AUTO = new ConcurrentHashMap<>();
    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ruhtles-translate");
        thread.setDaemon(true);
        return thread;
    });
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NORMAL).build();

    private static volatile boolean russian;
    private static volatile int version;
    private static boolean loaded;
    private static @Nullable Set<String> moduleNames;

    private Lang() {
    }

    public static boolean russian() {
        load();
        return russian;
    }

    public static String code() {
        return russian() ? "RU" : "EN";
    }

    public static void toggle() {
        set(!russian());
    }

    public static void set(boolean value) {
        load();
        if (russian == value) return;
        russian = value;
        version++;
        GuiPrefs.setRussian(value);
    }

    public static int version() {
        return version;
    }

    public static String tr(@Nullable String english) {
        if (english == null || english.isEmpty() || !russian()) return english == null ? "" : english;
        if (isModuleName(english)) return english;
        String known = DICTIONARY.get(english);
        if (known != null) return known;
        known = AUTO.get(english);
        if (known != null) return known;
        request(english);
        return english;
    }

    public static String format(String template, Object... args) {
        String translated = tr(template);
        try {
            return String.format(Locale.ROOT, translated, args);
        } catch (RuntimeException e) {
            return String.format(Locale.ROOT, template, args);
        }
    }

    private static boolean isModuleName(String text) {
        Set<String> names = moduleNames;
        if (names == null) {
            if (Ruhtles.MODULES == null) return false;
            names = new HashSet<>();
            for (Module module : Ruhtles.MODULES.getAll()) names.add(module.name);
            moduleNames = names;
        }
        return names.contains(text);
    }

    public static synchronized void reload() {
        DICTIONARY.clear();
        loaded = false;
        load();
        version++;
    }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        russian = GuiPrefs.russian();
        Gson gson = new Gson();
        var type = new TypeToken<Map<String, String>>() {
        }.getType();
        try (InputStream in = Lang.class.getResourceAsStream("/assets/ruhtles/lang/" + TARGET + ".json")) {
            if (in != null) {
                Map<String, String> map = gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), type);
                if (map != null) DICTIONARY.putAll(map);
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read the dictionary", e);
        }
        try {
            if (Files.exists(autoFile())) {
                Map<String, String> map = gson.fromJson(Files.readString(autoFile(), StandardCharsets.UTF_8), type);
                if (map != null) AUTO.putAll(map);
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read the translations cache", e);
        }
    }

    private static Path autoFile() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("lang").resolve(TARGET + "_auto.json");
    }

    private static boolean translatable(String text) {
        if (text.length() > 400 || text.indexOf('%') >= 0) return false;
        boolean letters = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isDigit(c) || Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CYRILLIC) return false;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) letters = true;
        }
        return letters;
    }

    private static void request(String english) {
        if (FAILED.contains(english) || !translatable(english) || !PENDING.add(english)) return;
        WORKER.execute(() -> {
            try {
                String translated = fetch(english);
                if (translated != null && !translated.isBlank()) {
                    AUTO.put(english, translated);
                    version++;
                    save();
                } else {
                    FAILED.add(english);
                }
                Thread.sleep(120);
            } catch (Exception e) {
                FAILED.add(english);
                LOGGER.debug("Could not translate '{}'", english, e);
            } finally {
                PENDING.remove(english);
            }
        });
    }

    private static @Nullable String fetch(String english) throws Exception {
        String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=" + TARGET + "&dt=t&q="
            + URLEncoder.encode(english, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
            .header("User-Agent", "Mozilla/5.0").GET().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) return null;
        JsonElement root = JsonParser.parseString(response.body());
        if (!root.isJsonArray() || root.getAsJsonArray().isEmpty() || !root.getAsJsonArray().get(0).isJsonArray()) return null;
        StringBuilder out = new StringBuilder();
        for (JsonElement part : root.getAsJsonArray().get(0).getAsJsonArray()) {
            JsonArray piece = part.getAsJsonArray();
            if (!piece.isEmpty() && piece.get(0).isJsonPrimitive()) out.append(piece.get(0).getAsString());
        }
        return out.toString();
    }

    private static final Map<String, String> CHAT_CACHE = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 300;
        }
    });

    public static void translateAsync(String text, String targetLang, java.util.function.Consumer<String> done) {
        if (text == null || text.isBlank()) return;
        String key = targetLang + '\u0000' + text;
        String cached = CHAT_CACHE.get(key);
        if (cached != null) {
            if (!cached.isEmpty()) done.accept(cached);
            return;
        }
        WORKER.execute(() -> {
            try {
                String translated = fetchAny(text, targetLang);
                CHAT_CACHE.put(key, translated == null ? "" : translated);
                if (translated != null) done.accept(translated);
                Thread.sleep(120);
            } catch (Exception e) {
                LOGGER.debug("Could not translate a chat message", e);
            }
        });
    }

    private static @Nullable String fetchAny(String text, String targetLang) throws Exception {
        String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" + targetLang + "&dt=t&q="
            + URLEncoder.encode(text, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
            .header("User-Agent", "Mozilla/5.0").GET().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) return null;
        JsonElement root = JsonParser.parseString(response.body());
        if (!root.isJsonArray() || root.getAsJsonArray().isEmpty() || !root.getAsJsonArray().get(0).isJsonArray()) return null;
        JsonArray array = root.getAsJsonArray();
        if (array.size() > 2 && array.get(2).isJsonPrimitive()) {
            String source = array.get(2).getAsString();
            if (source.equalsIgnoreCase(targetLang) || source.toLowerCase(Locale.ROOT).startsWith(targetLang.toLowerCase(Locale.ROOT) + "-")) return null;
        }
        StringBuilder out = new StringBuilder();
        for (JsonElement part : array.get(0).getAsJsonArray()) {
            if (!part.isJsonArray()) continue;
            JsonArray piece = part.getAsJsonArray();
            if (!piece.isEmpty() && piece.get(0).isJsonPrimitive()) out.append(piece.get(0).getAsString());
        }
        String result = out.toString().trim();
        if (result.isEmpty() || result.equalsIgnoreCase(text.trim())) return null;
        return result;
    }

    private static void save() {
        try {
            Files.createDirectories(autoFile().getParent());
            Files.writeString(autoFile(), new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
                .toJson(new TreeMap<>(AUTO)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Could not write the translations cache", e);
        }
    }
}
