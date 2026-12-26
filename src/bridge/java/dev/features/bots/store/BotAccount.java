package dev.features.bots.store;

/** One saved bot account (Britva BotAccountConfig, trimmed to what the session system needs). */
public final class BotAccount {
    public String nickname;
    /** Sent as /login after joining when not empty (offline servers with an auth plugin). */
    public String password = "";
    /** Connect this bot automatically as soon as the main account joins a server. */
    public boolean autoJoin;
    /** Proxy for this bot: "" = the same as the client (ruhtles proxy), NO_PROXY = direct, otherwise a saved proxy name. */
    public String proxy = "";
    public static final String NO_PROXY = "none";
    /** Whitelisted modules that run for this bot (BotModules). */
    public java.util.List<String> modules = new java.util.ArrayList<>();
    /** Per-bot values of the curated module settings: module -> setting -> saved value (BotModuleSettings). */
    public java.util.Map<String, java.util.Map<String, com.google.gson.JsonElement>> moduleSettings = new java.util.HashMap<>();

    public BotAccount() {
    }

    public BotAccount(String nickname) {
        this.nickname = nickname;
    }
}
