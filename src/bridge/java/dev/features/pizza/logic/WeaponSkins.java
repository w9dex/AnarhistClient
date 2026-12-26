package dev.features.pizza.logic;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

public final class WeaponSkins {
    public enum Team { CT, T }

    public record Skin(String id, String name, boolean builtin) {
    }

    private record Builtin(String key, String name, Recolor recolor) {
    }

    @FunctionalInterface
    private interface Recolor {
        int apply(int argb, float u, float v);
    }

    public static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("ruhtles").resolve("skins");
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("ruhtles").resolve("skins.json");
    public static final String BUILTIN = "builtin:";
    public static final String FILE_PREFIX = "file:";
    public static final String PACK = "pack:";

    private static final List<Builtin> BUILTINS = List.of(
        new Builtin("blackout", "Blackout", (c, u, v) -> ramp(c, 0xFF0A0A0C, 0xFF2A2B30, 0xFF6A6D78)),
        new Builtin("gold", "Gold", (c, u, v) -> ramp(c, 0xFF3A2306, 0xFFC8901C, 0xFFFFF0A0)),
        new Builtin("crimson", "Crimson Web", (c, u, v) -> ramp(c, 0xFF120203, 0xFF9A0E16, 0xFFFF8A8A)),
        new Builtin("arctic", "Arctic", (c, u, v) -> ramp(c, 0xFF0E2340, 0xFF5AA8E0, 0xFFF4FBFF)),
        new Builtin("toxic", "Toxic", (c, u, v) -> ramp(c, 0xFF07170A, 0xFF2FB838, 0xFFD8FF7A)),
        new Builtin("fade", "Fade", WeaponSkins::fade),
        new Builtin("neon", "Neon Rider", (c, u, v) -> ramp(c, 0xFF14062A, 0xFFD02CD8, 0xFF7DF7FF)),
        new Builtin("hue90", "Hue +90", (c, u, v) -> hue(c, 90)),
        new Builtin("hue180", "Hue 180", (c, u, v) -> hue(c, 180)),
        new Builtin("hue270", "Hue -90", (c, u, v) -> hue(c, 270)),
        new Builtin("negative", "Negative", (c, u, v) -> (c & 0xFF000000) | (~c & 0xFFFFFF)));

    private static final Map<Team, Map<String, String>> SELECTED = new EnumMap<>(Team.class);
    private static boolean loaded;
    private static final Map<String, List<Skin>> FILES = new HashMap<>();
    private static final Map<String, Identifier> TEXTURES = new HashMap<>();
    private static final Identifier MISSING = Identifier.fromNamespaceAndPath("ruhtles", "weapon_skin/missing");
    private static final ArrayDeque<String[]> QUEUE = new ArrayDeque<>();
    private static final Set<String> QUEUED = new java.util.HashSet<>();
    private static int counter;
    private static Object madeWith;

    private static @Nullable String previewSkin;
    private static int version;
    private static int resolvedVersion = -1;
    private static final Map<TextureAtlasSprite, Object[]> RESOLVED = new IdentityHashMap<>();
    private static final Map<BakedQuad, BakedQuad> REMAPPED = new IdentityHashMap<>();
    private static final Map<BakedQuad, Object[]> MOVED = new IdentityHashMap<>();
    private static final Object NONE = new Object();

    public static final int CT = 1, T = 2, PREVIEW = 3;

    private static Team detected = Team.CT;

