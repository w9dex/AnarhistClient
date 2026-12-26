package dev.features.visuals.world;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.event.bus.EventHandler;
import dev.gfx.world.BuiltinPack;

public class GrassWind extends Module {
    private static final BuiltinPack PACK = new BuiltinPack("wind", "ruhtless wind");
    private boolean waiting;

    public GrassWind() {
        super("GrassWind", "Grass and leaves sway and gusts of wind run over them (reloads resources once)", Category.RENDER);
    }

    public static void registerPack() {
        PACK.register();
    }

    @Override
    protected void onEnable() {
        waiting = true;
    }

    @Override
    protected void onDisable() {
        PACK.apply(false, false);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (waiting && PACK.apply(true, false)) waiting = false;
    }
}
