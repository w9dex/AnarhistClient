package dev.features.misc;

import dev.core.event.game.ReceiveMessageEvent;
import dev.ui.kit.Lang;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.game.entity.Friends;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class StreamerMode extends Module {
    private static StreamerMode instance;

    private final ModeSetting name = add(new ModeSetting("Name", "What your own name is shown as", "Ruhtles user",
        List.of("Ruhtles user", "You", "Streamer", "Me", "Random", "Custom")));
    private final dev.core.module.setting.TextSetting customName = add(new dev.core.module.setting.TextSetting("Custom name", "Your own name to show instead", "", 16, "Nickname"));
    private final BooleanSetting anarchy = add(new BooleanSetting("Anarchy", "Hides the anarchy or server number in the scoreboard", true));
    private final dev.core.module.setting.TextSetting fakeAnarchy = add(new dev.core.module.setting.TextSetting("Fake anarchy", "Number shown instead of the anarchy, empty hides it as ***", "", 4, "67"));
    private final BooleanSetting rank = add(new BooleanSetting("Rank", "Hides your rank or privilege in the scoreboard", true));
    private final BooleanSetting balance = add(new BooleanSetting("Balance", "Hides coins, money, tokens and other balances in the scoreboard", true));
    private String randomName;
    private final BooleanSetting friends = add(new BooleanSetting("Friends", "Shows friends as Friend", true));
    private final BooleanSetting others = add(new BooleanSetting("Other Players", "Shows every other player as Player", false));
    private final BooleanSetting server = add(new BooleanSetting("Server Address", "Hides the address of the server you play on", true));
    private final BooleanSetting coordinates = add(new BooleanSetting("Coordinates", "Hides your coordinates in the HUD", true));

    private long builtAt;
    private Pattern names;
    private final Map<String, String> replacements = new HashMap<>();
    private Pattern address;

    public StreamerMode() {
        super("StreamerMode", "Hides names, the server address and coordinates on screen", Category.MISC);
        instance = this;
        customName.visibleWhen(() -> name.is("Custom"));
    }

    public static boolean active() {
        return instance != null && instance.isEnabled();
    }

    public static boolean hidesServer() {
        return active() && instance.server.get();
    }

    public static boolean hidesCoordinates() {
        return active() && instance.coordinates.get();
    }

    public static String self(String real) {
        return active() ? instance.selfName() : real;
    }

    private String selfName() {
        if (name.is("Custom")) return customName.get().isBlank() ? Lang.tr("Ruhtles user") : customName.get().strip();
        if (name.is("Random")) {
            if (randomName == null) {
                String[] first = { "Silent", "Frost", "Neon", "Lazy", "Swift", "Dark", "Lucky", "Pixel", "Shadow", "Cosmic" };
                String[] second = { "Fox", "Wolf", "Cat", "Owl", "Bear", "Hawk", "Bunny", "Tiger", "Raven", "Panda" };
                var random = java.util.concurrent.ThreadLocalRandom.current();
                randomName = first[random.nextInt(first.length)] + second[random.nextInt(second.length)] + random.nextInt(10, 100);
            }
            return randomName;
        }
        return Lang.tr(name.get());
    }

    private static final Pattern ANARCHY = Pattern.compile("(?iu)(анархия|anarchy|гриф|grief|сервер|server|режим)(\\s*[-#№:]?\\s*)(\\d+)");
    private static final String[] RANK_WORDS = { "ранг", "привилег", "донат", "статус", "группа", "rank", "group" };
    private static final String[] BALANCE_WORDS = { "монет", "баланс", "деньг", "токен", "коин", "рубин", "кристал", "money", "coins", "balance", "tokens", "$" };

    /** The scoreboard line with the anarchy number, rank and balances masked, colors kept. */
    public static Component scoreboard(Component text) {
        text = filter(text);
        if (text == null || !active()) return text;
        String plain = text.getString();
        String lower = plain.toLowerCase(Locale.ROOT);
        boolean maskValue = instance.rank.get() && containsAny(lower, RANK_WORDS) || instance.balance.get() && containsAny(lower, BALANCE_WORDS);
        boolean maskNumber = instance.anarchy.get() && ANARCHY.matcher(plain).find();
        if (!maskValue && !maskNumber) return text;
        MutableComponent out = Component.empty();
        boolean[] afterColon = { plain.indexOf(':') < 0 };
        text.visit((style, piece) -> {
            String result = piece;
            if (maskNumber) result = ANARCHY.matcher(result).replaceAll("$1$2" + java.util.regex.Matcher.quoteReplacement(instance.fakeAnarchyText()));
            if (maskValue) {
                if (afterColon[0]) {
                    result = result.isBlank() ? result : result.replaceAll("[^\\s]+", "***");
                } else {
                    int colon = result.indexOf(':');
                    if (colon >= 0) {
                        afterColon[0] = true;
                        String tail = result.substring(colon + 1);
                        result = result.substring(0, colon + 1) + (tail.isBlank() ? tail : tail.replaceAll("[^\\s]+", "***"));
                    }
                }
            }
            out.append(Component.literal(result).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    private String fakeAnarchyText() {
        String fake = fakeAnarchy.get() == null ? "" : fakeAnarchy.get().replaceAll("\\D", "");
        return fake.isEmpty() ? "***" : fake;
    }

    private static boolean containsAny(String text, String[] words) {
        for (String word : words) if (text.contains(word)) return true;
        return false;
    }

    public static String filter(String text) {
        if (text == null || text.isEmpty() || !active()) return text;
        return instance.replace(text);
    }

    public static Component filter(Component text) {
        if (text == null || !active()) return text;
        String plain = text.getString();
        if (instance.replace(plain).equals(plain)) return text;
        MutableComponent out = Component.empty();
        text.visit((style, piece) -> {
            out.append(Component.literal(instance.replace(piece)).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    public static FormattedText filter(FormattedText text) {
        return text instanceof Component component ? filter(component) : text;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onMessage(ReceiveMessageEvent event) {
        event.message = filter(event.message);
    }

    private String replace(String text) {
        rebuild();
        if (names != null) {
            Matcher matcher = names.matcher(text);
            if (matcher.find()) {
                StringBuilder out = new StringBuilder();
                do {
                    String with = replacements.getOrDefault(matcher.group().toLowerCase(Locale.ROOT), matcher.group());
                    matcher.appendReplacement(out, Matcher.quoteReplacement(with));
                } while (matcher.find());
                matcher.appendTail(out);
                text = out.toString();
            }
        }
        if (address != null) text = address.matcher(text).replaceAll("***");
        return text;
    }

    private void rebuild() {
        long now = System.currentTimeMillis();
        if (now - builtAt < 500) return;
        builtAt = now;
        replacements.clear();
        Minecraft mc = Minecraft.getInstance();

        if (others.get() && mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) put(info.getProfile().name(), Lang.tr("Player"));
        }
        if (friends.get()) {
            for (String friend : Friends.all()) put(friend, Lang.tr("Friend"));
        }
        String self = selfName();
        put(mc.getUser().getName(), self);

        if (replacements.isEmpty()) {
            names = null;
        } else {
            List<String> keys = new ArrayList<>(replacements.keySet());
            keys.sort(Comparator.comparingInt(String::length).reversed());
            StringBuilder alternatives = new StringBuilder();
            for (String key : keys) {
                if (!alternatives.isEmpty()) alternatives.append('|');
                alternatives.append(Pattern.quote(key));
            }
            names = Pattern.compile("(?<![A-Za-z0-9_])(?:" + alternatives + ")(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        }

        address = server.get() ? addressPattern(mc.getCurrentServer()) : null;
    }

    private void put(String name, String with) {
        if (name != null && name.length() >= 3) replacements.put(name.toLowerCase(Locale.ROOT), with);
    }

    private static Pattern addressPattern(ServerData data) {
        if (data == null || data.ip == null || data.ip.isBlank()) return null;
        String host = data.ip.trim();
        int colon = host.lastIndexOf(':');
        if (colon > 0 && host.indexOf(':') == colon) host = host.substring(0, colon);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.isEmpty()) return null;

        String core = host;
        boolean numeric = host.matches("[0-9.]+") || host.contains(":");
        if (!numeric) {
            String[] labels = host.split("\\.");
            if (labels.length > 2) core = labels[labels.length - 2] + "." + labels[labels.length - 1];
        }
        String prefix = numeric ? "" : "(?:[A-Za-z0-9-]+\\.)*";
        return Pattern.compile("(?<![A-Za-z0-9_.-])" + prefix + Pattern.quote(core) + "(?::\\d+)?(?![A-Za-z0-9_-])", Pattern.CASE_INSENSITIVE);
    }
}
