package dev.mixin.optimization.hud;

import net.minecraft.client.gui.render.DynamicAtlasAllocator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(DynamicAtlasAllocator.class)
public interface AllocatorAccess {
    @Accessor("usedSlotByKey")
    Map<Object, DynamicAtlasAllocator.Slot> ruhtles$usedSlots();
}
