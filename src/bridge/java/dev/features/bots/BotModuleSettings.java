package dev.features.bots;

import com.google.gson.JsonElement;
import dev.core.module.Module;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.Setting;
import dev.features.bots.store.BotAccount;
import dev.features.bots.store.BotAccountStore;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-bot values for a short, curated list of settings of each bot module (like Britva's per-bot settings). The values
 * live in bots.json; while a bot's context is active they are written into the module's Setting objects and your own
 * values are put back when the context ends, so the main account's settings never change.
 */
public final class BotModuleSettings {
    /** Settings exposed per bot; null = every setting of the module except its bind. */
    private static final Map<String, List<String>> CURATED = Map.of(
        "AutoWarden", List.of(),
        "AutoCaptcha", List.of(),
        "AntiAFK", List.of("Idle", "Interval"));
    private static final Map<String, Map<String, Map<String, JsonElement>>> unsaved = new ConcurrentHashMap<>();
    private static final ArrayDeque<List<Runnable>> restores = new ArrayDeque<>();

    private BotModuleSettings() {
    }

    public static List<Setting<?>> curated(Module module) {
        List<String> names = CURATED.get(module.name);
        List<Setting<?>> out = new ArrayList<>();
        for (Setting<?> setting : module.getSettings()) {
            if (setting instanceof KeybindSetting || setting == module.bindMode) continue;
            if (names == null || names.contains(setting.name)) out.add(setting);
        }
        return out;
    }

    private static @Nullable Map<String, Map<String, JsonElement>> values(String nickname, boolean create) {
        BotAccount account = BotAccountStore.find(nickname);
        if (account != null) {
            if (account.moduleSettings == null) account.moduleSettings = new HashMap<>();
            return account.moduleSettings;
        }
        String key = nickname.toLowerCase(Locale.ROOT);
        return create ? unsaved.computeIfAbsent(key, k -> new ConcurrentHashMap<>()) : unsaved.get(key);
    }

    private static @Nullable JsonElement value(String nickname, Module module, Setting<?> setting) {
        Map<String, Map<String, JsonElement>> map = values(nickname, false);
        if (map == null) return null;
        Map<String, JsonElement> forModule = map.get(module.name);
        return forModule == null ? null : forModule.get(setting.name);
    }

    /**
     * Runs an action with the bot's value in the setting (for showing or editing it in the card), stores what the
     * action left as the bot's value when {@code store} is set, then puts your value back.
     */
    public static void with(String nickname, Module module, Setting<?> setting, boolean store, Runnable action) {
        JsonElement mine = setting.save();
        JsonElement theirs = value(nickname, module, setting);
        try {
            if (theirs != null) setting.load(theirs);
            JsonElement before = setting.save();
            action.run();
            JsonElement now = setting.save();
            if (store && !now.equals(before)) {
                if (BotAccountStore.find(nickname) != null) {
                    BotAccountStore.update(nickname, a -> {
                        if (a.moduleSettings == null) a.moduleSettings = new HashMap<>();
                        a.moduleSettings.computeIfAbsent(module.name, k -> new HashMap<>()).put(setting.name, now);
                    });
                } else {
                    values(nickname, true).computeIfAbsent(module.name, k -> new ConcurrentHashMap<>()).put(setting.name, now);
                }
            }
        } finally {
            setting.load(mine);
        }
    }

    /** BotContext.enter: the bot's values go into the settings of the modules it runs. */
    static void enter(BotSession session) {
        List<Runnable> undo = new ArrayList<>();
        if (BotModules.any(session)) {
            for (String name : BotModules.WHITELIST) {
                Module module = BotModules.module(name);
                if (module == null || !BotModules.on(session, module)) continue;
                for (Setting<?> setting : curated(module)) {
                    JsonElement theirs = value(session.nickname(), module, setting);
                    if (theirs == null) continue;
                    JsonElement mine = setting.save();
                    try {
                        setting.load(theirs);
                        undo.add(() -> setting.load(mine));
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        }
        restores.push(undo);
    }

    /** BotContext.restore: your values come back. */
    static void restore() {
        List<Runnable> undo = restores.poll();
        if (undo == null) return;
        for (int i = undo.size() - 1; i >= 0; i--) {
            try {
                undo.get(i).run();
            } catch (RuntimeException ignored) {
            }
        }
    }
}
