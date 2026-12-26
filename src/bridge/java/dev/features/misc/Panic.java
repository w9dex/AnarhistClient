package dev.features.misc;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * One key that turns every module off and hides the client (HUD, notifications, visuals); the same key
 * again brings back exactly what was on. The list is kept on disk too, so a restart does not lose it.
 */
public class Panic extends Module {
    private static final Set<String> KEEP = Set.of("Optimization", "WeakPc", "StreamerMode");

    private final BooleanSetting chat = add(new BooleanSetting("Clear Chat", "Also clear the chat so client messages are gone", true));

    private final List<String> restored = new ArrayList<>();

    public Panic() {
        super("Panic", "One key turns every module off and hides the client, the same key brings it all back", Category.MISC);
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("panic.txt");
    }

    @Override
    protected void onEnable() {
        restored.clear();
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (module == this || !module.isEnabled() || KEEP.contains(module.getClass().getSimpleName())) continue;
            restored.add(module.name);
            module.setEnabled(false);
        }
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), restored, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
        Minecraft mc = Minecraft.getInstance();
        if (chat.isEnabled() && mc.gui != null) mc.gui.hud.getChat().clearMessages(false);
        if (mc.gui != null && mc.gui.screen() != null && mc.gui.screen().getClass().getName().startsWith("dev.")) mc.gui.setScreen(null);
    }

    @Override
    protected void onDisable() {
        List<String> names = new ArrayList<>(restored);
        if (names.isEmpty()) {
            try {
                if (Files.exists(file())) names.addAll(Files.readAllLines(file(), StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
        }
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (module != this && names.contains(module.name)) module.setEnabled(true);
        }
        restored.clear();
        try {
            Files.deleteIfExists(file());
        } catch (Exception ignored) {
        }
    }
}
