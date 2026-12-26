package dev.features.characters.cosmetic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class Cosmetics {
    public static final List<String> TYPES = List.of("cape", "wings", "bodywear", "pet", "hat", "mount");
    public static final String MOUNT = "mount";

    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-cosmetics");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String ROOT = "/assets/" + Ruhtles.MOD_ID + "/cosmetics/";

    private static @Nullable List<Cosmetic> bundled;
    private static @Nullable List<Cosmetic> all;
    private static int remoteVersion = -1;
    private static final Map<String, Cosmetic> BY_ID = new HashMap<>();
    private static final Map<String, String> EQUIPPED = new LinkedHashMap<>();
    private static final Map<String, Optional<CosmeticModel>> MODELS = new HashMap<>();
    private static final Map<String, Optional<CapeFrames>> CAPES = new HashMap<>();
    private static boolean loaded;

    public static final Set<String> COMPANIONS = Set.of("clawd_pet", "verity_pet");
    private static boolean petOnShoulder;
    private static @Nullable String character;
    private static final Map<String, Set<String>> HIDDEN_LAYERS = new HashMap<>();

    private Cosmetics() {
    }

    public static synchronized List<Cosmetic> all() {
        if (bundled == null) {
            List<Cosmetic> list = new ArrayList<>();
            JsonElement index = readBundled("index.json");
            if (index != null && index.isJsonArray()) {
                for (JsonElement element : index.getAsJsonArray()) {
                    JsonObject entry = element.getAsJsonObject();
                    list.add(new Cosmetic(entry.get("id").getAsString(), entry.get("name").getAsString(), entry.get("type").getAsString(),
                        entry.has("frames") ? entry.get("frames").getAsInt() : 1, entry.has("icon") && entry.get("icon").getAsBoolean()));
                }
            }
            bundled = Collections.unmodifiableList(list);
        }
        List<Cosmetic> remote = RemoteCosmetics.entries();
        int version = RemoteCosmetics.version();
        if (all == null || version != remoteVersion) {
            remoteVersion = version;
            BY_ID.clear();
            List<Cosmetic> list = new ArrayList<>(bundled.size() + remote.size());
            for (Cosmetic cosmetic : bundled) {
                list.add(cosmetic);
                BY_ID.put(cosmetic.id(), cosmetic);
            }
            for (Cosmetic cosmetic : remote) {
                if (BY_ID.putIfAbsent(cosmetic.id(), cosmetic) == null) list.add(cosmetic);
            }
            all = Collections.unmodifiableList(list);
        }
        return all;
    }

    public static @Nullable Cosmetic get(String id) {
        all();
        return BY_ID.get(id);
    }

    public static boolean isEquipped(Cosmetic cosmetic) {
        load();
        return cosmetic.id().equals(EQUIPPED.get(cosmetic.type()));
    }

    public static void toggle(Cosmetic cosmetic) {
        load();
        if (isEquipped(cosmetic)) EQUIPPED.remove(cosmetic.type());
        else EQUIPPED.put(cosmetic.type(), cosmetic.id());
        save();
    }

    public static void wearOnly(List<Cosmetic> cosmetics) {
        load();
        EQUIPPED.clear();
        for (Cosmetic cosmetic : cosmetics) EQUIPPED.put(cosmetic.type(), cosmetic.id());
        save();
    }

    public static boolean isCompanion(Cosmetic cosmetic) {
        return COMPANIONS.contains(cosmetic.id());
    }

    public static boolean petOnShoulder() {
        load();
        return petOnShoulder;
    }

    public static void setPetOnShoulder(boolean value) {
        load();
        petOnShoulder = value;
        save();
    }

    public static @Nullable String followingPet() {
        load();
        String id = EQUIPPED.get("pet");
        return id != null && COMPANIONS.contains(id) && !petOnShoulder ? id : null;
    }

    public static int equippedCount() {
        load();
        return EQUIPPED.size() + (character == null ? 0 : 1);
    }

    public static @Nullable String character() {
        load();
        return character;
    }

    public static void setCharacter(@Nullable String id) {
        load();
        character = id;
        save();
    }

    public static boolean isLayerHidden(String character, String layer) {
        load();
        Set<String> hidden = HIDDEN_LAYERS.get(character);
        return hidden != null && hidden.contains(layer);
    }

    public static Set<String> hiddenLayers(String character) {
        load();
        return Collections.unmodifiableSet(HIDDEN_LAYERS.getOrDefault(character, Set.of()));
    }

    public static void setHiddenLayers(String character, Set<String> layers) {
        load();
        if (layers.isEmpty()) HIDDEN_LAYERS.remove(character);
        else HIDDEN_LAYERS.put(character, new HashSet<>(layers));
        save();
    }

    public static List<CosmeticModel> wornModels() {
        load();
        List<CosmeticModel> models = new ArrayList<>(EQUIPPED.size());
        for (String type : TYPES) {
            if (Cosmetic.CAPE.equals(type) || MOUNT.equals(type)) continue;
            String id = EQUIPPED.get(type);
            if (id != null && COMPANIONS.contains(id) && !petOnShoulder) continue;
            Cosmetic cosmetic = id == null ? null : get(id);
            if (cosmetic == null) continue;
            CosmeticModel model = model(cosmetic);
            if (model != null) models.add(model);
        }
        return models;
    }

    public static @Nullable CosmeticModel wornMount() {
        load();
        String id = EQUIPPED.get(MOUNT);
        Cosmetic cosmetic = id == null ? null : get(id);
        return cosmetic == null ? null : model(cosmetic);
    }

    public static @Nullable CosmeticModel model(Cosmetic cosmetic) {
        Optional<CosmeticModel> known = MODELS.get(cosmetic.id());
        if (known != null) return known.orElse(null);
        if (cosmetic.remote() && (cosmetic.texture() == null || !RemoteCosmetics.ensure(cosmetic.id() + ".json"))) return null;
        return MODELS.computeIfAbsent(cosmetic.id(), id -> {
            try {
                JsonElement json = read(cosmetic, id + ".json");
                return json == null ? Optional.empty() : Optional.of(new CosmeticModel(cosmetic, json.getAsJsonObject()));
            } catch (RuntimeException e) {
                LOGGER.error("Could not load cosmetic {}", id, e);
                return Optional.empty();
            }
        }).orElse(null);
    }

    public static @Nullable Identifier capeTexture() {
        load();
        String id = EQUIPPED.get(Cosmetic.CAPE);
        Cosmetic cosmetic = id == null ? null : get(id);
        if (cosmetic == null) return null;
        if (cosmetic.remote() && !CAPES.containsKey(id)
            && (cosmetic.texture() == null || !RemoteCosmetics.ensure(id + ".json"))) return null;
        CapeFrames frames = CAPES.computeIfAbsent(id, key -> Optional.ofNullable(CapeFrames.load(cosmetic))).orElse(null);
        return frames == null ? cosmetic.texture() : frames.current();
    }

    private static @Nullable JsonElement read(Cosmetic cosmetic, String file) {
        return cosmetic.remote() ? RemoteCosmetics.readJson(file) : readBundled(file);
    }

    private static @Nullable JsonElement readBundled(String file) {
        try (InputStream in = Cosmetics.class.getResourceAsStream(ROOT + file)) {
            if (in == null) return null;
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not read cosmetics/{}", file, e);
            return null;
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("cosmetics.json");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Path file = file();
        if (!Files.isRegularFile(file)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject equipped = root.has("equipped") ? root.getAsJsonObject("equipped") : new JsonObject();
            petOnShoulder = root.has("petOnShoulder") && root.get("petOnShoulder").getAsBoolean();
            character = root.has("character") && root.get("character").isJsonPrimitive() ? root.get("character").getAsString() : null;
            if (root.has("hiddenLayers")) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("hiddenLayers").entrySet()) {
                    Set<String> layers = new HashSet<>();
                    for (JsonElement layer : entry.getValue().getAsJsonArray()) layers.add(layer.getAsString());
                    if (!layers.isEmpty()) HIDDEN_LAYERS.put(entry.getKey(), layers);
                }
            }
            for (Map.Entry<String, JsonElement> entry : equipped.entrySet()) {
                String type = entry.getKey().toLowerCase(Locale.ROOT);
                String id = entry.getValue().getAsString();
                Cosmetic cosmetic = get(id);
                if (cosmetic != null ? cosmetic.type().equals(type) : TYPES.contains(type)) {
                    EQUIPPED.put(type, id);
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}, wearing nothing", file, e);
        }
    }

    private static void save() {
        JsonObject equipped = new JsonObject();
        EQUIPPED.forEach(equipped::addProperty);
        JsonObject root = new JsonObject();
        root.add("equipped", equipped);
        root.addProperty("petOnShoulder", petOnShoulder);
        if (character != null) root.addProperty("character", character);
        if (!HIDDEN_LAYERS.isEmpty()) {
            JsonObject hidden = new JsonObject();
            HIDDEN_LAYERS.forEach((id, layers) -> {
                JsonArray list = new JsonArray();
                layers.forEach(list::add);
                hidden.add(id, list);
            });
            root.add("hiddenLayers", hidden);
        }
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("Could not save {}", file, e);
        }
    }

    static final class CapeFrames {
        private final Identifier[] frames;
        private final int frameTime;
        private final long start = System.nanoTime();

        private CapeFrames(Identifier[] frames, int frameTime) {
            this.frames = frames;
            this.frameTime = frameTime;
        }

        static @Nullable CapeFrames load(Cosmetic cosmetic) {
            JsonElement json = read(cosmetic, cosmetic.id() + ".json");
            if (json == null || !json.getAsJsonObject().has("frames")) return null;
            int count = json.getAsJsonObject().get("frames").getAsInt();
            int frameTime = json.getAsJsonObject().has("frameTime") ? json.getAsJsonObject().get("frameTime").getAsInt() : 2;
            if (count <= 1) return null;
            Minecraft mc = Minecraft.getInstance();
            try (InputStream in = cosmetic.remote() ? RemoteCosmetics.open(cosmetic.id() + ".png") : mc.getResourceManager().open(cosmetic.texture());
                 NativeImage strip = NativeImage.read(in)) {
                int frameWidth = strip.getWidth();
                int frameHeight = strip.getHeight() / count;
                float scale = frameWidth / 22f;
                int width = Math.round(64 * scale);
                int height = Math.round(32 * scale);
                Identifier[] frames = new Identifier[count];
                for (int f = 0; f < count; f++) {
                    NativeImage image = new NativeImage(width, height, true);
                    for (int py = 0; py < Math.min(frameHeight, height); py++) {
                        for (int px = 0; px < Math.min(frameWidth, width); px++) {
                            image.setPixel(px, py, strip.getPixel(px, f * frameHeight + py));
                        }
                    }
                    Identifier id = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "cosmetics/cape/" + cosmetic.id() + "_" + f);
                    String label = "ruhtles cape " + cosmetic.id() + " " + f;
                    mc.getTextureManager().register(id, new DynamicTexture(() -> label, image));
                    frames[f] = id;
                }
                return new CapeFrames(frames, Math.max(1, frameTime));
            } catch (IOException | RuntimeException e) {
                LOGGER.error("Could not build the frames of cape {}", cosmetic.id(), e);
                return null;
            }
        }

        Identifier current() {
            float ticks = (System.nanoTime() - start) / 5.0e7f;
            return frames[(int) (ticks / frameTime) % frames.length];
        }
    }
}
