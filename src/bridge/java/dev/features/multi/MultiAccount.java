package dev.features.multi;

import dev.core.config.Accounts;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MultiAccount extends Module {
    private static @Nullable MultiAccount instance;

    private final BooleanSetting autoConnect = add(new BooleanSetting("Auto connect", "Connect all bots when you join a server", false));
    private final NumberSetting delay = add(new NumberSetting("Connect delay", "Seconds between each bot connection", 1, 0.5, 10, 0.5));
    private final BooleanSetting autoRespawn = add(new BooleanSetting("Auto respawn", "Respawn bots automatically when they die", true));
    private final KeybindSetting switchBind = add(new KeybindSetting("Switch key", "Cycle through connected bots", KeybindSetting.NONE));

    private final List<BotConnection> bots = new ArrayList<>();
    private @Nullable ServerAddress serverAddress;
    private int connectQueue;
    private long lastConnectTime;
    private int switchIndex = -1;

    public MultiAccount() {
        super("MultiAccount", "Connect multiple accounts to the same server", Category.MISC);
        instance = this;
    }

    public static @Nullable MultiAccount get() {
        return instance;
    }

    public List<BotConnection> bots() {
        return Collections.unmodifiableList(bots);
    }

    public @Nullable BotConnection selected() {
        if (switchIndex >= 0 && switchIndex < bots.size()) return bots.get(switchIndex);
        return null;
    }

    @Override
    protected void onEnable() {
        refreshBotList();
        if (autoConnect.isEnabled()) connectAll();
    }

    @Override
    protected void onDisable() {
        disconnectAll();
        bots.clear();
        switchIndex = -1;
    }

    private void refreshBotList() {
        String current = Accounts.current();
        List<String> all = Accounts.all();
        for (String name : all) {
            if (name.equalsIgnoreCase(current)) continue;
            if (bots.stream().anyMatch(b -> b.name.equalsIgnoreCase(name))) continue;
            bots.add(new BotConnection(name));
        }
        bots.removeIf(b -> b.state() == BotConnection.State.IDLE && all.stream().noneMatch(n -> n.equalsIgnoreCase(b.name)));
    }

    public void connectAll() {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getCurrentServer();
        if (server == null) return;
        serverAddress = ServerAddress.parseString(server.ip);
        connectQueue = 0;
        lastConnectTime = 0;
        for (BotConnection bot : bots) {
            if (!bot.isOnline() && bot.state() != BotConnection.State.CONNECTING
                && bot.state() != BotConnection.State.LOGIN && bot.state() != BotConnection.State.CONFIGURATION) {
                connectQueue++;
            }
        }
    }

    public void disconnectAll() {
        connectQueue = 0;
        for (BotConnection bot : bots) bot.disconnect();
    }

    public void connectBot(BotConnection bot) {
        if (serverAddress == null) {
            var server = Minecraft.getInstance().getCurrentServer();
            if (server == null) return;
            serverAddress = ServerAddress.parseString(server.ip);
        }
        bot.connect(serverAddress);
    }

    public void disconnectBot(BotConnection bot) {
        bot.disconnect();
        if (switchIndex >= 0 && switchIndex < bots.size() && bots.get(switchIndex) == bot) {
            switchIndex = -1;
        }
    }

    public void selectBot(int index) {
        switchIndex = index;
    }

    public void cycleBot() {
        List<BotConnection> online = bots.stream().filter(BotConnection::isOnline).toList();
        if (online.isEmpty()) {
            switchIndex = -1;
            return;
        }
        BotConnection current = selected();
        int idx = current != null ? online.indexOf(current) : -1;
        int next = (idx + 1) % online.size();
        switchIndex = bots.indexOf(online.get(next));
    }

    public void chatAll(String message) {
        for (BotConnection bot : bots) {
            if (bot.isOnline()) bot.sendChat(message);
        }
    }

    public int onlineCount() {
        int count = 0;
        for (BotConnection bot : bots) if (bot.isOnline()) count++;
        return count;
    }

    public void openScreen() {
        refreshBotList();
        Minecraft.getInstance().gui.setScreen(new MultiAccountScreen(this, Minecraft.getInstance().gui.screen()));
    }

    @EventHandler
    private void onJoined(GameJoinedEvent event) {
        var server = Minecraft.getInstance().getCurrentServer();
        if (server != null) serverAddress = ServerAddress.parseString(server.ip);
        refreshBotList();
        if (autoConnect.isEnabled() && serverAddress != null) connectAll();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        disconnectAll();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        for (BotConnection bot : bots) bot.tick();

        if (connectQueue > 0 && serverAddress != null) {
            long now = System.currentTimeMillis();
            long delayMs = (long) (delay.get() * 1000);
            if (now - lastConnectTime >= delayMs) {
                for (BotConnection bot : bots) {
                    if (bot.state() == BotConnection.State.IDLE || bot.state() == BotConnection.State.DISCONNECTED) {
                        bot.connect(serverAddress);
                        lastConnectTime = now;
                        connectQueue--;
                        break;
                    }
                }
                if (connectQueue <= 0) connectQueue = 0;
            }
        }
    }

    @EventHandler
    private void onKey(dev.core.event.game.KeyEvent event) {
        if (event.action == dev.core.event.game.KeyAction.Press && switchBind.matches(event.key)
            && Minecraft.getInstance().gui.screen() == null) {
            cycleBot();
        }
    }
}
