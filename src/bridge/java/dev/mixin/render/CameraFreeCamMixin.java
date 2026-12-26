package dev.mixin.render;

import dev.features.player.FreeCam;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraFreeCamMixin {
    @Shadow private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Inject(method = "alignWithEntity", at = @At("RETURN"))
    private void onAlignWithEntity(float partialTicks, CallbackInfo ci) {
        if (!FreeCam.active()) return;
        setRotation(FreeCam.yaw(), FreeCam.pitch());
        setPosition(FreeCam.position(partialTicks));
        detached = true;
    }
}
