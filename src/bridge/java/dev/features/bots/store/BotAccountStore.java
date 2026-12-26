package dev.features.bots.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.boot.Ruhtles;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Saved bot nicknames, kept in ruhtles/bots.json (port of Britva BotConfigStore). */
public final class BotAccountStore {
    public static final Pattern VALID = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static List<BotAccount> accounts;

    private BotAccountStore() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("bots.json");
    }

    private static synchronized List<BotAccount> list() {
        if (accounts != null) return accounts;
        accounts = new ArrayList<>();
        try {
            if (Files.exists(file())) {
                List<BotAccount> read = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), new TypeToken<List<BotAccount>>() {}.getType());
                if (read != null) for (BotAccount a : read) if (a != null && a.nickname != null && VALID.matcher(a.nickname).matches()) {
                    if (a.password == null) a.password = "";
                    if (a.proxy == null) a.proxy = "";
                    if (a.modules == null) a.modules = new ArrayList<>();
                    if (a.moduleSettings == null) a.moduleSettings = new java.util.HashMap<>();
                    accounts.add(a);
                }
            }
        } catch (Exception e) {
            dev.lib.Trace.log("bots", "bots.json unreadable: " + e);
        }
        return accounts;
    }

    private static synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(list()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            dev.lib.Trace.log("bots", "bots.json not saved: " + e);
        }
    }

    public static synchronized List<BotAccount> all() {
        return Collections.unmodifiableList(new ArrayList<>(list()));
    }

    /**
     * Panic ({@code .unhook}): drops the in-memory bot list so the bots panel shows nothing. The on-disk bots.json is
     * left untouched (it is stashed, not wiped); the list is replaced with an empty, already-loaded one so nothing
     * reloads it this session.
     */
    public static synchronized void forget() {
        accounts = new ArrayList<>();
    }

    public static synchronized BotAccount find(String nickname) {
        for (BotAccount a : list()) if (a.nickname.equalsIgnoreCase(nickname)) return a;
        return null;
    }

    /** Adds the nick if it is valid and new; returns the stored account or null when the nick is invalid. */
    public static synchronized BotAccount add(String nickname) {
        String name = nickname == null ? "" : nickname.trim();
        if (!VALID.matcher(name).matches()) return null;
        BotAccount existing = find(name);
        if (existing != null) return existing;
        BotAccount account = new BotAccount(name);
        list().add(account);
        save();
        return account;
    }

    public static synchronized boolean remove(String nickname) {
        boolean removed = list().removeIf(a -> a.nickname.equalsIgnoreCase(nickname));
        if (removed) save();
        return removed;
    }

    public static synchronized void update(String nickname, Consumer<BotAccount> change) {
        BotAccount account = find(nickname);
        if (account == null) return;
        change.accept(account);
        save();
    }

    public static String generate() {
        return NicknameGenerator.generate(n -> find(n) == null);
    }
}
