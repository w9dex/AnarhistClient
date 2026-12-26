package dev.mixin.bots;

import dev.features.bots.BotContext;
import dev.features.bots.BotTicker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ticks the background sessions and keeps their world, screen and camera changes out of the visible game. */
@Mixin(value = Minecraft.class, priority = 500)
public abstract class BotMinecraftMixin {
    @Shadow public ClientLevel level;

    @Inject(method = "tick", at = @At("HEAD"))
    private void ruhtles$tickBotConnections(CallbackInfo ci) {
        BotTicker.tickConnections();
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;tickEntities()V", shift = At.Shift.AFTER))
    private void ruhtles$tickBotWorlds(CallbackInfo ci) {
        BotTicker.tickWorlds();
    }

    @Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
    private void ruhtles$backgroundLevel(ClientLevel newLevel, CallbackInfo ci) {
        if (!BotContext.swapped()) return;
        level = newLevel;
        ci.cancel();
    }

    @Inject(method = "setScreenAndShow", at = @At("HEAD"), cancellable = true)
    private void ruhtles$backgroundScreenAndShow(Screen screen, CallbackInfo ci) {
        if (!BotContext.swapped()) return;
        BotContext.setBackgroundScreen(screen);
        ci.cancel();
    }

    @Inject(method = "setCameraEntity", at = @At("HEAD"), cancellable = true)
    private void ruhtles$backgroundCamera(Entity entity, CallbackInfo ci) {
        if (!BotContext.swapped()) return;
        BotContext.setBackgroundCamera(entity);
        ci.cancel();
    }
}
