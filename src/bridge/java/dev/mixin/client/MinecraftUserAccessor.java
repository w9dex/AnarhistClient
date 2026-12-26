package dev.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftUserAccessor {
    @Mutable
    @Accessor("user")
    void ruhtles$setUser(User user);

    @Mutable
    @Accessor("profileKeyPairManager")
    void ruhtles$setProfileKeyPairManager(net.minecraft.client.multiplayer.ProfileKeyPairManager manager);
}
