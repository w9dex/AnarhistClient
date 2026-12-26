package dev.features.misc;

import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.OpenScreenEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.game.ChatUtil;
import dev.mixin.gui.DisconnectedScreenAccessor;
import dev.ui.kit.Lang;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.TextSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.scores.Objective;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public class AutoReconnect extends Module {
    private static @Nullable AutoReconnect instance;

    private static final long[] SMART_DELAYS_MS = {20000L, 60000L, 120000L, 300000L};
    private static final int SMART_MAX_ATTEMPTS = 12;
    private static final long STABLE_CONNECTION_MS = 120000L;
    private static final long ANARCHY_RETRY_MILLIS = 3500L;
    private static final long SERVER_FULL_ELAPSED_MILLIS = 2000L;

    private final NumberSetting delay = add(new NumberSetting("Delay", "Seconds on the disconnected screen before joining again", 5, 1, 60, 1));
    private final NumberSetting maxAttempts = add(new NumberSetting("Max attempts", "Attempts in a row before giving up, 0 for no limit", 0, 0, 20, 1));
    private final BooleanSetting smartRetry = add(new BooleanSetting("Smart retry", "Only rejoins after lost connections or restarts (not bans or kicks), waiting 20s, 1m, 2m, then 5m, up to 12 attempts", false));
    private final TextSetting anarchyCommand = add(new TextSetting("Anarchy", "Anarchy to go back to when the server sends you to the hub, e.g. /an505; empty turns it off", "", 16, "/an505"));

    private @Nullable ServerData lastServer;
    private int attempts;
    private long countdownStart;
    private long countdownMillis;
    private long connectedSince;
    private @Nullable Button reconnectButton;
    private @Nullable Button cancelButton;

    private int currentAnarchy = 1;
    private volatile long anarchyTimerStart;

    public AutoReconnect() {
        super("AutoReconnect", "Joins the server again after a kick or a lost connection", Category.MISC);
        instance = this;
    }

    @Override
    protected void onEnable() {
        ServerData current = Minecraft.getInstance().getCurrentServer();
        if (current != null) lastServer = current;
        updateCurrentAnarchy();
        anarchyTimerStart = System.currentTimeMillis();
    }

    @Override
    protected void onDisable() {
        countdownStart = 0;
    }

    @EventHandler
    private void onJoined(GameJoinedEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ServerData current = mc.getCurrentServer();
        if (current != null) lastServer = current;
        else if (mc.isLocalServer()) lastServer = null;
        if (!smartRetry.isEnabled()) attempts = 0;
    }

    @EventHandler
    private void onOpenScreen(OpenScreenEvent event) {
        if (event.screen instanceof DisconnectedScreen screen && lastServer != null && canRetry() && retryable(screen)) {
            countdownStart = System.currentTimeMillis();
            countdownMillis = smartRetry.isEnabled()
                ? SMART_DELAYS_MS[Math.min(Math.max(attempts, 0), SMART_DELAYS_MS.length - 1)]
                : (long) (delay.get() * 1000);
        } else {
            countdownStart = 0;
        }
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSystemChatPacket packet)) return;
        String message = packet.content().getString();
        if (message.contains("Вы были кикнуты при подключении к серверу Anarchy") && message.endsWith(": Сервер заполнен!")) {
            anarchyTimerStart = System.currentTimeMillis() - SERVER_FULL_ELAPSED_MILLIS;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.level != null && mc.getCurrentServer() != null) {
            long now = System.currentTimeMillis();
            if (connectedSince == 0) connectedSince = now;
            if (smartRetry.isEnabled() && now - connectedSince > STABLE_CONNECTION_MS) attempts = 0;
            tickAnarchy(mc);
        } else {
            connectedSince = 0;
        }
        if (!(mc.gui.screen() instanceof DisconnectedScreen)) {
            countdownStart = 0;
            return;
        }
        if (countdownStart != 0 && secondsLeft() <= 0) {
            reconnect();
            return;
        }
        updateLabels();
    }

    private void tickAnarchy(Minecraft mc) {
        updateCurrentAnarchy();
        String digits = anarchyCommand.get().replaceAll("\\D", "");
        if (digits.isEmpty() || mc.getConnection() == null) return;
        int target;
        try {
            target = Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return;
        }
        long now = System.currentTimeMillis();
        if (target != currentAnarchy && now - anarchyTimerStart >= ANARCHY_RETRY_MILLIS) {
            anarchyTimerStart = now;
            ChatUtil.info("Захожу на анархию " + target);
            mc.getConnection().sendCommand("an" + target);
        }
        if (target == currentAnarchy) anarchyTimerStart = now;
    }

    private void updateCurrentAnarchy() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean found = false;
        for (Objective objective : mc.level.getScoreboard().getObjectives()) {
            String title = objective.getDisplayName().getString();
            if (!title.contains("Анархия-")) continue;
            String[] parts = title.split("Анархия-");
            if (parts.length > 1) {
                String digits = parts[1].replaceAll("\\D", "");
                if (!digits.isEmpty()) {
                    try {
                        currentAnarchy = Integer.parseInt(digits);
                        found = true;
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            break;
        }
        if (!found) currentAnarchy = 0;
    }

    private boolean retryable(DisconnectedScreen screen) {
        if (!smartRetry.isEnabled()) return true;
        Component reason = ((DisconnectedScreenAccessor) screen).ruhtles$details().reason();
        return isRetryableDisconnect(reason == null ? null : reason.getString());
    }

    public static boolean isRetryableDisconnect(@Nullable String reason) {
        if (reason == null) return false;
        String r = reason.toLowerCase(Locale.ROOT);
        if (r.contains("забан") || r.contains("banned") || r.contains("кикнут") || r.contains("kicked")
            || r.contains("проверк") || r.contains("another location")) return false;
        return r.contains("connection reset") || r.contains("timed out") || r.contains("timeout") || r.contains("недоступен")
            || r.contains("connection refused") || r.contains("выключился") || r.contains("перезагруж") || r.contains("server closed")
            || r.contains("end of stream") || r.contains("broken pipe") || r.contains("connection lost") || r.contains("соединение потеряно");
    }

    private boolean canRetry() {
        if (smartRetry.isEnabled()) return attempts < SMART_MAX_ATTEMPTS;
        return maxAttempts.getInt() == 0 || attempts < maxAttempts.getInt();
    }

    private int secondsLeft() {
        long passed = System.currentTimeMillis() - countdownStart;
        return (int) Math.ceil((countdownMillis - passed) / 1000.0);
    }

    private void updateLabels() {
        if (reconnectButton != null) {
            String text = countdownStart != 0 ? Lang.format("Reconnect now (%d)", Math.max(secondsLeft(), 0)) : Lang.tr("Reconnect now");
            reconnectButton.setMessage(Component.literal(text));
            reconnectButton.active = lastServer != null;
        }
        if (cancelButton != null) cancelButton.active = countdownStart != 0;
    }

    private void reconnect() {
        countdownStart = 0;
        ServerData server = lastServer;
        if (server == null) return;
        attempts++;
        Minecraft mc = Minecraft.getInstance();
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), mc, ServerAddress.parseString(server.ip), server, false, null);
    }

    public static void addButtons(LinearLayout layout) {
        AutoReconnect module = instance;
        if (module == null || !module.isEnabled()) return;

        LinearLayout row = LinearLayout.horizontal().spacing(4);
        module.reconnectButton = row.addChild(Button.builder(Component.literal(Lang.tr("Reconnect now")), button -> module.reconnect()).width(98).build());
        module.cancelButton = row.addChild(Button.builder(Component.literal(Lang.tr("Cancel")), button -> module.countdownStart = 0).width(98).build());
        layout.addChild(row);
        module.updateLabels();
    }
}