    private WeaponSkins() {
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        for (Team team : Team.values()) SELECTED.put(team, new TreeMap<>());
        try {
            if (!Files.isRegularFile(FILE)) return;
            JsonObject json = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Team team : Team.values()) {
                String key = team.name().toLowerCase(Locale.ROOT);
                if (!json.has(key)) continue;
                JsonObject weapons = json.getAsJsonObject(key);
                for (String weapon : weapons.keySet()) SELECTED.get(team).put(weapon, weapons.get(weapon).getAsString());
            }
        } catch (Exception ignored) {
        }
    }

    private static void save() {
        try {
            JsonObject json = new JsonObject();
            for (Team team : Team.values()) {
                JsonObject weapons = new JsonObject();
                for (Map.Entry<String, String> e : SELECTED.get(team).entrySet()) weapons.addProperty(e.getKey(), e.getValue());
                json.add(team.name().toLowerCase(Locale.ROOT), weapons);
            }
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(json), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    public static @Nullable String selected(String weapon, Team team) {
        load();
        return SELECTED.get(team).get(weapon);
    }

    public static void select(String weapon, Team team, @Nullable String skin) {
        load();
        if (skin == null) SELECTED.get(team).remove(weapon);
        else SELECTED.get(team).put(weapon, skin);
        version++;
        save();
    }

    public static int selectedCount(Team team) {
        load();
        return SELECTED.get(team).size();
    }

    public static List<Skin> skins(String weapon) {
        List<Skin> list = new ArrayList<>();
        List<String> pack = CherryWeapons.packSkins(weapon);
        for (int i = 0; i < pack.size(); i++) list.add(new Skin(PACK + pack.get(i), "Skin #" + (i + 1), false));
        for (Builtin builtin : BUILTINS) list.add(new Skin(BUILTIN + builtin.key(), builtin.name(), true));
        list.addAll(FILES.computeIfAbsent(weapon, WeaponSkins::scan));
        return list;
    }

    public static String name(@Nullable String id) {
        if (id == null) return "Default";
        if (id.startsWith(PACK)) {
            String texture = id.substring(PACK.length());
            String weapon = CherryWeapons.weaponOfTexture(texture);
            int n = weapon == null ? -1 : CherryWeapons.packSkins(weapon).indexOf(texture);
            return n < 0 ? "Skin" : "Skin #" + (n + 1);
        }
        if (id.startsWith(BUILTIN)) {
            for (Builtin builtin : BUILTINS) if (id.equals(BUILTIN + builtin.key())) return builtin.name();
        }
        if (id.startsWith(FILE_PREFIX)) {
            String file = id.substring(FILE_PREFIX.length());
            int dot = file.lastIndexOf('.');
            return dot > 0 ? file.substring(0, dot) : file;
        }
        return id;
    }

    private static List<Skin> scan(String weapon) {
        List<Skin> list = new ArrayList<>();
        Path folder = DIR.resolve(weapon);
        if (!Files.isDirectory(folder)) return list;
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                .sorted()
                .forEach(p -> {
                    String file = p.getFileName().toString();
                    list.add(new Skin(FILE_PREFIX + file, name(FILE_PREFIX + file), false));
                });
        } catch (Exception ignored) {
        }
        return list;
    }

    public static void rescan() {
        FILES.clear();
        try {
            Files.createDirectories(DIR);
            for (String weapon : CherryWeapons.knownWeapons()) Files.createDirectories(DIR.resolve(weapon));
        } catch (Exception ignored) {
        }
        var manager = Minecraft.getInstance().getTextureManager();
        TEXTURES.entrySet().removeIf(e -> {
            if (!e.getKey().contains("|" + FILE_PREFIX)) return false;
            if (e.getValue() != MISSING) manager.release(e.getValue());
            return true;
        });
        version++;
    }

    public static @Nullable Identifier texture(String texture, String skin) {
        String key = texture + "|" + skin;
        Identifier made = TEXTURES.get(key);
        if (made != null) return made == MISSING ? null : made;
        if (QUEUED.add(key)) QUEUE.add(new String[] { texture, skin });
        return null;
    }

    public static void flush() {
        Minecraft mc = Minecraft.getInstance();
        if (madeWith != mc.getResourceManager()) {
            madeWith = mc.getResourceManager();
            for (Identifier id : TEXTURES.values()) if (id != MISSING) mc.getTextureManager().release(id);
            TEXTURES.clear();
            REMAPPED.clear();
            MOVED.clear();
            version++;
        }
        boolean any = false;
        while (!QUEUE.isEmpty()) {
            String[] job = QUEUE.poll();
            String key = job[0] + "|" + job[1];
            QUEUED.remove(key);
            if (TEXTURES.containsKey(key)) continue;
            TEXTURES.put(key, make(job[0], job[1]));
            any = true;
        }
        if (any) version++;
    }

    private static Identifier make(String texture, String skin) {
        Minecraft mc = Minecraft.getInstance();
        try (NativeImage original = readPack(texture)) {
            if (original == null) return MISSING;
            NativeImage image;
            if (skin.startsWith(BUILTIN)) {
                Builtin builtin = null;
                for (Builtin b : BUILTINS) if (skin.equals(BUILTIN + b.key())) builtin = b;
                if (builtin == null) return MISSING;
                int w = original.getWidth(), h = original.getHeight();
                image = new NativeImage(w, h, false);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int c = original.getPixel(x, y);
                        image.setPixel(x, y, (c >>> 24) == 0 ? c : builtin.recolor().apply(c, (x + 0.5f) / w, (y + 0.5f) / h));
                    }
                }
            } else if (skin.startsWith(FILE_PREFIX)) {
                String weapon = CherryWeapons.weaponOfTexture(texture);
                if (weapon == null) return MISSING;
                Path file = DIR.resolve(weapon).resolve(skin.substring(FILE_PREFIX.length()));
                if (!Files.isRegularFile(file)) return MISSING;
                try (InputStream in = Files.newInputStream(file)) {
                    image = NativeImage.read(in);
                }
                if (Math.abs((float) image.getWidth() / image.getHeight() - (float) original.getWidth() / original.getHeight()) > 0.01f) {
                    image.close();
                    return MISSING;
                }
            } else {
                return MISSING;
            }
            Identifier id = Identifier.fromNamespaceAndPath("ruhtles", "weapon_skin/" + (counter++));
            String label = "ruhtles weapon skin " + texture + " " + skin;
            mc.getTextureManager().register(id, new DynamicTexture(() -> label, image));
            return id;
        } catch (Exception e) {
            return MISSING;
        }
    }

    private static @Nullable NativeImage readPack(String texture) throws Exception {
        Identifier id = Identifier.parse(texture);
        Identifier file = Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/" + id.getPath() + ".png");
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) return null;
        try (InputStream in = resource.get().open()) {
            NativeImage image = NativeImage.read(in);
            if (image.getHeight() > image.getWidth() && image.getHeight() % image.getWidth() == 0 && hasAnimation(file)) {
                NativeImage frame = new NativeImage(image.getWidth(), image.getWidth(), false);
                for (int y = 0; y < frame.getHeight(); y++) for (int x = 0; x < frame.getWidth(); x++) frame.setPixel(x, y, image.getPixel(x, y));
                image.close();
                return frame;
            }
            return image;
        }
    }

    private static boolean hasAnimation(Identifier file) {
        return Minecraft.getInstance().getResourceManager().getResource(file.withSuffix(".mcmeta")).isPresent();
    }

    private static float luminance(int c) {
        return (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
    }

    private static int ramp(int c, int dark, int mid, int light) {
        float l = Math.clamp((luminance(c) - 0.5f) * 1.25f + 0.5f, 0, 1);
        int rgb = l < 0.5f ? lerp(dark, mid, l * 2) : lerp(mid, light, (l - 0.5f) * 2);
        return (c & 0xFF000000) | (rgb & 0xFFFFFF);
    }

    private static int fade(int c, float u, float v) {
        float t = Math.clamp(u * 0.7f + v * 0.3f, 0, 1);
        int color = t < 0.5f ? lerp(0xFFE84AA8, 0xFFF2D04A, t * 2) : lerp(0xFFF2D04A, 0xFF4A7CF2, (t - 0.5f) * 2);
        float l = 0.35f + 0.85f * luminance(c);
        int r = Math.min(255, Math.round(((color >> 16) & 0xFF) * l));
        int g = Math.min(255, Math.round(((color >> 8) & 0xFF) * l));
        int b = Math.min(255, Math.round((color & 0xFF) * l));
        return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int hue(int c, float degrees) {
        float[] hsb = java.awt.Color.RGBtoHSB((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, null);
        float saturation = Math.max(hsb[1], 0.35f);
        float h = hsb[1] < 0.05f ? degrees / 360f : hsb[0] + degrees / 360f;
        int rgb = java.awt.Color.HSBtoRGB(h - (float) Math.floor(h), saturation, hsb[2]);
        return (c & 0xFF000000) | (rgb & 0xFFFFFF);
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    public static void setPreviewSkin(@Nullable String skin) {
        if (java.util.Objects.equals(skin, previewSkin)) return;
        previewSkin = skin;
        version++;
    }

    public static @Nullable Object resolve(TextureAtlasSprite sprite, int context) {
        if (context < CT || context > PREVIEW) return null;
        if (resolvedVersion != version) {
            resolvedVersion = version;
            RESOLVED.clear();
        }
        Object[] known = RESOLVED.computeIfAbsent(sprite, s -> new Object[3]);
        Object found = known[context - 1];
        if (found == null) {
            found = NONE;
            String texture = sprite.contents().name().getPath();
            String weapon = CherryWeapons.weaponOfTexture(texture);
            if (weapon != null) {
                String skin = context == PREVIEW ? previewSkin : selected(weapon, context == CT ? Team.CT : Team.T);
                if (skin != null && skin.startsWith(PACK)) {
                    found = packSprite(sprite, skin.substring(PACK.length()));
                } else if (skin != null) {
                    Identifier made = texture(texture, skin);
                    if (made == null && TEXTURES.get(texture + "|" + skin) == null) return null;
                    if (made != null) found = made;
                }
            }
            known[context - 1] = found;
        }
        return found == NONE ? null : found;
    }

    private static Object packSprite(TextureAtlasSprite sprite, String texture) {
        try {
            if (!(Minecraft.getInstance().getTextureManager().getTexture(sprite.atlasLocation()) instanceof net.minecraft.client.renderer.texture.TextureAtlas atlas)) return NONE;
            TextureAtlasSprite target = atlas.getSprite(Identifier.parse(texture));
            if (target == sprite || target == atlas.missingSprite()) return NONE;
            return target;
        } catch (Exception e) {
            return NONE;
        }
    }

    public static BakedQuad move(BakedQuad quad, TextureAtlasSprite target) {
        Object[] done = MOVED.get(quad);
        if (done != null && done[0] == target) return (BakedQuad) done[1];
        if (MOVED.size() > 50_000) MOVED.clear();
        TextureAtlasSprite sprite = quad.materialInfo().sprite();
        float u0 = sprite.getU0(), v0 = sprite.getV0();
        float du = sprite.getU1() - u0 == 0 ? 1 : sprite.getU1() - u0, dv = sprite.getV1() - v0 == 0 ? 1 : sprite.getV1() - v0;
        float tu0 = target.getU0(), tv0 = target.getV0(), tdu = target.getU1() - tu0, tdv = target.getV1() - tv0;
        long[] uv = new long[4];
        for (int i = 0; i < 4; i++) {
            long packed = quad.packedUV(i);
            uv[i] = UVPair.pack(tu0 + (UVPair.unpackU(packed) - u0) / du * tdu, tv0 + (UVPair.unpackV(packed) - v0) / dv * tdv);
        }
        BakedQuad moved = new BakedQuad(quad.position0(), quad.position1(), quad.position2(), quad.position3(), uv[0], uv[1], uv[2], uv[3],
            quad.direction(), quad.materialInfo());
        MOVED.put(quad, new Object[] { target, moved });
        return moved;
    }

    private static final Map<String, String> CATALOG_KEYS = Map.ofEntries(
        Map.entry("m4a1s", "m4a1-s"), Map.entry("galilar", "galil"), Map.entry("sg553", "sg_553"), Map.entry("ssg08", "ssg_08"),
        Map.entry("deagle", "desert_eagle"), Map.entry("usp", "usp_s"), Map.entry("glock18", "glock_18"), Map.entry("cz75a", "cz_75"),
        Map.entry("berettas", "berettas_one"), Map.entry("fiveseven", "five_seven"), Map.entry("revolver", "revolver_r8"),
        Map.entry("tec9", "tec_9"), Map.entry("taser", "zeus_x27"), Map.entry("mac10", "mac_10"), Map.entry("mp5sd", "mp5_sd"),
        Map.entry("bizon", "bison"), Map.entry("ump45", "ump_45"), Map.entry("mag7", "mag_7"), Map.entry("sawedoff", "sawed_off"));
    private static @Nullable Map<String, Integer> catalog;

    public static int catalogCount(String weapon) {
        if (catalog == null) {
            Map<String, Integer> counts = new HashMap<>();
            try (InputStream in = WeaponSkins.class.getResourceAsStream("/assets/ruhtles/skinchanger/skins_manifest.json")) {
                if (in != null) {
                    for (var element : JsonParser.parseReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray()) {
                        JsonObject w = element.getAsJsonObject();
                        counts.put(w.get("key").getAsString(), w.get("skinsCount").getAsInt() - 1);
                    }
                }
            } catch (Exception ignored) {
            }
            catalog = counts;
        }
        return catalog.getOrDefault(CATALOG_KEYS.getOrDefault(weapon, weapon), -1);
    }

    public static BakedQuad remap(BakedQuad quad) {
        BakedQuad done = REMAPPED.get(quad);
        if (done != null) return done;
        if (REMAPPED.size() > 50_000) REMAPPED.clear();
        TextureAtlasSprite sprite = quad.materialInfo().sprite();
        float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
        float du = u1 - u0 == 0 ? 1 : u1 - u0, dv = v1 - v0 == 0 ? 1 : v1 - v0;
        long[] uv = new long[4];
        for (int i = 0; i < 4; i++) {
            long packed = quad.packedUV(i);
            uv[i] = UVPair.pack((UVPair.unpackU(packed) - u0) / du, (UVPair.unpackV(packed) - v0) / dv);
        }
        done = new BakedQuad(quad.position0(), quad.position1(), quad.position2(), quad.position3(), uv[0], uv[1], uv[2], uv[3],
            quad.direction(), quad.materialInfo());
        REMAPPED.put(quad, done);
        return done;
    }

    private static final Set<String> CT_ONLY = Set.of("m4a4", "m4a1s", "usp", "p2000", "famas", "aug", "mag7", "scar20", "mp9", "fiveseven");
    private static final Set<String> T_ONLY = Set.of("ak47", "glock18", "galilar", "sg553", "tec9", "mac10", "sawedoff", "g3sg1");

    public static Team detectTeam() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return detected;
        PlayerTeam team = mc.player.getTeam();
        if (team != null) {
            String text = (team.getName() + " " + team.getDisplayName().getString() + " " + team.getPlayerPrefix().getString()).toLowerCase(Locale.ROOT);
            if (text.contains("counter") || text.matches(".*\\bct\\b.*") || text.contains("спецназ")) return detected = Team.CT;
            if (text.contains("terror") || text.matches(".*\\bt\\b.*") || text.contains("террор")) return detected = Team.T;
        }
        String held = heldId();
        if (held != null) {
            if (CT_ONLY.contains(held)) detected = Team.CT;
            else if (T_ONLY.contains(held)) detected = Team.T;
        }
        return detected;
    }

    private static @Nullable String heldId() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        for (var passenger : mc.player.getPassengers()) {
            if (passenger instanceof net.minecraft.world.entity.Display.ItemDisplay display) {
                String weapon = CherryWeapons.weaponOf(display);
                if (weapon != null) return weapon;
            }
        }
        return null;
    }
}
