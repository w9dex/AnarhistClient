package dev.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.boot.Ruhtles;
import dev.core.event.client.ModuleToggleEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Module;
import dev.core.module.ModuleManager;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.Setting;
import dev.core.module.setting.TextSetting;
import dev.core.event.bus.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class ConfigManager {
    public static final int FORMAT = 1;
    public static final String DEFAULT_CONFIG = "default";
    private static final String SHARED_CONFIG = "shared";
    private static final String BACKUP_SUFFIX = "-backup";

    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String EXTENSION = ".json";
    private static final String OLD_EXTENSION = ".cfg";
    private static final String SERVERS_NAME = "servers";
    private static final long AUTOSAVE_DELAY_MS = 1500;
    private static final long SAVE_RETRY_MS = 10_000;
    private static final int MAX_NAME_LENGTH = 32;
    private static final Set<String> RESERVED_NAMES = Set.of(
        "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
        "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9",
        "servers"
    );

    public final BooleanSetting autosave = new BooleanSetting("Autosave", "Saves every change into the active config", true);

    public static final int HISTORY_SIZE = 10;
    private static final long AUTO_SNAPSHOT_MS = 5 * 60_000;

    public record Snapshot(Path file, long time) {
    }

    private final ModuleManager modules;
    private final Path directory;
    private final Path stateFile;
    private final Path serversFile;
    private final Map<String, String> servers = new java.util.TreeMap<>();
    private String current = DEFAULT_CONFIG;
    private boolean dirty;
    private boolean loading;

    public boolean isLoading() {
        return loading;
    }
    private long lastChange;

    public ConfigManager(ModuleManager modules, Path root) {
        this.modules = modules;
        this.directory = root.resolve("configs");
        this.stateFile = root.resolve("client.json");
        this.serversFile = directory.resolve(SERVERS_NAME + EXTENSION);
        migrate();
        readServers();

        for (Module module : modules.getAll()) {
            module.bind.onChange(value -> markDirty());
            for (Setting<?> setting : module.getSettings()) setting.onChange(value -> markDirty());
        }
        autosave.onChange(value -> saveState());

        Ruhtles.EVENT_BUS.subscribe(this);
    }

    public void loadStartup() {
        readState();
        if (exists(current)) load(current);
        else save(current, false);
    }

    private void migrate() {
        if (!Files.isDirectory(directory)) return;
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path old : files.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(OLD_EXTENSION)).toList()) {
                String fileName = old.getFileName().toString();
                Path target = old.resolveSibling(fileName.substring(0, fileName.length() - OLD_EXTENSION.length()) + EXTENSION);
                try {
                    if (!Files.exists(target)) {
                        String json = ConfigCodec.decode(Files.readAllBytes(old));
                        JsonElement element = JsonParser.parseString(json);
                        writeAtomically(target, GSON.toJson(element).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                    Files.delete(old);
                } catch (Exception e) {
                    LOGGER.warn("Could not turn {} into JSON, it stays as it is", old, e);
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not look for old configs in {}", directory, e);
        }
    }

    public Path directory() {
        return directory;
    }

    public String current() {
        return current;
    }

    public boolean isDirty() {
        return dirty;
    }

    public boolean exists(String name) {
        String clean = sanitize(name);
        return !clean.isEmpty() && Files.isRegularFile(file(clean));
    }

    public List<String> list() {
        List<String> names = new ArrayList<>();

        if (Files.isDirectory(directory)) {
            try (Stream<Path> files = Files.list(directory)) {
                files.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(EXTENSION)
                        && !path.getFileName().toString().equals(SERVERS_NAME + EXTENSION))
                    .map(path -> {
                        String file = path.getFileName().toString();
                        return file.substring(0, file.length() - EXTENSION.length());
                    })
                    .forEach(names::add);
            } catch (IOException e) {
                LOGGER.warn("Failed to list configs in {}", directory, e);
            }
        }

        if (!names.contains(current)) names.add(current);
        names.sort(Comparator.comparing(name -> name.toLowerCase(Locale.ROOT)));
        return names;
    }

    public boolean save(String name) {
        return save(name, true);
    }

    private boolean save(String name, boolean manual) {
        // After .unhook the data folder is stashed; writing would recreate it and capture the all-off teardown state.
        if (!dev.core.hide.Hooks.active) return false;
        String clean = sanitize(name);
        if (clean.isEmpty()) return false;

        try {
            Files.createDirectories(directory);
            byte[] data = GSON.toJson(serialize()).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            writeAtomically(file(clean), data);
            snapshot(clean, data, manual);
        } catch (IOException e) {
            LOGGER.error("Failed to save config {}", clean, e);
            lastChange = System.currentTimeMillis() + SAVE_RETRY_MS - AUTOSAVE_DELAY_MS;
            return false;
        }

        current = clean;
        dirty = false;
        saveState();
        LOGGER.info("Saved config {}", clean);
        return true;
    }

    public boolean reset() {
        if (!save(current) || !backup(current)) return false;

        loading = true;
        try {
            List<Module> registered = List.copyOf(modules.getAll());
            for (Module module : registered) module.setEnabled(false);
            for (Module module : registered) {
                module.bind.reset();
                module.getSettings().forEach(Setting::reset);
            }
            detached.clear();
        } finally {
            loading = false;
            markDirty();
        }
        return save(current, false);
    }

    private boolean backup(String name) {
        try {
            Files.copy(file(name), file(name + BACKUP_SUFFIX), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            LOGGER.error("Could not back up config {} before the reset", name, e);
            return false;
        }
    }

    public boolean load(String name) {
        String clean = sanitize(name);
        Path file = file(clean);
        if (clean.isEmpty() || !Files.isRegularFile(file)) return false;

        JsonObject root;
        try {
            JsonElement element = JsonParser.parseString(ConfigCodec.decode(Files.readAllBytes(file)));
            if (!element.isJsonObject()) throw new JsonParseException("The config is not a JSON object");
            root = element.getAsJsonObject();
        } catch (IOException e) {
            LOGGER.error("Failed to read config {}", clean, e);
            return false;
        } catch (IllegalArgumentException | JsonParseException e) {
            LOGGER.error("Config {} is broken, moving it aside", clean, e);
            quarantine(file);
            return false;
        }

        apply(root);
        current = clean;
        dirty = false;
        saveState();
        LOGGER.info("Loaded config {}", clean);
        return true;
    }

    public String share() {
        JsonObject modulesJson = new JsonObject();
        for (Module module : modules.getAll()) {
            JsonObject moduleJson = new JsonObject();
            if (module.savesEnabledState() && module.isEnabled() != module.enabledByDefault()) moduleJson.addProperty("enabled", module.isEnabled());

            JsonObject settings = new JsonObject();
            for (Setting<?> setting : module.getSettings()) {
                if (isShared(setting) && !setting.get().equals(setting.defaultValue)) settings.add(setting.name, setting.save());
            }
            if (!settings.isEmpty()) moduleJson.add("settings", settings);
            if (!moduleJson.isEmpty()) modulesJson.add(module.name, moduleJson);
        }

        JsonObject root = new JsonObject();
        root.addProperty("name", current);
        root.add("modules", modulesJson);
        return ConfigCodec.toShareCode(root.toString());
    }

    public @Nullable String importShared(String code, @Nullable String wantedName) {
        JsonObject root;
        try {
            root = object(JsonParser.parseString(ConfigCodec.fromShareCode(code)));
        } catch (IllegalArgumentException | JsonParseException e) {
            return null;
        }
        JsonObject modulesJson = root == null ? null : object(root, "modules");
        if (modulesJson == null) return null;

        saveIfDirty();
        loading = true;
        try {
            for (Module module : modules.getAll()) applyShared(module, object(find(modulesJson, module.name, module.aliases())));
        } finally {
            loading = false;
        }

        JsonElement sharedName = root.get("name");
        String name = wantedName != null ? wantedName : sharedName instanceof JsonPrimitive primitive ? primitive.getAsString() : "";
        String saved = freeName(sanitize(name));
        return save(saved) ? saved : null;
    }

    private static void applyShared(Module module, @Nullable JsonObject json) {
        JsonObject settings = json == null ? null : object(json, "settings");
        for (Setting<?> setting : module.getSettings()) {
            if (isShared(setting)) loadSetting(setting, settings == null ? null : find(settings, setting.name, setting.aliases()));
        }
        if (!module.savesEnabledState()) return;

        JsonElement enabled = json == null ? null : json.get("enabled");
        module.setEnabled(enabled instanceof JsonPrimitive primitive && primitive.isBoolean() ? primitive.getAsBoolean() : module.enabledByDefault());
    }

    private static boolean isShared(Setting<?> setting) {
        return !(setting instanceof TextSetting) && !(setting instanceof KeybindSetting);
    }

    private String freeName(String wanted) {
        String base = wanted.isEmpty() ? SHARED_CONFIG : wanted;
        String name = base;
        for (int copy = 2; exists(name); copy++) name = sanitize(base + "-" + copy);
        return name;
    }

    public boolean delete(String name) {
        String clean = sanitize(name);
        if (clean.isEmpty()) return false;

        try {
            if (!Files.deleteIfExists(file(clean))) return false;
        } catch (IOException e) {
            LOGGER.error("Failed to delete config {}", clean, e);
            return false;
        }

        if (clean.equals(current)) {
            current = DEFAULT_CONFIG;
            markDirty();
            saveState();
        }

        LOGGER.info("Deleted config {}", clean);
        return true;
    }

    public void saveIfDirty() {
        if (dirty && autosave.isEnabled()) save(current, false);
    }

    public static String sanitize(String name) {
        StringBuilder clean = new StringBuilder();

        for (int i = 0; i < name.length() && clean.length() < MAX_NAME_LENGTH; ) {
            int codepoint = name.codePointAt(i);
            i += Character.charCount(codepoint);

            if (Character.isLetterOrDigit(codepoint) || codepoint == '-' || codepoint == '_') clean.appendCodePoint(codepoint);
            else if (Character.isWhitespace(codepoint) && !clean.isEmpty() && clean.charAt(clean.length() - 1) != ' ') clean.append(' ');
        }

        String result = clean.toString().strip();
        if (RESERVED_NAMES.contains(result.toLowerCase(Locale.ROOT))) result = "_" + result;
        return result;
    }

    private Path historyDirectory(String name) {
        return directory.resolve("history").resolve(name);
    }

    private void snapshot(String name, byte[] data, boolean manual) {
        List<Snapshot> history = history(name);
        if (!manual && !history.isEmpty() && System.currentTimeMillis() - history.getFirst().time() < AUTO_SNAPSHOT_MS) return;
        try {
            Path folder = historyDirectory(name);
            Files.createDirectories(folder);
            Files.write(folder.resolve(System.currentTimeMillis() + EXTENSION), data);
            List<Snapshot> all = history(name);
            for (int i = HISTORY_SIZE; i < all.size(); i++) Files.deleteIfExists(all.get(i).file());
        } catch (IOException e) {
            LOGGER.warn("Failed to keep the history of config {}", name, e);
        }
    }

    public List<Snapshot> history(String name) {
        String clean = sanitize(name);
        List<Snapshot> list = new ArrayList<>();
        Path folder = historyDirectory(clean);
        if (clean.isEmpty() || !Files.isDirectory(folder)) return list;
        try (Stream<Path> files = Files.list(folder)) {
            files.forEach(path -> {
                String file = path.getFileName().toString();
                if (!file.endsWith(EXTENSION)) return;
                try {
                    list.add(new Snapshot(path, Long.parseLong(file.substring(0, file.length() - EXTENSION.length()))));
                } catch (NumberFormatException ignored) {
                }
            });
        } catch (IOException e) {
            LOGGER.warn("Failed to list the history of config {}", clean, e);
        }
        list.sort(Comparator.comparingLong(Snapshot::time).reversed());
        return list;
    }

    public boolean restore(String name, Snapshot snapshot) {
        String clean = sanitize(name);
        if (clean.isEmpty() || !Files.isRegularFile(snapshot.file())) return false;
        try {
            Files.createDirectories(directory);
            writeAtomically(file(clean), Files.readAllBytes(snapshot.file()));
        } catch (IOException e) {
            LOGGER.error("Failed to restore config {}", clean, e);
            return false;
        }
        return load(clean);
    }

    public static @Nullable String currentServer() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.multiplayer.ServerData server = mc.getCurrentServer();
        if (server == null || mc.isLocalServer()) return null;
        return server.ip.trim().toLowerCase(Locale.ROOT);
    }

    public @Nullable String boundConfig(String server) {
        return servers.get(server.toLowerCase(Locale.ROOT));
    }

    public void bindServer(String server, @Nullable String config) {
        String key = server.trim().toLowerCase(Locale.ROOT);
        if (config == null) servers.remove(key);
        else servers.put(key, sanitize(config));
        saveServers();
    }

    public Map<String, String> servers() {
        return java.util.Collections.unmodifiableMap(servers);
    }

    private void readServers() {
        if (!Files.isRegularFile(serversFile)) return;
        try {
            JsonElement element = JsonParser.parseString(Files.readString(serversFile, StandardCharsets.UTF_8));
            if (!(element instanceof JsonObject object)) return;
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                if (entry.getValue() instanceof JsonPrimitive value && value.isString()) servers.put(entry.getKey().toLowerCase(Locale.ROOT), value.getAsString());
            }
        } catch (IOException | JsonParseException e) {
            LOGGER.warn("Failed to read {}", serversFile, e);
        }
    }

    private void saveServers() {
        if (!dev.core.hide.Hooks.active) return;
        JsonObject object = new JsonObject();
        servers.forEach(object::addProperty);
        try {
            Files.createDirectories(directory);
            writeAtomically(serversFile, GSON.toJson(object).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOGGER.error("Failed to save {}", serversFile, e);
        }
    }

    @EventHandler
    private void onJoin(dev.core.event.game.GameJoinedEvent event) {
        String server = currentServer();
        if (server == null) return;
        String config = boundConfig(server);
        if (config == null || config.equals(current)) return;
        if (!exists(config)) {
            dev.features.visuals.screen.Notifications.show("Config", config + " is bound to this server but does not exist", true);
            return;
        }
        saveIfDirty();
        if (load(config)) dev.features.visuals.screen.Notifications.show("Config", dev.ui.kit.Lang.format("Loaded %s for %s", config, server), false);
        else dev.features.visuals.screen.Notifications.show("Config", "Could not load " + config + ", see the log", true);
    }

    private JsonObject serialize() {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("client", FabricLoader.getInstance().getModContainer("dev")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
            .orElse("unknown"));
        root.addProperty("saved", Instant.now().toString());

        JsonObject modulesJson = new JsonObject();
        for (Module module : modules.getAll()) {
            JsonObject moduleJson = new JsonObject();
            if (module.savesEnabledState()) moduleJson.addProperty("enabled", module.isEnabled());
            moduleJson.add("bind", module.bind.save());

            JsonObject settings = new JsonObject();
            for (Setting<?> setting : module.getSettings()) settings.add(setting.name, setting.save());
            moduleJson.add("settings", settings);

            modulesJson.add(module.name, moduleJson);
        }
        // modules that are not registered right now (a script that failed or is still compiling) keep their saved state
        for (Map.Entry<String, JsonElement> entry : detached.entrySet()) {
            if (!modulesJson.has(entry.getKey())) modulesJson.add(entry.getKey(), entry.getValue().deepCopy());
        }
        root.add("modules", modulesJson);

        return root;
    }

    /** Saved state of modules the config knows but no registered module has (script modules), by module name. */
    private final Map<String, JsonElement> detached = new java.util.LinkedHashMap<>();

    private static JsonObject moduleState(Module module) {
        JsonObject moduleJson = new JsonObject();
        if (module.savesEnabledState()) moduleJson.addProperty("enabled", module.isEnabled());
        moduleJson.add("bind", module.bind.save());
        JsonObject settings = new JsonObject();
        for (Setting<?> setting : module.getSettings()) settings.add(setting.name, setting.save());
        moduleJson.add("settings", settings);
        return moduleJson;
    }

    /** A module registered at runtime: takes its saved state from the active config and saves its changes from now on. */
    public void attach(Module module) {
        module.bind.onChange(value -> markDirty());
        for (Setting<?> setting : module.getSettings()) setting.onChange(value -> markDirty());
        JsonElement saved = null;
        for (Map.Entry<String, JsonElement> entry : detached.entrySet()) {
            if (matches(entry.getKey(), module.name, module.aliases())) {
                saved = entry.getValue();
                detached.remove(entry.getKey());
                break;
            }
        }
        boolean wasLoading = loading;
        loading = true;
        try {
            applyModule(module, object(saved));
        } finally {
            loading = wasLoading;
        }
    }

    /** Remembers the state of a module about to be unregistered, so a reload of its script gets it back. */
    public void detach(Module module) {
        detached.put(module.name, moduleState(module));
    }

    private void apply(JsonObject root) {
        int format = root.get("format") instanceof JsonPrimitive primitive && primitive.isNumber() ? primitive.getAsInt() : 0;
        if (format > FORMAT) LOGGER.warn("Config was saved by a newer client (format {}), loading what this client knows", format);

        JsonObject modulesJson = object(root, "modules");
        migrateWeatherSettings(modulesJson);
        migrateLanternSettings(modulesJson);
        migrateRemovedLanternModes(modulesJson);
        loading = true;

        try {
            for (Module module : modules.getAll()) {
                JsonObject moduleJson = modulesJson == null ? null : object(find(modulesJson, module.name, module.aliases()));
                applyModule(module, moduleJson);
            }

            detached.clear();
            if (modulesJson != null) {
                for (String name : modulesJson.keySet()) {
                    if (modules.getAll().stream().noneMatch(module -> matches(name, module.name, module.aliases()))) {
                        // kept for script modules that register later (dev.scripting)
                        detached.put(name, modulesJson.get(name).deepCopy());
                        LOGGER.info("Keeping unknown module {} in config for later", name);
                    }
                }
            }
        } finally {
            loading = false;
        }
    }

    private static void migrateWeatherSettings(@Nullable JsonObject modules) {
        if (modules == null) return;
        JsonObject ambient = object(modules, "Ambient");
        JsonObject old = ambient == null ? null : object(ambient, "settings");
        if (old == null) return;
        JsonObject snow = object(modules, "Snow");
        JsonObject settings = snow == null ? null : object(snow, "settings");
        if (settings != null && settings.has("Season")) return;

        String seasonName = old.get("Season") instanceof JsonPrimitive value && value.isString() ? value.getAsString() : "Custom";
        boolean seasonal = List.of("Spring", "Summer", "Autumn", "Winter").contains(seasonName);
        boolean hurricane = old.get("Weather") instanceof JsonPrimitive value && value.isString() && value.getAsString().equals("Hurricane");
        boolean shade = old.get("Weather Shading") instanceof JsonPrimitive value && value.isString() && !value.getAsString().equals("Seasonal");
        if (!seasonal && !hurricane && !shade) return;

        if (snow == null) {
            snow = new JsonObject();
            modules.add("Snow", snow);
        }
        if (settings == null) {
            settings = new JsonObject();
            snow.add("settings", settings);
        }
        settings.addProperty("Season", seasonal ? seasonName : "Classic");
        if (old.has("Weather")) settings.add("Weather", old.get("Weather").deepCopy());
        if (old.has("Weather Shading")) settings.add("Weather Shading", old.get("Weather Shading").deepCopy());
        if (old.has("Density")) settings.add("Season Density", old.get("Density").deepCopy());
        if (ambient.get("enabled") instanceof JsonPrimitive enabled && enabled.isBoolean() && enabled.getAsBoolean()) {
            snow.addProperty("enabled", true);
        }
    }

    private static void migrateLanternSettings(@Nullable JsonObject modules) {
        if (modules == null) return;
        JsonObject old = object(modules, "Lanterns");
        if (old == null) return;
        JsonObject snow = object(modules, "Snow");
        if (snow == null) {
            snow = new JsonObject();
            modules.add("Snow", snow);
        }
        JsonObject settings = object(snow, "settings");
        if (settings == null) {
            settings = new JsonObject();
            snow.add("settings", settings);
        }
        if (!settings.has("Lantern Style")) {
            boolean enabled = old.get("enabled") instanceof JsonPrimitive value && value.isBoolean() && value.getAsBoolean();
            JsonObject previous = object(old, "settings");
            JsonElement style = previous == null ? null : previous.get("Lantern Style");
            if (enabled && style != null) settings.add("Lantern Style", style.deepCopy());
            else settings.addProperty("Lantern Style", enabled ? "Paper" : "Off");
            if (enabled) snow.addProperty("enabled", true);
            if (previous != null) {
                if (previous.has("Count") && !settings.has("Lantern Count")) settings.add("Lantern Count", previous.get("Count").deepCopy());
                if (previous.has("Size") && !settings.has("Lantern Size")) settings.add("Lantern Size", previous.get("Size").deepCopy());
            }
        }
        modules.remove("Lanterns");
    }

    private static void migrateRemovedLanternModes(@Nullable JsonObject modules) {
        if (modules == null) return;
        JsonObject snow = object(modules, "Snow");
        JsonObject settings = snow == null ? null : object(snow, "settings");
        if (settings == null || !(settings.get("Lantern Style") instanceof JsonPrimitive mode) || !mode.isString()) return;
        switch (mode.getAsString()) {
            case "Halloween" -> settings.addProperty("Lantern Style", "Garden Lanterns");
            case "Both" -> settings.addProperty("Lantern Style", "All");
        }
    }

    private void applyModule(Module module, @Nullable JsonObject json) {
        JsonObject settings = json == null ? null : object(json, "settings");

        loadSetting(module.bind, json == null ? null : json.get("bind"));
        for (Setting<?> setting : module.getSettings()) {
            loadSetting(setting, settings == null ? null : find(settings, setting.name, setting.aliases()));
        }

        if (module.savesEnabledState()) {
            JsonElement enabled = json == null ? null : json.get("enabled");
            if (enabled instanceof JsonPrimitive primitive && primitive.isBoolean()) module.setEnabled(primitive.getAsBoolean());
            else module.setEnabled(json == null && module.enabledByDefault());
        }
    }

    private static void loadSetting(Setting<?> setting, @Nullable JsonElement element) {
        if (element != null && setting.load(element)) return;

        if (element != null) LOGGER.info("Invalid value {} for setting {}, using the default", element, setting.name);
        setting.reset();
    }

    private static @Nullable JsonElement find(JsonObject object, String name, List<String> aliases) {
        JsonElement exact = object.get(name);
        if (exact != null) return exact;

        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            if (matches(entry.getKey(), name, aliases)) return entry.getValue();
        }

        return null;
    }

    private static boolean matches(String key, String name, List<String> aliases) {
        if (key.equalsIgnoreCase(name)) return true;
        for (String alias : aliases) {
            if (key.equalsIgnoreCase(alias)) return true;
        }
        return false;
    }

    private static @Nullable JsonObject object(JsonObject parent, String key) {
        return object(parent.get(key));
    }

    private static @Nullable JsonObject object(@Nullable JsonElement element) {
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private Path file(String name) {
        return directory.resolve(name + EXTENSION);
    }

    private static void writeAtomically(Path file, byte[] data) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(temp, data);

        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void quarantine(Path file) {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path target = file.resolveSibling(file.getFileName() + ".broken-" + stamp);

        try {
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
            LOGGER.warn("Moved the unreadable config to {}", target.getFileName());
        } catch (IOException e) {
            LOGGER.error("Failed to move the unreadable config {}", file, e);
        }
    }

    private void readState() {
        if (!Files.isRegularFile(stateFile)) return;

        try {
            JsonElement element = JsonParser.parseString(Files.readString(stateFile, StandardCharsets.UTF_8));
            if (!(element instanceof JsonObject state)) return;

            if (state.get("config") instanceof JsonPrimitive config && config.isString()) {
                String name = sanitize(config.getAsString());
                if (!name.isEmpty()) current = name;
            }

            if (state.get("autosave") instanceof JsonPrimitive saved && saved.isBoolean()) autosave.set(saved.getAsBoolean());
        } catch (IOException | JsonParseException e) {
            LOGGER.warn("Failed to read {}, starting with the default config", stateFile, e);
        }
    }

    private void saveState() {
        if (!dev.core.hide.Hooks.active) return;
        JsonObject state = new JsonObject();
        state.addProperty("config", current);
        state.addProperty("autosave", autosave.isEnabled());

        try {
            Files.createDirectories(stateFile.getParent());
            writeAtomically(stateFile, GSON.toJson(state).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOGGER.error("Failed to save {}", stateFile, e);
        }
    }

    private void markDirty() {
        if (loading) return;
        dirty = true;
        lastChange = System.currentTimeMillis();
    }

    @EventHandler
    private void onModuleToggle(ModuleToggleEvent event) {
        if (event.module.savesEnabledState()) markDirty();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (dirty && autosave.isEnabled() && System.currentTimeMillis() - lastChange >= AUTOSAVE_DELAY_MS) save(current, false);
    }
}
