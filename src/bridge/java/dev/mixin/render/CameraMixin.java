package dev.mixin.render;

import dev.boot.Ruhtles;
import dev.core.event.render.GetFovEvent;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void onCalculateFov(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (!Ruhtles.EVENT_BUS.isListening(GetFovEvent.class)) return;
        float fov = cir.getReturnValueF();
        float changed = Ruhtles.EVENT_BUS.post(GetFovEvent.get(fov)).fov;
        if (changed != fov) cir.setReturnValue(changed);
    }
}
