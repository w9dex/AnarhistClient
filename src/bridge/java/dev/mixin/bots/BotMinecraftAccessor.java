package dev.mixin.bots;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface BotMinecraftAccessor {
    /** Points the level renderer, particles and the rest at another world without the setLevel teardown. */
    @Invoker("updateLevelInEngines")
    void ruhtles$updateLevelInEngines(ClientLevel level);
}
