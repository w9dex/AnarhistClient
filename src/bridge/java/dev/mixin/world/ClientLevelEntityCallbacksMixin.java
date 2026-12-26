package dev.mixin.world;

import dev.boot.Ruhtles;
import dev.core.event.entity.EntityAddedEvent;
import dev.core.event.entity.EntityRemovedEvent;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientLevel$EntityCallbacks")
public abstract class ClientLevelEntityCallbacksMixin {
    @Inject(method = "onTrackingStart(Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void onTrackingStart(Entity entity, CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(EntityAddedEvent.get(entity));
    }

    @Inject(method = "onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"))
    private void onTrackingEnd(Entity entity, CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(EntityRemovedEvent.get(entity));
    }
}
