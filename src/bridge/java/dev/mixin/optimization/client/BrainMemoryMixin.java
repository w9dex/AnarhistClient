package dev.mixin.optimization.client;

import dev.optimization.ClientBrains;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Map;

@Mixin(Brain.class)
public abstract class BrainMemoryMixin implements ClientBrains.EveryMemory {
    @Mutable
    @Shadow
    @Final
    private Map<MemoryModuleType<?>, MemorySlot<?>> memories;

    @Override
    public void ruhtles$everyMemoryIs(MemorySlot<?> slot) {
        Reference2ObjectOpenHashMap<MemoryModuleType<?>, MemorySlot<?>> all = new Reference2ObjectOpenHashMap<>(memories);
        all.defaultReturnValue(slot);
        memories = all;
    }
}
