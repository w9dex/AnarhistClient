package dev.features.misc;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.NumberSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

public class Macros extends Module {
    private static final Pattern SPLIT = Pattern.compile("\\s*(?:;|&&)\\s*");

    public record Macro(int key, String text) {
        public String keyName() {
            return new KeybindSetting("", key).keyName();
        }
    }

    private static final List<Macro> MACROS = new ArrayList<>();
    private static boolean loaded;

    private final NumberSetting delay;

    private final Deque<String> queue = new ArrayDeque<>();
    private long nextSend;

    public Macros() {
        super("Macros", "Keys that send commands or chat messages, set up with .macro", Category.MISC);
        delay = add(new NumberSetting("Delay", "Pause between the parts of one macro, in milliseconds", 350, 0, 2000, 50));
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("macros.txt");
    }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(file())) return;
            for (String line : Files.readAllLines(file(), StandardCharsets.UTF_8)) {
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                try {
                    MACROS.add(new Macro(Integer.parseInt(line.substring(0, tab).trim()), line.substring(tab + 1)));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger("ruhtles/macros").warn("Could not read the macros", e);
        }
    }

    private static synchronized void save() {
        List<String> lines = new ArrayList<>();
        for (Macro m : MACROS) lines.add(m.key() + "\t" + m.text());
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger("ruhtles/macros").warn("Could not save the macros", e);
        }
    }

    public static synchronized List<Macro> all() {
        load();
        return List.copyOf(MACROS);
    }

    public static synchronized void add(int key, String text) {
        load();
        MACROS.add(new Macro(key, text));
        save();
    }

    public static synchronized Macro removeAt(int index) {
        load();
        if (index < 1 || index > MACROS.size()) return null;
        Macro m = MACROS.remove(index - 1);
        save();
        return m;
    }

    public static synchronized int removeKey(int key) {
        load();
        int before = MACROS.size();
        MACROS.removeIf(m -> m.key() == key);
        if (MACROS.size() != before) save();
        return before - MACROS.size();
    }

    public static synchronized void clear() {
        load();
        MACROS.clear();
        save();
    }

    @Override
    protected void onDisable() {
        queue.clear();
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action == KeyAction.Press) pressed(event.key);
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (event.action == KeyAction.Press) pressed(KeybindSetting.mouse(event.button));
    }

    private void pressed(int key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.player == null || mc.getConnection() == null) return;
        for (Macro m : all()) {
            if (m.key() != key) continue;
            for (String part : SPLIT.split(m.text().strip())) {
                if (!part.isBlank()) queue.add(part.strip());
            }
        }
        if (!queue.isEmpty() && System.currentTimeMillis() >= nextSend) sendNext();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!queue.isEmpty() && System.currentTimeMillis() >= nextSend) sendNext();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        queue.clear();
    }

    private void sendNext() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            queue.clear();
            return;
        }
        String part = queue.poll();
        if (part == null) return;
        if (part.startsWith("/")) {
            String command = part.substring(1).strip();
            if (!command.isEmpty()) connection.sendCommand(command);
        } else {
            connection.sendChat(part);
        }
        nextSend = System.currentTimeMillis() + delay.get().longValue();
    }
}
