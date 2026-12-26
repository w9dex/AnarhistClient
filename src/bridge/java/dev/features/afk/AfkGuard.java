package dev.features.afk;

import dev.boot.Ruhtles;
import dev.core.config.ConfigManager;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.TextSetting;
import dev.features.chain.TaskChain;
import dev.features.misc.StaffAlert;
import dev.game.ChatUtil;
import dev.game.combat.CombatTag;
import dev.game.entity.Friends;
import dev.ui.hud.Notifications;
import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class AfkGuard extends Module {
    private static @Nullable AfkGuard instance;

    private static final List<String> ACTIONS = List.of("Leave", "Notify");

    private final ModeSetting watch = add(new ModeSetting("Watch", "Always: guards all the time it is on. When Idle: only after you leave the keyboard and mouse alone",
        "Always", List.of("Always", "When Idle")));
    private final NumberSetting idle = add(new NumberSetting("Idle After", "Seconds without a key or click before it starts to guard", 60, 10, 600, 5)
        .visibleWhen(() -> watch.is("When Idle")));

    private final BooleanSetting lowHealth = add(new BooleanSetting("Low Health", "Reacts when your health drops low", true));
    private final NumberSetting health = add(new NumberSetting("Health", "Below this many hearts", 5, 0.5, 10, 0.5).visibleWhen(lowHealth::isEnabled));
    private final ModeSetting healthAction = add(new ModeSetting("Health Action", "Leave: leaves the server. Notify: only tells you",
        "Leave", ACTIONS).visibleWhen(lowHealth::isEnabled));

    private final BooleanSetting players = add(new BooleanSetting("Players", "Reacts when a player who is not a friend comes close", true));
    private final NumberSetting range = add(new NumberSetting("Range", "How close a player may come, in blocks. Far is safer: you leave before a fight starts",
        48, 4, 128, 1).visibleWhen(players::isEnabled));
    private final ModeSetting playerAction = add(new ModeSetting("Player Action", "What to do when a player comes close", "Leave", ACTIONS).visibleWhen(players::isEnabled));

    private final BooleanSetting staff = add(new BooleanSetting("Staff", "Reacts when staff join, by the markers of Staff Alert", false));
    private final ModeSetting staffAction = add(new ModeSetting("Staff Action", "What to do when staff join", "Notify", ACTIONS).visibleWhen(staff::isEnabled));

    private final BooleanSetting damage = add(new BooleanSetting("Damage", "Tells you when something hurts you", true));
    private final BooleanSetting hunger = add(new BooleanSetting("Keep Fed", "Turns AutoEat on and tells you when the food runs out", true));
    private final BooleanSetting death = add(new BooleanSetting("Death", "Tells you when you die, with a screenshot", true));
    private final BooleanSetting mention = add(new BooleanSetting("Mentions", "Tells you when someone writes your nickname or a private message", true));
    private final BooleanSetting kicked = add(new BooleanSetting("Kicked", "Tells you when the server drops you", true));

    private final ModeSetting leaveWith = add(new ModeSetting("Leave With", "How it leaves: drop the connection, or a command like /spawn or /hub",
        "Disconnect", List.of("Disconnect", "/spawn", "/hub", "Custom")));
    private final TextSetting leaveCommand = add(new TextSetting("Command", "The command for Custom, with or without the slash", "/home").visibleWhen(() -> leaveWith.is("Custom")));
    private final BooleanSetting safeLeave = add(new BooleanSetting("Safe Leave", "Never leaves in PvP mode: leaving then kills you and drops your things. "
        + "It waits and leaves when the mode is over", true));
    private final NumberSetting pvpTime = add(new NumberSetting("PvP Time", "How long the server keeps PvP mode after a hit, when it shows no timer, in seconds",
        30, 5, 120, 1).visibleWhen(safeLeave::isEnabled));
    private final TextSetting pvpWords = add(new TextSetting("PvP Words", "Your server's own words for PvP mode in boss bars, action bar or chat, separated by commas", "")
        .visibleWhen(safeLeave::isEnabled));
    private final BooleanSetting survive = add(new BooleanSetting("Survive", "Turns on AutoTotem and AutoGapple while it waits out PvP mode", true)
        .visibleWhen(safeLeave::isEnabled));
    private final BooleanSetting stopBots = add(new BooleanSetting("Stop Automation", "Stops Task Chain and the farms when danger comes", true));

    private final BooleanSetting telegram = add(new BooleanSetting("Telegram", "Sends messages to Telegram through your bot", false));
    private final TextSetting token = add(new TextSetting("Bot Token", "Token from @BotFather", "", 128, "123456:ABC...").visibleWhen(telegram::isEnabled));
    private final TextSetting chatId = add(new TextSetting("Chat Id", "Your chat id; write to your bot and type .afk id to fill it", "", 32, "123456789")
        .visibleWhen(telegram::isEnabled));
    private final BooleanSetting remote = add(new BooleanSetting("Remote Control", "Answers your commands in the bot chat: /status /screen /leave /stop", true)
        .visibleWhen(telegram::isEnabled));
    private final BooleanSetting discord = add(new BooleanSetting("Discord", "Sends messages to a Discord channel through a webhook", false));
    private final TextSetting webhook = add(new TextSetting("Webhook", "Channel settings > Integrations > Webhooks > Copy URL", "", 256, "https://discord.com/api/webhooks/...")
        .visibleWhen(discord::isEnabled));
    private final BooleanSetting screenshots = add(new BooleanSetting("Screenshots", "Adds a picture of the game to important messages", true));

    private final Map<String, Long> lastSent = new HashMap<>();
    private final Set<String> knownStaff = new HashSet<>();
    private final TelegramRemote telegramRemote = new TelegramRemote(this);
    private long lastInput = System.currentTimeMillis();
    private boolean firstStaffLook = true;
    private boolean wasDead;
    private boolean leavingByUs;
    private int ticks;

    private @Nullable String pending;
    private long tagClearSince;
    private long lastTagNotice;
    private boolean noFoodTold;

    public AfkGuard() {
        super("AFK Guard", "Guards you while AFK: leaves, runs or eats when it gets dangerous, never in PvP mode, and writes to Telegram or Discord", Category.PLAYER);
        alias("afk", "guard");
        instance = this;
    }

    public static @Nullable AfkGuard get() {
        return instance;
    }

    @Override
    protected void onEnable() {
        lastSent.clear();
        knownStaff.clear();
        firstStaffLook = true;
        pending = null;
        noFoodTold = false;
        LocalPlayer player = Minecraft.getInstance().player;
        wasDead = player != null && player.isDeadOrDying();
        lastInput = System.currentTimeMillis();
        applyTagSettings();
        telegramRemote.restart();
    }

    @Override
    protected void onDisable() {
        telegramRemote.stop();
        pending = null;
    }

    private void applyTagSettings() {
        CombatTag.get().setFallbackSeconds(pvpTime.getInt());
        CombatTag.get().setExtraWords(pvpWords.get());
    }

    Messenger.Target target() {
        return new Messenger.Target(telegram.isEnabled(), token.get(), chatId.get(), discord.isEnabled(), webhook.get());
    }

    boolean remoteEnabled() {
        return isEnabled() && telegram.isEnabled() && remote.isEnabled() && !token.isEmpty();
    }

    boolean telegramOn() {
        return telegram.isEnabled();
    }

    public @Nullable String telegramChatFromBot() {
        return telegramRemote.lastChat();
    }

    public void useTelegramChat(String id) {
        chatId.set(id);
    }

    String token() {
        return token.get();
    }

    String chatId() {
        return chatId.get();
    }

    void setChatId(String id) {
        chatId.set(id);
    }

    public boolean armed() {
        return isEnabled() && (watch.is("Always") || System.currentTimeMillis() - lastInput >= idle.get() * 1000);
    }

    public @Nullable String pendingReason() {
        return pending;
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        lastInput = System.currentTimeMillis();
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        lastInput = System.currentTimeMillis();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        if (kicked.isEnabled() && !leavingByUs && pending == null) {
            send("kick", "🔌 " + Lang.tr("Disconnected from the server"), false, 5_000);
        }
        leavingByUs = false;
        pending = null;
        knownStaff.clear();
        firstStaffLook = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.getConnection() == null) return;
        ticks++;
        if (ticks % 20 == 0) applyTagSettings();

        if (death.isEnabled()) {
            boolean dead = player.isDeadOrDying();
            if (dead && !wasDead) send("death", "💀 " + Lang.tr("You died") + "\n" + status(player), true, 3_000);
            wasDead = dead;
        }
        if (!player.isAlive()) return;

        if (pending != null) {
            tickLeave(mc, player);
            return;
        }
        if (!armed()) return;

        if (hunger.isEnabled()) keepFed(player);

        if (lowHealth.isEnabled() && player.getHealth() <= health.get() * 2) {
            react(healthAction.get(), "health", Lang.format("Low health: %.1f hearts", player.getHealth() / 2));
            if (pending != null) return;
        }
        if (players.isEnabled()) {
            Player near = nearestStranger(mc, player, range.get());
            if (near != null) {
                react(playerAction.get(), "player:" + near.getGameProfile().name(),
                    Lang.format("%s is %.0f blocks away", near.getGameProfile().name(), near.distanceTo(player)));
                if (pending != null) return;
            }
        }
        if (staff.isEnabled() && ticks % 20 == 0 && Ruhtles.MODULES != null) {
            Set<String> online = Ruhtles.MODULES.get(StaffAlert.class).onlineStaff();
            if (firstStaffLook) {
                firstStaffLook = false;
                knownStaff.addAll(online);
            } else {
                for (String name : online) {
                    if (knownStaff.add(name)) {
                        react(staffAction.get(), "staff:" + name, Lang.format("Staff joined: %s", name));
                        break;
                    }
                }
            }
        }
    }

    private void react(String action, String key, String reason) {
        if (action.equals("Notify")) send(key, "⚠ " + reason + "\n" + status(Minecraft.getInstance().player), true, 60_000);
        else beginLeave(reason);
    }

    public void beginLeave(String reason) {
        if (pending != null) return;
        pending = reason;
        tagClearSince = 0;
        lastTagNotice = 0;
        if (stopBots.isEnabled()) stopAutomation();
        Notifications.push(name, reason, Notifications.Kind.ERROR, null);
        LocalPlayer player = Minecraft.getInstance().player;
        boolean tagged = safeLeave.isEnabled() && CombatTag.get().tagged();
        String head = tagged ? "🛡 " + Lang.tr("PvP mode, leaving is deadly: waiting it out") : "🚪 " + Lang.tr("Leaving the server");
        send("leave", "⚠ " + reason + "\n" + head + "\n" + status(player), true, 0);
        if (tagged && survive.isEnabled()) surviveOn();
    }

    private void tickLeave(Minecraft mc, LocalPlayer player) {
        boolean tagged = safeLeave.isEnabled() && CombatTag.get().tagged();
        if (tagged) {
            tagClearSince = 0;
            if (survive.isEnabled() && ticks % 20 == 0) surviveOn();
            long now = System.currentTimeMillis();
            if (now - lastTagNotice > 10_000) {
                lastTagNotice = now;
                float left = CombatTag.get().secondsLeft();
                String time = left < 0 ? Lang.tr("no timer") : String.format(Locale.ROOT, "%.0fs", left);
                Notifications.push(name, Lang.format("PvP mode: waiting %s before leaving", time), Notifications.Kind.INFO, null);
                send("tag", "⏳ " + Lang.format("PvP mode: waiting %s before leaving", time) + "\n" + status(player), false, 15_000);
            }
            return;
        }
        if (tagClearSince == 0) {
            tagClearSince = System.currentTimeMillis();
            return;
        }
        if (System.currentTimeMillis() - tagClearSince < 1200) return;
        leaveNow(mc, pending);
    }

    private void leaveNow(Minecraft mc, @Nullable String reason) {
        String why = reason == null ? Lang.tr("AFK Guard") : reason;
        pending = null;
        String line = switch (leaveWith.get()) {
            case "/spawn" -> "spawn";
            case "/hub" -> "hub";
            case "Custom" -> leaveCommand.get().strip().replaceFirst("^/", "").strip();
            default -> "";
        };
        if (!line.isEmpty() && mc.getConnection() != null) {
            ChatUtil.warn(Lang.format("AFK Guard: %s, sending /%s", why, line));
            mc.getConnection().sendCommand(line);
            send("left", "✅ " + Lang.format("Sent /%s", line), false, 0);
            return;
        }
        leavingByUs = true;
        send("left", "✅ " + Lang.tr("Left the server") + ": " + why, false, 0);
        mc.disconnectFromWorld(Component.literal("AFK Guard: " + why));
    }

    void remoteLeave() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (pending == null) beginLeave(Lang.tr("Asked from Telegram"));
    }

    private void keepFed(LocalPlayer player) {
        if (Ruhtles.MODULES == null) return;
        Module eat = Ruhtles.MODULES.get(dev.features.player.AutoEat.class);
        if (!eat.isEnabled()) eat.setEnabled(true);
        if (player.getFoodData().getFoodLevel() <= 6) {
            boolean food = false;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                if (player.getInventory().getItem(i).has(net.minecraft.core.component.DataComponents.FOOD)) {
                    food = true;
                    break;
                }
            }
            if (!food && !noFoodTold) {
                noFoodTold = true;
                send("food", "🍗 " + Lang.tr("Out of food, you will starve soon") + "\n" + status(player), false, 0);
            }
            if (food) noFoodTold = false;
        }
    }

    private void surviveOn() {
        if (Ruhtles.MODULES == null) return;
        Module totem = Ruhtles.MODULES.get(dev.features.player.AutoTotem.class);
        Module gapple = Ruhtles.MODULES.get(dev.features.combat.AutoGapple.class);
        if (totem != null && !totem.isEnabled()) totem.setEnabled(true);
        if (gapple != null && !gapple.isEnabled()) gapple.setEnabled(true);
    }

    public static void stopAutomation() {
        if (Ruhtles.MODULES == null) return;
        TaskChain chain = Ruhtles.MODULES.get(TaskChain.class);
        if (chain != null && chain.isEnabled()) chain.setEnabled(false);
        for (Class<? extends Module> type : List.of(dev.features.player.AutoFarm.class,
            dev.features.player.LeafCutter.class, dev.features.combat.MobFarm.class, dev.features.player.AutoFish.class)) {
            Module m = Ruhtles.MODULES.get(type);
            if (m != null && m.isEnabled()) m.setEnabled(false);
        }
    }

    private static @Nullable Player nearestStranger(Minecraft mc, LocalPlayer self, double limit) {
        Player best = null;
        double bestDist = limit * limit;
        for (Player other : mc.level.players()) {
            if (other == self || !other.isAlive() || other.isSpectator()) continue;
            String name = other.getGameProfile().name();
            if (Friends.isFriend(name) || dev.features.combat.AntiBot.isBot(other)) continue;
            if (mc.getConnection() == null || mc.getConnection().getPlayerInfo(other.getUUID()) == null) continue;
            double d = other.distanceToSqr(self);
            if (d <= bestDist) {
                bestDist = d;
                best = other;
            }
        }
        return best;
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!damage.isEnabled() || !(event.packet instanceof ClientboundDamageEventPacket packet)) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        if (self == null || mc.level == null || packet.entityId() != self.getId() || !armed()) return;
        Entity cause = mc.level.getEntity(packet.sourceCauseId());
        String who = cause == null ? packet.sourceType().getRegisteredName().replace("minecraft:", "") : cause.getName().getString();
        mc.execute(() -> send("damage:" + who, "💥 " + Lang.format("Hurt by %s", who) + "\n" + status(mc.player), false, 20_000));
    }

    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        if (!mention.isEnabled() || !armed()) return;
        LocalPlayer self = Minecraft.getInstance().player;
        if (self == null || event.message == null) return;
        String text = event.message.getString().replaceAll("§.", "");
        String lower = text.toLowerCase(Locale.ROOT);
        String nick = self.getGameProfile().name().toLowerCase(Locale.ROOT);
        boolean privateMessage = lower.contains("-> я") || lower.contains("-> me") || lower.contains("шепчет") || lower.contains("whispers") || lower.contains("[лс]")
            || lower.contains("[pm]") || lower.contains("[msg]");
        boolean named = lower.contains(nick) && !lower.startsWith("<" + nick + ">") && !lower.startsWith(nick + ":") && !lower.startsWith("[" + nick + "]");
        if (privateMessage || named) send("chat:" + text.hashCode(), "💬 " + text, false, 5_000);
    }

    public void tell(String key, String text, boolean picture) {
        send(key, text, picture, 0);
    }

    void send(String key, String text, boolean picture, long gapMs) {
        long now = System.currentTimeMillis();
        Long last = lastSent.get(key);
        if (gapMs > 0 && last != null && now - last < gapMs) return;
        lastSent.put(key, now);
        Messenger.Target target = target();
        if (!target.any()) return;
        String server = ConfigManager.currentServer();
        String nick = Minecraft.getInstance().player == null ? "" : Minecraft.getInstance().player.getGameProfile().name();
        String head = "🛡 AFK Guard" + (nick.isEmpty() ? "" : " · " + nick) + (server == null ? "" : " · " + server);
        Messenger.send(target, head + "\n" + text, picture && screenshots.isEnabled(), null);
    }

    static String status(@Nullable LocalPlayer player) {
        if (player == null) return "";
        BlockPos at = player.blockPosition();
        String dim = player.level().dimension().identifier().getPath();
        StringBuilder s = new StringBuilder(String.format(Locale.ROOT, "❤ %.1f  🍗 %d  📍 %d %d %d (%s)", player.getHealth() / 2, player.getFoodData().getFoodLevel(),
            at.getX(), at.getY(), at.getZ(), dim));
        if (CombatTag.get().tagged()) {
            float left = CombatTag.get().secondsLeft();
            s.append("\n⚔ PvP").append(left < 0 ? "" : String.format(Locale.ROOT, " %.0fs", left));
        }
        TaskChain chain = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(TaskChain.class);
        if (chain != null && chain.isEnabled()) s.append("\n⛓ ").append(chain.statusLine());
        return s.toString();
    }

    public String report() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return Lang.tr("Not in a world");
        String state = pending != null ? Lang.tr("Leaving") + ": " + pending : armed() ? Lang.tr("Guarding") : Lang.tr("Waiting for you to go idle");
        return state + "\n" + status(player);
    }

    public void test(java.util.function.Consumer<String> result) {
        Messenger.Target target = target();
        if (!target.any()) {
            result.accept(Lang.tr("Turn on Telegram or Discord and fill in the token, chat id or webhook"));
            return;
        }
        Messenger.send(target, "🛡 AFK Guard: " + Lang.tr("test message, all good") + "\n" + report(), screenshots.isEnabled(), result);
    }
}
