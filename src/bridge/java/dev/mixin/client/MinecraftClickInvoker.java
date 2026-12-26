package dev.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftClickInvoker {
    @Invoker("startUseItem")
    void ruhtles$startUseItem();

    @Invoker("startAttack")
    boolean ruhtles$startAttack();
}
