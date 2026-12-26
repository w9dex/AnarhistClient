package dev.features.pizza.logic;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class CherryWeapons {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("ruhtles").resolve("pizza_weapons.json");
    private static final Map<String, String> BY_TEXTURE = new HashMap<>();
    private static final Map<String, String> TEXTURE_OF = new HashMap<>();
    private static final Map<Character, String> ICONS = new HashMap<>();
    private static Object loadedWith;
    private static boolean loaded;
    private static long learnedAt;

    private static final Map<String, String> KNOWN = Map.ofEntries(
        Map.entry("item/0253dc52d429f435", "grenade"),
        Map.entry("item/cf3ed00e214eff4b", "hegrenade"),
        Map.entry("item/9ad69d583953e256", "molotov"),
        Map.entry("item/3c60bdd619c8b070", "incgrenade"),
        Map.entry("item/eb04a4751212e48a", "smokegrenade"),
        Map.entry("item/72a2004fc60c8d5b", "knife"),
        Map.entry("item/899d8ec209077b27", "knife"),
        Map.entry("item/2f04849b537ccd2a", "knife"),
        Map.entry("item/46f88623e5099ba2", "knife"),
        Map.entry("item/420045c66ab2e447", "knife"),
        Map.entry("item/658a39105adb73ba", "knife"),
        Map.entry("item/f2f6b0f007415074", "knife"),
        Map.entry("item/ae9f91a8bc803715", "grenade"),
        Map.entry("item/38b330379556ad8c", "knife"),
        Map.entry("item/2d65fc34d6c24566", "knife"),
        Map.entry("item/6dbaf94fc180b53d", "taser"),
        Map.entry("item/8f788f4ea9611add", "ak47"),
        Map.entry("item/d84ad253bf118e5d", "aug"),
        Map.entry("item/27d705876b2e4b60", "awp"),
        Map.entry("item/1bb4887c9d4454b4", "bizon"),
        Map.entry("item/b96382bc9d98cea3", "famas"),
        Map.entry("item/1d5f082beb1ef7e2", "g3sg1"),
        Map.entry("item/c243745fe8b20a8d", "galilar"),
        Map.entry("item/d158a9c80a9d1b79", "m249"),
        Map.entry("item/bcf40764538fe838", "m4a1s"),
        Map.entry("item/bf983b9c8ac70767", "mac10"),
        Map.entry("item/5d87c04a0d944939", "mag7"),
        Map.entry("item/525ad0fec3eebe2e", "mp5sd"),
        Map.entry("item/a533761978888265", "mp7"),
        Map.entry("item/99d13dc92d35127d", "mp9"),
        Map.entry("item/30b89115cfb94b50", "negev"),
        Map.entry("item/f450b104d0d35c57", "p90"),
        Map.entry("item/553f734009a46229", "sawedoff"),
        Map.entry("item/7b36011d7e8d115c", "scar20"),
        Map.entry("item/42f8ee15fd7d557d", "sg553"),
        Map.entry("item/a8d14a7eae2e05f0", "ssg08"),
        Map.entry("item/a8d8b853ef0b8e63", "ump45"),
        Map.entry("item/13fe4726cf3eaaeb", "xm1014"),
        Map.entry("item/c9b08885737b36d5", "berettas"),
        Map.entry("item/a559036a4fd59c41", "cz75a"),
        Map.entry("item/8b3a5d91ba8b8dbb", "C4"),
        Map.entry("item/c6ea4de748988458", "deagle"),
        Map.entry("item/fb196143a320b53c", "fiveseven"),
        Map.entry("item/d2868bf894e9a3d2", "glock18"),
        Map.entry("item/00e7e63ffcdc9d12", "p2000"),
        Map.entry("item/f52cd665cbb621c1", "p250"),
        Map.entry("item/866a4f22aba2f4ab", "revolver"),
        Map.entry("item/0c62e26f96e56b01", "tec9"),
        Map.entry("item/a6df25e2124c332a", "usp"),
        Map.entry("item/9ea42a85db8b3b3a", "m4a4"),
        Map.entry("item/fa9998a50422c0f5", "nova"));

    private CherryWeapons() {
    }

    private static void ensure() {
        Minecraft mc = Minecraft.getInstance();
        Object resources = mc.getResourceManager();
        if (resources != loadedWith) {
            loadedWith = resources;
            TEXTURE_OF.clear();
            ICONS.clear();
            index = null;
            readIcons();
        }
        if (!loaded) {
            loaded = true;
            try {
                if (Files.isRegularFile(FILE)) {
                    JsonObject json = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
                    for (String key : json.keySet()) BY_TEXTURE.put(key, json.get(key).getAsString());
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static void readIcons() {
        try {
            JsonObject font = read(Identifier.fromNamespaceAndPath("glyphs", "font/font.json"));
            if (font == null) return;
            for (JsonElement element : font.getAsJsonArray("providers")) {
                JsonObject provider = element.getAsJsonObject();
                if (!provider.has("file") || !provider.has("chars")) continue;
                String file = provider.get("file").getAsString();
                if (!file.startsWith("cstrike:world/equipment/")) continue;
                String name = file.substring(file.lastIndexOf('/') + 1).replace(".png", "");
                for (JsonElement line : provider.getAsJsonArray("chars")) {
                    for (char c : line.getAsString().toCharArray()) ICONS.put(c, name);
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static String name(String model) {
        if (model == null || model.isEmpty()) return "";
        ensure();
        String texture = textureOf(model);
        if (texture != null) {
            String named = weaponOfTexture(texture);
            if (named != null) return pretty(named);
        }
        return guess(model);
    }

    public static String held() {
        ensure();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return "";
        if (dev.features.misc.CherryDebug.gunHeld()) return dev.features.misc.CherryDebug.heldWeapon();
        for (Entity passenger : mc.player.getPassengers()) {
            if (!(passenger instanceof Display.ItemDisplay display)) continue;
            Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
            if (state == null) continue;
            Identifier model = state.itemStack().get(DataComponents.ITEM_MODEL);
            if (model == null) continue;
            String texture = textureOf(model.getPath());
            if (texture == null || !weaponTexture(texture)) continue;
            String named = weaponOfTexture(texture);
            if (named != null) return pretty(named);
        }
        return "";
    }

    public static @Nullable String weaponOf(Display.ItemDisplay display) {
        Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
        if (state == null) return null;
        Identifier model = state.itemStack().get(DataComponents.ITEM_MODEL);
        if (model == null) return null;
        ensure();
        String texture = textureOf(model.getPath());
        if (texture == null || !weaponTexture(texture)) return null;
        return weaponOfTexture(texture);
    }

    public static @Nullable String weaponOfTexture(String texture) {
        String named = KNOWN.get(texture);
        if (named != null) return named;
        PackIndex found = index;
        return found == null ? null : found.weaponOfSkin().get(texture);
    }

    public static List<String> texturesOf(String weapon) {
        return KNOWN.entrySet().stream().filter(e -> e.getValue().equals(weapon)).map(Map.Entry::getKey).sorted().toList();
    }

    private record PackIndex(Map<String, List<String>> modelsByTexture, Map<String, String> weaponOfSkin,
                             Map<String, List<String>> skinsOfWeapon) {
    }

    private static volatile @Nullable PackIndex index;
    private static volatile boolean scanning;

    private static void scan() {
        if (index != null || scanning) return;
        scanning = true;
        var resources = Minecraft.getInstance().getResourceManager();
        Thread thread = new Thread(() -> {
            try {
                java.util.Set<String> items = new java.util.HashSet<>();
                for (Identifier id : resources.listResources("items", i -> i.getPath().endsWith(".json")).keySet()) {
                    if (id.getNamespace().equals("minecraft")) items.add(id.getPath().substring(6, id.getPath().length() - 5));
                }
                Map<String, String> textures = new HashMap<>();
                Map<String, String> parents = new HashMap<>();
                for (var entry : resources.listResources("models/item", i -> i.getPath().endsWith(".json")).entrySet()) {
                    Identifier id = entry.getKey();
                    if (!id.getNamespace().equals("minecraft")) continue;
                    String model = id.getPath().substring("models/item/".length(), id.getPath().length() - ".json".length());
                    try (Reader reader = entry.getValue().openAsReader()) {
                        JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                        String texture = firstTexture(json);
                        if (texture != null) textures.put(model, texture);
                        if (json.has("parent")) {
                            String parent = json.get("parent").getAsString();
                            if (parent.startsWith("minecraft:")) parent = parent.substring(10);
                            if (parent.startsWith("item/")) parents.put(model, parent.substring(5));
                        }
                    } catch (Exception ignored) {
                    }
                }
                Map<String, List<String>> models = new HashMap<>();
                Map<String, String> weaponOfSkin = new HashMap<>();
                Map<String, java.util.Set<String>> skins = new HashMap<>();
                for (Map.Entry<String, String> e : textures.entrySet()) {
                    String model = e.getKey(), texture = e.getValue();
                    if (KNOWN.containsKey(texture) && items.contains(model)) models.computeIfAbsent(texture, k -> new java.util.ArrayList<>()).add(model);
                    String parent = parents.get(model);
                    String base = parent == null ? null : textures.get(parent);
                    String weapon = base == null ? null : KNOWN.get(base);
                    if (weapon == null || texture.equals(base) || KNOWN.containsKey(texture)) continue;
                    weaponOfSkin.putIfAbsent(texture, weapon);
                    skins.computeIfAbsent(weapon, k -> new java.util.TreeSet<>()).add(texture);
                }
                Map<String, List<String>> skinLists = new HashMap<>();
                for (var e : skins.entrySet()) skinLists.put(e.getKey(), List.copyOf(e.getValue()));
                index = new PackIndex(models, weaponOfSkin, skinLists);
            } catch (Exception ignored) {
                index = new PackIndex(Map.of(), Map.of(), Map.of());
            } finally {
                scanning = false;
            }
        }, "ruhtles weapon scan");
        thread.setDaemon(true);
        thread.start();
    }

    private static @Nullable String firstTexture(JsonObject json) {
        if (!json.has("textures")) return null;
        JsonObject textures = json.getAsJsonObject("textures");
        String t = null;
        if (textures.has("skin")) {
            t = textures.get("skin").getAsString();
        } else {
            for (String key : textures.keySet()) {
                if (!key.equals("particle")) {
                    t = textures.get(key).getAsString();
                    break;
                }
            }
        }
        if (t != null && t.startsWith("minecraft:")) t = t.substring(10);
        return t;
    }

    public static boolean packScanned() {
        ensure();
        scan();
        return index != null;
    }

    public static List<String> modelsOf(String texture) {
        PackIndex found = packScanned() ? index : null;
        return found == null ? List.of() : found.modelsByTexture().getOrDefault(texture, List.of());
    }

    public static List<String> packSkins(String weapon) {
        PackIndex found = packScanned() ? index : null;
        return found == null ? List.of() : found.skinsOfWeapon().getOrDefault(weapon, List.of());
    }

    public static List<String> knownWeapons() {
        return KNOWN.values().stream().distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    private static final Map<String, Boolean> WEAPON_TEXTURE = new HashMap<>();

    private static boolean weaponTexture(String texture) {
        return WEAPON_TEXTURE.computeIfAbsent(texture, t -> {
            return !t.equals("item/9edf44bde637f4d4") && !t.equals("item/df1bca7a651a76e5");
        });
    }

    private static void save() {
        try {
            JsonObject json = new JsonObject();
            for (Map.Entry<String, String> entry : BY_TEXTURE.entrySet()) json.addProperty(entry.getKey(), entry.getValue());
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, new Gson().toJson(json), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static final String BOMB_TEXTURE = "item/8b3a5d91ba8b8dbb";

    public static @Nullable String weaponId(String model) {
        if (model == null || model.isEmpty()) return null;
        ensure();
        String texture = textureOf(model);
        return texture == null ? null : weaponOfTexture(texture);
    }

    public static String prettyName(String id) {
        return pretty(id);
    }

    public static boolean isBomb(String model) {
        if (model == null || model.isEmpty()) return false;
        ensure();
        return BOMB_TEXTURE.equals(textureOf(model));
    }

    public static @Nullable String texture(String model) {
        ensure();
        return textureOf(model);
    }

    private static @Nullable String textureOf(String model) {
        return TEXTURE_OF.computeIfAbsent(model, m -> {
            try {
                JsonObject json = read(Identifier.withDefaultNamespace("models/item/" + m + ".json"));
                if (json == null || !json.has("textures")) return null;
                JsonObject textures = json.getAsJsonObject("textures");
                if (textures.has("skin")) return textures.get("skin").getAsString();
                for (String key : textures.keySet()) {
                    if (!key.equals("particle")) return textures.get(key).getAsString();
                }
                return null;
            } catch (Exception e) {
                return null;
            }
        });
    }

    private static String guess(String model) {
        try {
            JsonObject json = read(Identifier.withDefaultNamespace("models/item/" + model + ".json"));
            int parts = json == null || !json.has("elements") ? -1 : json.getAsJsonArray("elements").size();
            if (parts < 0) return "Weapon";
            if (parts <= 10) return "Knife";
            if (parts <= 45) return "Pistol";
            return "Rifle";
        } catch (Exception e) {
            return "Weapon";
        }
    }

    private static String pretty(String name) {
        return switch (name) {
            case "ak47" -> "AK-47";
            case "m4a4" -> "M4A4";
            case "m4a1s" -> "M4A1-S";
            case "awp" -> "AWP";
            case "ssg08" -> "SSG 08";
            case "deagle" -> "Desert Eagle";
            case "glock18" -> "Glock-18";
            case "usp" -> "USP-S";
            case "p2000" -> "P2000";
            case "p250" -> "P250";
            case "fiveseven" -> "Five-SeveN";
            case "cz75a" -> "CZ75-Auto";
            case "tec9" -> "Tec-9";
            case "galilar" -> "Galil AR";
            case "famas" -> "FAMAS";
            case "aug" -> "AUG";
            case "sg553" -> "SG 553";
            case "mp9" -> "MP9";
            case "mac10" -> "MAC-10";
            case "mp7" -> "MP7";
            case "mp5sd" -> "MP5-SD";
            case "ump45" -> "UMP-45";
            case "p90" -> "P90";
            case "bizon" -> "PP-Bizon";
            case "g3sg1" -> "G3SG1";
            case "scar20" -> "SCAR-20";
            case "high_explosive", "hegrenade" -> "HE Grenade";
            case "molotov" -> "Molotov";
            case "incgrenade" -> "Incendiary Grenade";
            case "smokegrenade" -> "Smoke Grenade";
            case "m249" -> "M249";
            case "mag7" -> "MAG-7";
            case "xm1014" -> "XM1014";
            case "berettas" -> "Dual Berettas";
            case "revolver" -> "R8 Revolver";
            case "smg" -> "SMG";
            case "negev" -> "Negev";
            case "sawedoff" -> "Sawed-Off";
            default -> name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1).replace('_', ' ');
        };
    }

    private static @Nullable JsonObject read(Identifier id) throws Exception {
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) return null;
        try (Reader reader = resource.get().openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    public static List<String> learned() {
        ensure();
        return KNOWN.values().stream().map(CherryWeapons::pretty).distinct().sorted().toList();
    }
}
