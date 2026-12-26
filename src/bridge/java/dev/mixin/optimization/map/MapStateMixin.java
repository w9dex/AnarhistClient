package dev.mixin.optimization.map;

import dev.optimization.MapSlot;
import net.minecraft.client.renderer.state.MapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MapRenderState.class)
public abstract class MapStateMixin implements MapSlot {
    @Unique
    private int ruhtles$slot = -1;

    @Override
    public int ruhtles$slot() {
        return ruhtles$slot;
    }

    @Override
    public void ruhtles$slot(int slot) {
        ruhtles$slot = slot;
    }
}
