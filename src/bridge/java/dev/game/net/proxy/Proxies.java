package dev.game.net.proxy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class Proxies {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/proxy");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        boolean enabled;
        boolean usePings = true;
        String selected = "";
        List<ProxyEntry> proxies = new ArrayList<>();
    }

    private static @Nullable Data data;
    public static final ThreadLocal<Boolean> PINGING = ThreadLocal.withInitial(() -> false);

    private Proxies() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("ruhtles").resolve("proxies.json");
    }

    private static synchronized Data data() {
        if (data != null) return data;
        Data d = null;
        try {
            if (Files.exists(file())) {
                d = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
            } else {
                d = importOld();
                if (d != null) {
                    data = d;
                    save();
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read the proxies", e);
        }
        if (d == null) d = new Data();
        if (d.proxies == null) d.proxies = new ArrayList<>();
        d.proxies.removeIf(p -> p == null || p.type == null);
        if (d.selected == null) d.selected = "";
        data = d;
        return d;
    }

    private static @Nullable Data importOld() {
        Path old = FabricLoader.getInstance().getConfigDir().resolve("proxyswitcher.json");
        if (!Files.exists(old)) return null;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(old, StandardCharsets.UTF_8)).getAsJsonObject();
            Data d = new Data();
            ProxyEntry main = fromOld(root);
            if (root.has("saved") && root.get("saved").isJsonArray()) {
                JsonArray saved = root.getAsJsonArray("saved");
                for (JsonElement e : saved) {
                    if (!e.isJsonObject()) continue;
                    ProxyEntry p = fromOld(e.getAsJsonObject());
                    if (p != null) addUnique(d, p);
                }
            }
            if (main != null) {
                if (main.name.isBlank()) main.name = "imported";
                addUnique(d, main);
                ProxyEntry same = find(d, main.host, main.port);
                d.selected = same == null ? main.name : same.name;
                d.enabled = root.has("enabled") && root.get("enabled").getAsBoolean();
            }
            LOGGER.info("Imported {} proxies from proxyswitcher.json", d.proxies.size());
            return d;
        } catch (Exception e) {
            LOGGER.warn("Could not import proxyswitcher.json", e);
            return null;
        }
    }

    private static @Nullable ProxyEntry fromOld(JsonObject o) {
        String host = str(o, "host");
        int port = o.has("port") ? o.get("port").getAsInt() : 0;
        ProxyEntry p = new ProxyEntry(str(o, "name"), ProxyEntry.parseType(str(o, "type")), host, port, str(o, "username"), str(o, "password"));
        return p.valid() ? p : null;
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static @Nullable ProxyEntry find(Data d, String host, int port) {
        for (ProxyEntry p : d.proxies) if (p.host.equalsIgnoreCase(host) && p.port == port) return p;
        return null;
    }

    private static void addUnique(Data d, ProxyEntry p) {
        if (find(d, p.host, p.port) != null) return;
        String base = p.name.isBlank() ? p.host : p.name;
        String name = base;
        for (int i = 2; byName(d, name) != null; i++) name = base + " " + i;
        p.name = name;
        d.proxies.add(p);
    }

    private static @Nullable ProxyEntry byName(Data d, String name) {
        for (ProxyEntry p : d.proxies) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    public static synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(data()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Could not save the proxies", e);
        }
    }

    public static synchronized List<ProxyEntry> all() {
        return new ArrayList<>(data().proxies);
    }

    public static synchronized @Nullable ProxyEntry byName(String name) {
        return byName(data(), name);
    }

    public static synchronized @Nullable ProxyEntry selected() {
        return byName(data(), data().selected);
    }

    public static synchronized void select(ProxyEntry p) {
        data().selected = p.name;
        save();
    }

    public static synchronized boolean enabled() {
        return data().enabled;
    }

    public static synchronized void setEnabled(boolean on) {
        data().enabled = on;
        save();
    }

    public static synchronized boolean usePings() {
        return data().usePings;
    }

    public static synchronized void setUsePings(boolean on) {
        data().usePings = on;
        save();
    }

    public static synchronized @Nullable ProxyEntry active() {
        if (!data().enabled) return null;
        ProxyEntry p = selected();
        return p != null && p.valid() ? p : null;
    }

    public static synchronized void put(@Nullable ProxyEntry old, ProxyEntry p) {
        Data d = data();
        boolean wasSelected = old != null && old.name.equalsIgnoreCase(d.selected);
        int at = old == null ? -1 : d.proxies.indexOf(old);
        if (old != null) d.proxies.remove(old);
        String base = p.name.isBlank() ? p.host : p.name.trim();
        String name = base;
        for (int i = 2; byName(d, name) != null; i++) name = base + " " + i;
        p.name = name;
        d.proxies.add(at < 0 ? d.proxies.size() : Math.min(at, d.proxies.size()), p);
        if (wasSelected || d.selected.isBlank()) d.selected = p.name;
        save();
    }

    public static synchronized void remove(ProxyEntry p) {
        Data d = data();
        d.proxies.remove(p);
        if (p.name.equalsIgnoreCase(d.selected)) d.selected = d.proxies.isEmpty() ? "" : d.proxies.get(0).name;
        save();
    }
}
