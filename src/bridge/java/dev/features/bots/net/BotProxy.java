package dev.features.bots.net;

import dev.features.bots.store.BotAccount;
import dev.game.net.proxy.ProxyEntry;
import dev.game.net.proxy.Proxies;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * Per-bot proxy. While a bot connection is being opened, BotConnector sets the bot's choice here and the ruhtles
 * proxy hook in ConnectionMixin uses it instead of the client's selected proxy, so the same Netty proxy handler applies.
 */
public final class BotProxy {
    private static final ThreadLocal<Optional<ProxyEntry>> OVERRIDE = new ThreadLocal<>();

    private BotProxy() {
    }

    /** The proxy for the connection being opened on this thread: the bot's override, or the client's active proxy. */
    public static @Nullable ProxyEntry resolve() {
        Optional<ProxyEntry> override = OVERRIDE.get();
        return override != null ? override.orElse(null) : Proxies.active();
    }

    /** Null when the bot should use the client's proxy; an empty Optional for a direct connection. */
    static @Nullable Optional<ProxyEntry> choice(@Nullable BotAccount account) {
        if (account == null || account.proxy == null || account.proxy.isEmpty()) return null;
        if (account.proxy.equals(BotAccount.NO_PROXY)) return Optional.empty();
        ProxyEntry entry = Proxies.byName(account.proxy);
        return entry != null && entry.valid() ? Optional.of(entry) : null;
    }

    static void set(@Nullable Optional<ProxyEntry> choice) {
        if (choice == null) OVERRIDE.remove();
        else OVERRIDE.set(choice);
    }

    static void clear() {
        OVERRIDE.remove();
    }
}
