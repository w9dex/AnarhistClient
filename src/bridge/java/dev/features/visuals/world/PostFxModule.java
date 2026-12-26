package dev.features.visuals.world;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.gfx.world.WorldFx;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public abstract class PostFxModule extends Module {
    private static final List<PostFxModule> ALL = new ArrayList<>();

    public final int order;
    protected final int slot;
    private final Identifier effect;
    private volatile boolean active;

    protected PostFxModule(String name, String description, int order, String effect, int slot) {
        super(name, description, Category.RENDER);
        this.order = order;
        this.slot = slot;
        this.effect = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, effect);
        ALL.add(this);
    }

    protected abstract void write(float partialTicks);

    protected boolean wanted() {
        return true;
    }

    protected void slot(int i, float value) {
        WorldFx.slot(slot, i, value);
    }

    protected void slotColor(int i, int rgb) {
        WorldFx.slotColor(slot, i, rgb);
    }

    @Override
    protected void onDisable() {
        active = false;
    }

    @EventHandler
    private void onFxTick(TickEvent.Post event) {
        WorldFx.tick();
        fxTick();
    }

    protected void fxTick() {
    }

    @EventHandler
    private void onFxWrite(WorldRenderEvent event) {
        if (Minecraft.getInstance().level == null) return;
        write(event.partialTicks);
        active = wanted();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onFxUpload(WorldRenderEvent event) {
        WorldFx.upload(event.partialTicks);
    }

    public static void collect(BiConsumer<Integer, Identifier> into) {
        for (PostFxModule module : ALL) {
            if (module.isEnabled() && module.active) into.accept(module.order, module.effect);
        }
    }
}
