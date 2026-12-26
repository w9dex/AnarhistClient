package dev.mixin.entity;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
    @Accessor("lastOnGround")
    boolean getLastOnGround();

    @Accessor("yLast")
    double getYLast();

    @Accessor("wasSprinting")
    boolean getWasSprinting();
}
