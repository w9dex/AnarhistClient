package dev.mixin.optimization.hud;

import net.minecraft.client.gui.render.DynamicAtlasAllocator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(DynamicAtlasAllocator.Slot.class)
public interface AllocatorSlotAccess {
    @Accessor("fresh")
    void ruhtles$fresh(boolean fresh);
}
