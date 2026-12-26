package dev.features.rw;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackFormat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Upgrades the ReallyWorld server pack (made for old clients) so the current client can load it:
 * junk before the zip header, legacy pack.mcmeta formats, missing item model definitions,
 * textures outside the default item atlas folders and unqualified texture references.
 */
final class RwPackRewriter {
    private static final int REVISION = 1;
    private static final String MARKER = "ruhtles_rw_fix";
    private static final Set<String> ATLAS_COVERED = Set.of("item", "block", "entity", "colormap", "font", "environment",
        "particle", "painting", "mob_effect", "misc", "map", "effect", "trims", "models", "shulker", "signs", "banner");

    private RwPackRewriter() {
    }

    static Path fixedPath(Path cacheDir, Path original) throws Exception {
        byte[] raw = Files.readAllBytes(original);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(raw));
        Path out = cacheDir.resolve("rw-" + hash.substring(0, 16) + "-r" + REVISION + ".zip");
        if (Files.isRegularFile(out) && Files.size(out) > 0) return out;
        Files.createDirectories(cacheDir);
        Path temp = Files.createTempFile(cacheDir, "rw-", ".part");
        try {
            Files.write(temp, rewrite(raw));
            Files.move(temp, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
        return out;
    }

    private static int zipStart(byte[] data) {
        for (int i = 0; i + 3 < data.length; i++) {
            if (data[i] == 'P' && data[i + 1] == 'K' && data[i + 2] == 3 && data[i + 3] == 4) return i;
        }
        return 0;
    }

    private static Map<String, byte[]> read(byte[] raw) throws IOException {
        int start = zipStart(raw);
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(raw, start, raw.length - start))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                while (name.startsWith("/")) name = name.substring(1);
                int nested = name.indexOf("/assets/");
                if (nested > 0 && !name.startsWith("assets/")) name = name.substring(nested + 1);
                files.put(name, readAll(zip));
            }
        }
        return files;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        in.transferTo(out);
        return out.toByteArray();
    }

    static byte[] rewrite(byte[] raw) throws IOException {
        Map<String, byte[]> files = read(raw);
        Set<String> textures = new HashSet<>();
        Set<String> atlasDirs = new TreeSet<>();
        for (String name : files.keySet()) {
            String[] parts = name.split("/");
            if (parts.length >= 4 && parts[0].equals("assets") && parts[2].equals("textures") && name.endsWith(".png")) {
                String path = name.substring(("assets/" + parts[1] + "/textures/").length(), name.length() - 4);
                textures.add(parts[1] + ":" + path);
                if (parts.length >= 5 && !ATLAS_COVERED.contains(parts[3])) atlasDirs.add(parts[3]);
            }
        }

        Map<String, byte[]> out = new LinkedHashMap<>();
        Map<String, byte[]> generated = new HashMap<>();
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            String name = e.getKey();
            byte[] data = e.getValue();
            String[] parts = name.split("/");
            try {
                if (name.equals("pack.mcmeta")) {
                    data = fixMeta(data);
                } else if (parts.length >= 4 && parts[0].equals("assets") && parts[2].equals("items") && name.endsWith(".json")) {
                    data = fixItemDefinition(data);
                } else if (parts.length >= 4 && parts[0].equals("assets") && parts[2].equals("models") && name.endsWith(".json")) {
                    data = qualifyTextures(data, parts[1], textures);
                    if (parts.length >= 5 && parts[3].equals("item")) {
                        String rel = name.substring(("assets/" + parts[1] + "/models/").length(), name.length() - 5);
                        String def = "assets/" + parts[1] + "/items/" + rel.substring("item/".length()) + ".json";
                        if (!files.containsKey(def)) {
                            String json = "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + parts[1] + ":" + rel + "\"}}";
                            generated.put(def, json.getBytes(StandardCharsets.UTF_8));
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
            out.put(name, data);
        }
        if (!out.containsKey("pack.mcmeta")) {
            out.put("pack.mcmeta", fixMeta("{\"pack\":{\"description\":\"ReallyWorld\"}}".getBytes(StandardCharsets.UTF_8)));
        }
        generated.forEach(out::putIfAbsent);
        if (!atlasDirs.isEmpty() && !out.containsKey("assets/minecraft/atlases/items.json")) {
            JsonArray sources = new JsonArray();
            for (String dir : atlasDirs) {
                JsonObject source = new JsonObject();
                source.addProperty("type", "minecraft:directory");
                source.addProperty("source", dir);
                source.addProperty("prefix", dir + "/");
                sources.add(source);
            }
            JsonObject atlas = new JsonObject();
            atlas.add("sources", sources);
            out.put("assets/minecraft/atlases/items.json", atlas.toString().getBytes(StandardCharsets.UTF_8));
        }

        ByteArrayOutputStream bytes = new ByteArrayOutputStream(raw.length);
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> e : out.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static int lowerBound(JsonElement formats) {
        if (formats == null) return 1;
        if (formats.isJsonPrimitive()) return formats.getAsInt();
        if (formats.isJsonArray()) {
            JsonArray a = formats.getAsJsonArray();
            return a.isEmpty() ? 1 : a.get(0).getAsInt();
        }
        JsonObject o = formats.getAsJsonObject();
        return o.has("min_inclusive") ? o.get("min_inclusive").getAsInt() : 1;
    }

    private static int upperBound(JsonElement formats, int fallback) {
        if (formats == null) return fallback;
        if (formats.isJsonPrimitive()) return formats.getAsInt();
        if (formats.isJsonArray()) {
            JsonArray a = formats.getAsJsonArray();
            return a.isEmpty() ? fallback : a.get(a.size() - 1).getAsInt();
        }
        JsonObject o = formats.getAsJsonObject();
        return o.has("max_inclusive") ? o.get("max_inclusive").getAsInt() : fallback;
    }

    private static int major(JsonElement element, int fallback) {
        if (element == null) return fallback;
        if (element.isJsonArray()) return element.getAsJsonArray().isEmpty() ? fallback : element.getAsJsonArray().get(0).getAsInt();
        return element.getAsInt();
    }

    static byte[] fixMeta(byte[] data) {
        int current = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES).major();
        int legacy = PackFormat.lastPreMinorVersion(PackType.CLIENT_RESOURCES);
        JsonObject root = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject pack = root.has("pack") && root.get("pack").isJsonObject() ? root.getAsJsonObject("pack") : new JsonObject();
        if (!pack.has("description")) pack.addProperty("description", "ReallyWorld");
        pack.remove("pack_format");
        pack.remove("supported_formats");
        pack.addProperty("min_format", current);
        pack.addProperty("max_format", current);
        root.add("pack", pack);

        if (root.has("overlays") && root.get("overlays").isJsonObject()) {
            JsonObject overlays = root.getAsJsonObject("overlays");
            if (overlays.has("entries") && overlays.get("entries").isJsonArray()) {
                for (JsonElement el : overlays.getAsJsonArray("entries")) {
                    if (!el.isJsonObject()) continue;
                    JsonObject entry = el.getAsJsonObject();
                    JsonElement formats = entry.get("formats");
                    int min = entry.has("min_format") ? major(entry.get("min_format"), 1) : lowerBound(formats);
                    int max = entry.has("max_format") ? major(entry.get("max_format"), current) : upperBound(formats, current);
                    entry.addProperty("min_format", min);
                    entry.addProperty("max_format", max);
                    if (min <= legacy) {
                        JsonObject range = new JsonObject();
                        range.addProperty("min_inclusive", min);
                        range.addProperty("max_inclusive", Math.min(max, legacy));
                        entry.add("formats", range);
                    } else {
                        entry.remove("formats");
                    }
                }
            }
        }
        root.addProperty(MARKER, REVISION);
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static boolean is(JsonObject o, String key, String value) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive()) return false;
        String s = e.getAsString();
        return s.equals(value) || s.equals("minecraft:" + value);
    }

    static byte[] fixItemDefinition(byte[] data) {
        JsonElement root = JsonParser.parseString(new String(data, StandardCharsets.UTF_8));
        return walk(root) ? root.toString().getBytes(StandardCharsets.UTF_8) : data;
    }

    private static boolean walk(JsonElement element) {
        boolean changed = false;
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) changed |= walk(child);
        } else if (element.isJsonObject()) {
            JsonObject o = element.getAsJsonObject();
            if (is(o, "type", "special") && o.get("model") instanceof JsonObject special) {
                if (is(special, "type", "head") && is(special, "kind", "player")) {
                    special.addProperty("type", "minecraft:player_head");
                    special.remove("kind");
                    changed = true;
                }
            }
            if (is(o, "type", "range_dispatch") && is(o, "property", "custom_model_data") && !o.has("index")) {
                o.addProperty("index", 0);
                changed = true;
            }
            for (Map.Entry<String, JsonElement> e : o.entrySet()) changed |= walk(e.getValue());
        }
        return changed;
    }

    static byte[] qualifyTextures(byte[] data, String namespace, Set<String> known) {
        if (namespace.equals("minecraft")) return data;
        JsonElement root = JsonParser.parseString(new String(data, StandardCharsets.UTF_8));
        if (!root.isJsonObject() || !(root.getAsJsonObject().get("textures") instanceof JsonObject textures)) return data;
        boolean changed = false;
        for (Map.Entry<String, JsonElement> e : textures.entrySet()) {
            if (!e.getValue().isJsonPrimitive()) continue;
            String ref = e.getValue().getAsString();
            if (ref.isEmpty() || ref.startsWith("#") || ref.contains(":")) continue;
            if (known.contains(namespace + ":" + ref)) continue;
            textures.addProperty(e.getKey(), "minecraft:" + ref);
            changed = true;
        }
        return changed ? root.toString().getBytes(StandardCharsets.UTF_8) : data;
    }
}
