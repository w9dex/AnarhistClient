package dev.boot;

import dev.core.command.CommandManager;
import dev.core.config.ConfigManager;
import dev.core.module.ModuleManager;
import dev.core.event.bus.EventBus;
import dev.core.event.bus.IEventBus;
import dev.gfx.canvas.Pipelines;
import dev.game.rotation.RotationProcess;
import dev.game.combat.CombatMemory;
import dev.features.combat.aura.CritHelper;
import dev.boot.HotReload;
import dev.features.music.MediaSession;
import dev.game.net.TpsTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.invoke.MethodHandles;

public class Ruhtles implements ClientModInitializer {
    public static final String MOD_ID = "ruhtles";

    public static final IEventBus EVENT_BUS = new EventBus();
    public static ModuleManager MODULES;
    public static ConfigManager CONFIGS;
    public static CommandManager COMMANDS;

    @Override
    public void onInitializeClient() {
        // If a previous run called .unhook, the data folder was stashed; bring it back before anything reads it.
        dev.core.hide.Stash.restoreOnLaunch();
        dev.lib.Trace.install();
        long started = System.currentTimeMillis();
        dev.lib.Trace.log("client", "init starts");
        EVENT_BUS.registerLookup("dev", MethodHandles.lookup());
        Pipelines.init();
        dev.features.characters.cosmetic.CosmeticLayer.register();
        dev.features.visuals.self.BackItem.register();
        dev.features.visuals.world.GrassWind.registerPack();
        dev.features.visuals.world.Flower.registerPack();
        RotationProcess.get().init();
        CritHelper.get().init();
        CombatMemory.get().init();
        EVENT_BUS.subscribe(dev.game.inventory.InventoryActions.get());
        EVENT_BUS.subscribe(dev.game.combat.CombatTag.get());
        EVENT_BUS.subscribe(dev.gfx.world.RippleFx.get());
        EVENT_BUS.subscribe(dev.features.combat.aura.SentRotation.get());
        TpsTracker.get().init();
        MODULES = new ModuleManager();
        dev.features.recorder.GameAudio.install();
        dev.features.claude.ClawdEvents.get().init();
        COMMANDS = new CommandManager();
        HotReload.get().init();
        dev.optimization.FrameProfiler.install();
        dev.optimization.LightMode.install();
        dev.features.bots.BotManager.install();
        dev.features.misc.BaritoneLook.install();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> dev.core.hide.Stealth.tick());
        CONFIGS = new ConfigManager(MODULES, FabricLoader.getInstance().getGameDir().resolve(MOD_ID));
        CONFIGS.loadStartup();
        dev.features.visuals.screen.ClickGui sourceGui = MODULES.get(dev.features.visuals.screen.ClickGui.class);
        if (sourceGui != null) sourceGui.bind.set(dev.core.module.setting.KeybindSetting.NONE);
        dev.lib.Trace.log("client", "init done in " + (System.currentTimeMillis() - started) + " ms, " + MODULES.getAll().size() + " modules");
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> dev.lib.Trace.log("client", "game started, renderer " + client.getWindow().getClass().getSimpleName()));
        // user scripts (Kotlin, <gameDir>/ruhtles/scripts): load once the game runs, after modules and configs
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> dev.scripting.ScriptManager.get().init());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            dev.lib.Trace.log("client", "game stopping");
            CONFIGS.saveIfDirty();
            MediaSession.get().stop();
            dev.features.music.MusicPlayer.get().stop();
        });
    }
}
