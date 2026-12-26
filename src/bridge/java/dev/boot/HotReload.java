package dev.boot;

import dev.features.combat.aura.CritHelper;
import dev.game.combat.CombatMemory;
import dev.game.net.TpsTracker;
import dev.boot.Ruhtles;
import dev.game.ChatUtil;
import dev.core.event.game.TickEvent;
import dev.core.module.Module;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.RotationProcess;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class HotReload {
    private static final HotReload INSTANCE = new HotReload();
    private int seen;

    private HotReload() {
    }

    public static HotReload get() {
        return INSTANCE;
    }

    public void init() {
        if (Boolean.getBoolean("ruhtles.hotswap.active")) Ruhtles.EVENT_BUS.subscribe(this);
    }

    public static int generation() {
        return Integer.getInteger("ruhtles.hotswap.generation", 0);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        int generation = generation();
        if (generation == seen) return;
        seen = generation;

        for (Module module : Ruhtles.MODULES.getAll()) resubscribe(module);
        resubscribe(Ruhtles.MODULES);
        resubscribe(Ruhtles.COMMANDS);
        resubscribe(RotationProcess.get());
        resubscribe(CritHelper.get());
        resubscribe(TpsTracker.get());
        resubscribe(CombatMemory.get());
        resubscribe(this);

        Minecraft mc = Minecraft.getInstance();
        if (Boolean.getBoolean("ruhtles.hotswap.resources")) {
            System.setProperty("ruhtles.hotswap.resources", "false");
            mc.reloadResourcePacks();
            dev.ui.kit.Lang.reload();
        }

        String message = System.getProperty("ruhtles.hotswap.message", "reloaded");
        boolean failed = message.contains("error") || message.contains("failed") || message.contains("restart");
        ChatUtil.send(ChatUtil.prefix("hot reload").append(Component.literal(message).withStyle(failed ? ChatFormatting.RED : ChatFormatting.GRAY)));
    }

    private static void resubscribe(Object object) {
        if (object != null) Ruhtles.EVENT_BUS.resubscribe(object);
    }
}
