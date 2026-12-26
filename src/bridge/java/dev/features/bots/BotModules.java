package dev.features.bots;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.client.ModuleToggleEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Module;
import dev.features.bots.store.BotAccount;
import dev.features.bots.store.BotAccountStore;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The few ruhtles modules that can run FOR a bot (whitelist only; nothing else is ever routed to bots). A module on for
 * a bot stays subscribed to the event bus; inside that bot's context (BotContext.muted) the bus delivers events only to
 * the modules on for that bot, and {@link Module#isEnabled()} reads true there; in the foreground such a module only
 * hears events if it is on for you. The module instance is shared with your account (settings included).
 */
public final class BotModules {
    /** Module names that may run for bots; the 4th is the apple farm module, looked up by name at runtime. */
    public static final List<String> WHITELIST = List.of("AutoWarden", "AutoCaptcha", "AntiAFK", "AppleFarmer");
    /** Modules that do work (count for "стадия" and the /hub button); AutoCaptcha and AntiAFK are passive helpers. */
    public static final List<String> WORK = List.of("AutoWarden", "AppleFarmer");
    private static final BotModules INSTANCE = new BotModules();
    private static volatile Map<BotSession, Set<Module>> running = Map.of();
    private static volatile boolean active;
    private static final Set<Module> subscribedForBots = ConcurrentHashMap.newKeySet();
    private static final Map<String, Set<String>> unsaved = new ConcurrentHashMap<>();

    private BotModules() {
    }

    public static void install() {
        Ruhtles.EVENT_BUS.subscribe(INSTANCE);
    }

    public static @Nullable Module module(String name) {
        if (Ruhtles.MODULES == null) return null;
        for (Module m : Ruhtles.MODULES.getAll()) if (m.name.equalsIgnoreCase(name)) return m;
        return null;
    }

    public static boolean whitelisted(Module module) {
        for (String name : WHITELIST) if (name.equalsIgnoreCase(module.name)) return true;
        return false;
    }

    private static String key(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    /** Saved flag (bots.json for saved bots, memory otherwise). */
    public static boolean on(String nickname, String moduleName) {
        BotAccount account = BotAccountStore.find(nickname);
        if (account != null) {
            for (String m : account.modules) if (m.equalsIgnoreCase(moduleName)) return true;
            return false;
        }
        Set<String> set = unsaved.get(key(nickname));
        return set != null && set.contains(key(moduleName));
    }

    public static boolean toggle(String nickname, String moduleName) {
        boolean now = !on(nickname, moduleName);
        if (BotAccountStore.find(nickname) != null) {
            BotAccountStore.update(nickname, a -> {
                a.modules.removeIf(m -> m.equalsIgnoreCase(moduleName));
                if (now) a.modules.add(moduleName);
            });
        } else {
            Set<String> set = unsaved.computeIfAbsent(key(nickname), k -> ConcurrentHashMap.newKeySet());
            if (now) set.add(key(moduleName));
            else set.remove(key(moduleName));
        }
        refresh();
        return now;
    }

    /** Hot path: is this module on for the given running bot. */
    public static boolean on(@Nullable BotSession session, Module module) {
        if (session == null) return false;
        Set<Module> set = running.get(session);
        return set != null && set.contains(module);
    }

    public static boolean any(@Nullable BotSession session) {
        return session != null && running.containsKey(session);
    }

    /** True inside a bot's context for a module on for that bot: Module.isEnabled() then reads true. */
    public static boolean forced(Module module) {
        return active && BotContext.muted() && on(BotContext.current(), module);
    }

    /** Event bus fast path. */
    public static boolean filtering() {
        return BotContext.muted() || active;
    }

    /** Event bus: may this listener owner hear the event now. */
    public static boolean allow(@Nullable Object owner) {
        if (BotContext.muted()) return owner instanceof Module module && on(BotContext.current(), module);
        // Foreground: a whitelisted module that is subscribed only for bots stays deaf for you.
        return !(owner instanceof Module module && subscribedForBots.contains(module) && !module.isEnabled());
    }

    /** Rebuilds who runs what and keeps the needed modules subscribed. Call when sessions or flags change. */
    public static void refresh() {
        Map<BotSession, Set<Module>> map = new HashMap<>();
        Set<Module> needed = new HashSet<>();
        for (BotSession session : BotManager.get().sessions()) {
            if (session.isPrimary()) continue;
            Set<Module> set = new HashSet<>();
            for (String name : WHITELIST) {
                Module module = module(name);
                if (module != null && on(session.nickname(), name)) set.add(module);
            }
            if (!set.isEmpty()) map.put(session, set);
            needed.addAll(set);
        }
        running = map;
        active = !map.isEmpty();
        for (Module module : needed) {
            if (!Ruhtles.EVENT_BUS.isSubscribed(module)) {
                Ruhtles.EVENT_BUS.subscribe(module);
                subscribedForBots.add(module);
            }
        }
        for (Module module : Set.copyOf(subscribedForBots)) {
            if (needed.contains(module)) continue;
            subscribedForBots.remove(module);
            if (!module.isEnabled()) Ruhtles.EVENT_BUS.unsubscribe(module);
        }
    }

    /** Turning a module off for yourself unsubscribes it; bots that run it get it back. */
    @EventHandler
    private void onToggle(ModuleToggleEvent event) {
        if (!whitelisted(event.module)) return;
        if (event.enabled) subscribedForBots.remove(event.module);
        else if (active) refresh();
    }

    /** Inside the bot's world tick: Pre before, Post after, to its modules only. */
    static void preTick(BotSession session) {
        if (any(session)) Ruhtles.EVENT_BUS.post(TickEvent.Pre.get());
    }

    static void postTick(BotSession session) {
        if (any(session)) Ruhtles.EVENT_BUS.post(TickEvent.Post.get());
    }

    /**
     * Network thread: a background bot's received packet is replayed to its modules on the game thread inside its
     * context (cannot be cancelled). Returns true when the packet belongs to a background session.
     */
    public static boolean backgroundReceive(PacketListener listener, Packet<?> packet) {
        BotManager manager = BotManager.get();
        if (!manager.isBackground(listener)) return false;
        BotSession session = manager.sessionOf(listener);
        if (session == null || !any(session)) return true;
        Minecraft.getInstance().execute(() -> {
            if (manager.sessions().contains(session) && session != manager.controlled()) {
                manager.runAs(session, () -> Ruhtles.EVENT_BUS.post(new PacketEvent.Receive(packet)));
            }
        });
        return true;
    }
}
