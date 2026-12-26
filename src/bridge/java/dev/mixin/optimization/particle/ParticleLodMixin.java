package dev.mixin.optimization.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.optimization.Far;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(QuadParticleGroup.class)
public abstract class ParticleLodMixin {
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/culling/Frustum;pointInFrustum(DDD)Z"))
    private boolean ruhtles$thinOut(Frustum frustum, double x, double y, double z, Operation<Boolean> original, Frustum frustumArg, Camera camera,
                                    float partialTicks, @Local SingleQuadParticle particle) {
        if (!original.call(frustum, x, y, z)) return false;
        Vec3 eye = camera.position();
        double ox = x - eye.x;
        double oy = y - eye.y;
        double oz = z - eye.z;
        int stride = Far.particleStride(ox * ox + oy * oy + oz * oz);
        return stride == 1 || (System.identityHashCode(particle) >>> 4) % stride == 0;
    }
}
