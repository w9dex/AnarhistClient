package dev.core.config;

import dev.boot.Ruhtles;
import dev.mixin.client.MinecraftUserAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.core.UUIDUtil;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

public final class Accounts {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/accounts");
    public static final Pattern VALID = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final List<String> NAMES = new ArrayList<>();
    private static @Nullable User original;
    private static net.minecraft.client.multiplayer.@Nullable ProfileKeyPairManager originalKeys;
    private static boolean loaded;
    /** Microsoft accounts: name -> saved sign-in. Kept apart from the offline nicks. */
    private static final java.util.Map<String, Premium> PREMIUM = new java.util.LinkedHashMap<>();

    public record Premium(String name, java.util.UUID uuid, String refreshToken) {
    }

    private Accounts() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("accounts.txt");
    }

    private static Path premiumFile() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("accounts_microsoft.json");
    }

    private static void loadPremium() {
        try {
            if (!Files.exists(premiumFile())) return;
            com.google.gson.JsonArray array = com.google.gson.JsonParser.parseString(Files.readString(premiumFile())).getAsJsonArray();
            for (com.google.gson.JsonElement element : array) {
                com.google.gson.JsonObject o = element.getAsJsonObject();
                Premium p = new Premium(o.get("name").getAsString(), java.util.UUID.fromString(o.get("uuid").getAsString()), o.get("refresh").getAsString());
                PREMIUM.put(p.name().toLowerCase(java.util.Locale.ROOT), p);
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read the Microsoft accounts", e);
        }
    }

    private static void savePremium() {
        try {
            com.google.gson.JsonArray array = new com.google.gson.JsonArray();
            for (Premium p : PREMIUM.values()) {
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("name", p.name());
                o.addProperty("uuid", p.uuid().toString());
                o.addProperty("refresh", p.refreshToken());
                array.add(o);
            }
            Path target = premiumFile();
            Files.createDirectories(target.getParent());
            Path temp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.writeString(temp, array.toString());
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save the Microsoft accounts", e);
        }
    }

    public static synchronized boolean premium(String name) {
        load();
        return PREMIUM.containsKey(name.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /** Remembers a signed-in Microsoft account and switches to it. */
    public static void addPremium(MicrosoftAuth.Session session) {
        synchronized (Accounts.class) {
            load();
            PREMIUM.put(session.name().toLowerCase(java.util.Locale.ROOT), new Premium(session.name(), session.uuid(), session.refreshToken()));
            savePremium();
            if (!contains(session.name())) {
                NAMES.addFirst(session.name());
                save();
            }
        }
        use(session);
    }

    /** Signs in to a saved Microsoft account again; calls back on the game thread with null or the error. */
    public static void loginPremium(String name, java.util.function.Consumer<@Nullable String> done) {
        Premium saved;
        synchronized (Accounts.class) {
            load();
            saved = PREMIUM.get(name.trim().toLowerCase(java.util.Locale.ROOT));
        }
        if (saved == null) {
            done.accept("No saved sign-in");
            return;
        }
        Premium account = saved;
        Thread thread = new Thread(() -> {
            try {
                MicrosoftAuth.Session session = MicrosoftAuth.refresh(account.refreshToken(), s -> { });
                synchronized (Accounts.class) {
                    PREMIUM.put(session.name().toLowerCase(java.util.Locale.ROOT), new Premium(session.name(), session.uuid(), session.refreshToken()));
                    savePremium();
                }
                Minecraft.getInstance().execute(() -> {
                    use(session);
                    done.accept(null);
                });
            } catch (Exception e) {
                String message = e instanceof MicrosoftAuth.AuthException ? e.getMessage() : "No connection to Microsoft";
                Minecraft.getInstance().execute(() -> done.accept(message));
            }
        }, "Ruhtles Microsoft sign-in");
        thread.setDaemon(true);
        thread.start();
    }

    /** Switches the game to a Microsoft session, with chat signing keys for it. */
    private static void use(MicrosoftAuth.Session session) {
        Minecraft mc = Minecraft.getInstance();
        synchronized (Accounts.class) {
            if (original == null) {
                original = mc.getUser();
                originalKeys = mc.getProfileKeyPairManager();
            }
        }
        User user = new User(session.name(), session.uuid(), session.accessToken(),
            session.xuid().isEmpty() ? Optional.empty() : Optional.of(session.xuid()), Optional.empty());
        ((MinecraftUserAccessor) mc).ruhtles$setUser(user);
        ((MinecraftUserAccessor) mc).ruhtles$setProfileKeyPairManager(net.minecraft.client.multiplayer.ProfileKeyPairManager.EMPTY_KEY_MANAGER);
        Thread keys = new Thread(() -> {
            try {
                com.mojang.authlib.minecraft.UserApiService api = com.mojang.authlib.services.MinecraftServicesDiscoveryService.create(mc.getProxy())
                    .createUserApiService(session.accessToken());
                net.minecraft.client.multiplayer.ProfileKeyPairManager manager =
                    net.minecraft.client.multiplayer.ProfileKeyPairManager.create(api, user, mc.gameDirectory.toPath());
                mc.execute(() -> {
                    if (mc.getUser() == user) ((MinecraftUserAccessor) mc).ruhtles$setProfileKeyPairManager(manager);
                });
            } catch (Exception e) {
                LOGGER.warn("No chat signing keys for {}", session.name(), e);
            }
        }, "Ruhtles chat keys");
        keys.setDaemon(true);
        keys.start();
    }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        loadPremium();
        try {
            if (Files.exists(file())) {
                for (String line : Files.readAllLines(file(), StandardCharsets.UTF_8)) {
                    String name = line.trim();
                    if (VALID.matcher(name).matches() && !contains(name)) NAMES.add(name);
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read the accounts", e);
        }
    }

    private static synchronized boolean save() {
        Path target = file();
        try {
            Files.createDirectories(target.getParent());
            Path pending = Files.createTempFile(target.getParent(), "accounts-", ".tmp");
            try {
                Files.write(pending, NAMES, StandardCharsets.UTF_8);
                try {
                    Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(pending);
            }
            return true;
        } catch (IOException e) {
            LOGGER.warn("Could not save the accounts", e);
            return false;
        }
    }

    private static boolean contains(String name) {
        for (String n : NAMES) if (n.equalsIgnoreCase(name)) return true;
        return false;
    }

    public static synchronized List<String> all() {
        load();
        return List.copyOf(NAMES);
    }

    /**
     * Panic ({@code .unhook}): drops the in-memory alt list so the account screen shows nothing. The on-disk file is
     * left untouched (it is stashed, not wiped) and {@code loaded} stays true so nothing reloads it this session.
     */
    public static synchronized void forget() {
        loaded = true;
        NAMES.clear();
    }

    public static synchronized boolean add(String name) {
        load();
        name = name.trim();
        if (!VALID.matcher(name).matches()) return false;
        if (contains(name)) return true;
        NAMES.addFirst(name);
        if (save()) return true;
        NAMES.removeFirst();
        return false;
    }

    public static synchronized @Nullable String addRandom() {
        load();
        String name;
        int attempts = 0;
        do {
            name = attempts++ < 32 ? random() : String.format(java.util.Locale.ROOT, "Player_%08x", ThreadLocalRandom.current().nextInt());
        } while (contains(name));
        return add(name) ? name : null;
    }

    public static synchronized boolean remove(String name) {
        load();
        String nick = name.trim();
        for (int i = 0; i < NAMES.size(); i++) {
            if (!NAMES.get(i).equalsIgnoreCase(nick)) continue;
            String removed = NAMES.remove(i);
            if (!save()) {
                NAMES.add(i, removed);
                return false;
            }
            if (PREMIUM.remove(nick.toLowerCase(java.util.Locale.ROOT)) != null) savePremium();
            return true;
        }
        return false;
    }

    public static synchronized boolean switched() {
        return original != null;
    }

    public static String current() {
        return Minecraft.getInstance().getUser().getName();
    }

    public static synchronized boolean login(String rawName) {
        String name = rawName.trim();
        if (!add(name)) return false;
        Minecraft mc = Minecraft.getInstance();
        if (original == null) {
            original = mc.getUser();
            originalKeys = mc.getProfileKeyPairManager();
        }
        User user = new User(name, UUIDUtil.createOfflinePlayerUUID(name), "0", Optional.empty(), Optional.empty());
        ((MinecraftUserAccessor) mc).ruhtles$setUser(user);
        ((MinecraftUserAccessor) mc).ruhtles$setProfileKeyPairManager(net.minecraft.client.multiplayer.ProfileKeyPairManager.EMPTY_KEY_MANAGER);
        return true;
    }

    public static synchronized boolean restore() {
        if (original == null) return false;
        ((MinecraftUserAccessor) Minecraft.getInstance()).ruhtles$setUser(original);
        if (originalKeys != null) ((MinecraftUserAccessor) Minecraft.getInstance()).ruhtles$setProfileKeyPairManager(originalKeys);
        original = null;
        originalKeys = null;
        return true;
    }

    public static String random() {
        String[] first = {"Dark", "Night", "Ice", "Fire", "Shadow", "Silent", "Lucky", "Crazy", "Mega", "Toxic", "Frost", "Neo", "Pro", "Kot", "Zaya", "Vlad", "Sasha", "Dima", "Max", "Lisa"};
        String[] second = {"Wolf", "Fox", "Killer", "Hunter", "Gamer", "Cat", "Storm", "Blade", "King", "Ghost", "Pvp", "Boss", "Star", "Panda", "Ninja"};
        ThreadLocalRandom random = ThreadLocalRandom.current();
        StringBuilder name = new StringBuilder(first[random.nextInt(first.length)]);
        if (random.nextBoolean()) name.append(random.nextBoolean() ? "_" : "").append(second[random.nextInt(second.length)]);
        if (random.nextInt(3) > 0) name.append(random.nextInt(10, 2000));
        String result = name.toString();
        return result.length() > 16 ? result.substring(0, 16) : result;
    }
}
